package com.example

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.viewModelScope
import com.example.auth.ReauthResult
import com.example.auth.reauthenticateWithGoogle
import com.example.auth.reauthenticateWithPassword
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal fun matchesTuitionNameConfirmation(typedName: String, actualName: String): Boolean {
    val actual = actualName.trim()
    val typed = typedName.trim()
    return actual.isNotEmpty() && typed == actual
}

internal fun ownedNonDeletedTuitions(memberships: List<TuitionMembership>): List<TuitionMembership> =
    memberships.filter { it.role == "OWNER" && it.status != TUITION_STATUS_DELETED }

internal fun extractParentCodesForDeletion(
    studentCodes: Collection<String>,
    parentAccessLastCodes: Collection<String>,
    persistedCodes: Collection<String> = emptySet()
): Set<String> = buildSet {
    studentCodes.map { it.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
    parentAccessLastCodes.map { it.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
    persistedCodes.map { it.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
}

internal fun deletingCodesPrefKey(uid: String, tid: String): String =
    "deleting_codes_${uid}_$tid"

/**
 * Deletes one tuition owned by [ownerUid] following `TuitionDeletionOrder`:
 * 1. Marks the tuition DELETING (blocks all new writes while preserving cleanup access).
 * 2. Captures all parent codes from students and parentAccess (and persists them locally for resume).
 * 3. Deletes all non-student subcollections in bounded batches.
 * 4. Deletes each student one transaction at a time together with its parent code and studentCount - 1.
 * 5. Deletes any remaining/orphaned parent codes before marking the tuition DELETED.
 * 6. Removes each supporting teacher one transaction at a time together with staffCount - 1.
 * 7. Atomically removes the owner's membership and marks the tuition DELETED tombstone
 *    (tuition docs are never deleted so IDs can never be reused).
 *
 * Safe to re-run to resume an interrupted deletion.
 */
suspend fun AppVM.deleteTuitionData(
    tid: String,
    ownerUid: String,
    extraParentCodes: Set<String> = emptySet()
) {
    val tRef = TuitionPaths.tuitionDoc(db, tid)
    val initialSnap = tRef.get().await()
    if (!initialSnap.exists()) return
    val initialStatus = initialSnap.getString("status").orEmpty()
    if (initialStatus == TUITION_STATUS_DELETED) return

    if (initialStatus != TUITION_STATUS_DELETING) {
        tRef.update(TuitionPaths.tuitionDeletingUpdate()).await()
    }

    val studentsSnap = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_STUDENTS).get().await()
    val studentsList = studentsSnap.documents.map { doc ->
        doc.id to doc.getString("parentCode").orEmpty().trim()
    }

    // Collect lastCode from parentAccess before deleting that subcollection so interrupted deletions
    // never leave orphaned parent codes behind.
    val parentAccessLastCodes = try {
        TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_PARENT_ACCESS)
            .get().await().documents
            .mapNotNull { it.getString("lastCode")?.trim()?.takeIf { c -> c.isNotBlank() } }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    val prefKey = deletingCodesPrefKey(ownerUid, tid)
    val persistedCodes = childPrefs.getStringSet(prefKey, emptySet()).orEmpty()
    val allKnownCodes = extractParentCodesForDeletion(
        studentCodes = studentsList.map { it.second },
        parentAccessLastCodes = parentAccessLastCodes,
        persistedCodes = persistedCodes + extraParentCodes
    )
    if (allKnownCodes.isNotEmpty()) {
        childPrefs.edit { putStringSet(prefKey, allKnownCodes) }
    }

    val membersSnap = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_MEMBERS).get().await()
    val supportingTeacherUids = membersSnap.documents
        .filter { it.id != ownerUid && it.getString("role") == "TEACHER" }
        .map { it.id }

    val steps = TuitionDeletionOrder.plan(
        ownerUid = ownerUid,
        students = studentsList,
        supportingTeacherUids = supportingTeacherUids,
        extraParentCodes = allKnownCodes
    )

    for (step in steps) {
        when (step) {
            TuitionDeletionStep.MarkDeleting -> Unit // Already transitioned above.
            is TuitionDeletionStep.DeleteSubcollection -> {
                val refs = TuitionPaths.tuitionCollection(db, tid, step.name)
                    .get().await().documents.map { it.reference }
                refs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it) }
                    batch.commit().await()
                }
            }
            is TuitionDeletionStep.DeleteStudent -> {
                db.runTransaction { tx ->
                    val tSnap = tx.get(tRef)
                    if (!tSnap.exists()) return@runTransaction
                    val currentCount = tSnap.getLong("studentCount") ?: 0L
                    val sRef = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_STUDENTS)
                        .document(step.studentId)
                    val sSnap = tx.get(sRef)
                    val codeRef = step.parentCode.takeIf { it.isNotBlank() }
                        ?.let { TuitionPaths.codeDoc(db, it) }
                    val codeSnap = codeRef?.let { tx.get(it) }
                    if (!sSnap.exists()) {
                        // Still remove a stray parent code belonging to this tuition before DELETED.
                        if (codeRef != null && codeSnap != null && codeSnap.exists() &&
                            codeSnap.getString("tuitionId") == tid
                        ) {
                            tx.delete(codeRef)
                        }
                        return@runTransaction
                    }
                    if (codeRef != null && codeSnap != null && codeSnap.exists() &&
                        codeSnap.getString("tuitionId") == tid
                    ) {
                        tx.delete(codeRef)
                    }
                    tx.delete(sRef)
                    tx.update(
                        tRef,
                        TuitionPaths.studentDeleteTuitionUpdate(
                            newCount = currentCount - 1L,
                            studentId = step.studentId
                        )
                    )
                }.await()
            }
            is TuitionDeletionStep.DeleteParentCode -> {
                val codeRef = TuitionPaths.codeDoc(db, step.code)
                val codeSnap = codeRef.get().await()
                if (codeSnap.exists() && codeSnap.getString("tuitionId") == tid) {
                    codeRef.delete().await()
                }
            }
            is TuitionDeletionStep.RemoveSupportingTeacher -> {
                db.runTransaction { tx ->
                    val tSnap = tx.get(tRef)
                    if (!tSnap.exists()) return@runTransaction
                    val currentStaff = tSnap.getLong("staffCount") ?: 1L
                    val mRef = TuitionPaths.memberDoc(db, tid, step.uid)
                    val mSnap = tx.get(mRef)
                    if (!mSnap.exists()) return@runTransaction
                    tx.delete(mRef)
                    tx.update(
                        tRef,
                        TuitionPaths.staffRemoveTuitionUpdate(
                            newCount = currentStaff - 1L,
                            memberUid = step.uid
                        )
                    )
                }.await()
            }
            is TuitionDeletionStep.MarkDeletedTombstone -> {
                val batch = db.batch()
                batch.delete(TuitionPaths.memberDoc(db, tid, step.ownerUid))
                batch.update(tRef, TuitionPaths.tuitionDeletedUpdate(step.ownerUid))
                batch.commit().await()
            }
        }
    }

    childPrefs.edit { remove(prefKey) }
}

/**
 * Deletes an owned tuition (or resumes an interrupted DELETING run) after re-authentication
 * and exact tuition name confirmation. Clears local caches, files, and notifications for that
 * tuition, and cancels background checks if no other memberships remain.
 */
fun AppVM.deleteTuitionWithReauth(
    uiContext: Context,
    tuitionId: String,
    tuitionName: String,
    typedName: String,
    password: String? = null,
    onResult: (error: String?, cancelled: Boolean) -> Unit
) {
    val currentUser = auth.currentUser ?: run {
        onResult(str(R.string.err_sign_in_first), false)
        return
    }
    val uid = currentUser.uid
    val cleanTid = tuitionId.trim()
    if (cleanTid.isBlank()) {
        onResult(str(R.string.tuition_delete_failed), false)
        return
    }
    if (!matchesTuitionNameConfirmation(typedName, tuitionName)) {
        onResult(str(R.string.tuition_delete_name_mismatch), false)
        return
    }
    val usePassword = usesPasswordAuth()

    viewModelScope.launch {
        try {
            val reauth = if (usePassword) {
                reauthenticateWithPassword(uiContext, password.orEmpty())
            } else {
                reauthenticateWithGoogle(uiContext)
            }
            when (reauth) {
                ReauthResult.Cancelled -> {
                    onResult(null, true)
                    return@launch
                }
                ReauthResult.WrongAccount -> {
                    onResult(str(R.string.account_delete_wrong_account), false)
                    return@launch
                }
                is ReauthResult.Error -> {
                    onResult(reauth.message, false)
                    return@launch
                }
                ReauthResult.Success -> Unit
            }

            // Confirm ownership on the server before starting or resuming deletion.
            val memberSnap = try {
                TuitionPaths.memberDoc(db, cleanTid, uid).get().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) null else throw e
            }
            if (memberSnap != null && (!memberSnap.exists() || memberSnap.getString("role") != "OWNER")) {
                onResult(str(R.string.team_owner_only_sub), false)
                return@launch
            }

            deleteTuitionData(cleanTid, uid)

            // Best-effort cleanup of the owner's convenience index so deleted tuition drops off immediately.
            try {
                TuitionPaths.userDoc(db, uid)
                    .update("tuitionIds", FieldValue.arrayRemove(cleanTid))
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }

            withContext(NonCancellable) {
                val remaining = tuitionMemberships.value.filter { it.tuitionId != cleanTid }
                val shouldCancelScheduler = remaining.isEmpty()
                clearSessionScope(
                    oldUid = uid,
                    oldTuitionId = cleanTid,
                    cancelScheduler = shouldCancelScheduler
                )
                childPrefs.edit {
                    remove(deletingCodesPrefKey(uid, cleanTid))
                    remove("child_${uid}_$cleanTid")
                    if (childPrefs.getString("active_tuition_$uid", null) == cleanTid) {
                        remove("active_tuition_$uid")
                    }
                }
                tuitionMemberships.value = remaining
                if (activeTuitionId.value == cleanTid) {
                    activeTuitionId.value = ""
                }
                message = str(R.string.tuition_deleted_msg, tuitionName)
                loadProfile()
            }
            onResult(null, false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, TuitionPaths.tuitionPath(cleanTid))
            onResult(friendlyErr(e, R.string.tuition_delete_failed), false)
        }
    }
}

private suspend fun AppVM.leaveOrUnlinkTuition(tid: String, uid: String) {
    val tRef = TuitionPaths.tuitionDoc(db, tid)
    val tSnap = tRef.get().await()
    if (!tSnap.exists() || tSnap.getString("status") == TUITION_STATUS_DELETED) return

    // Supporting teacher voluntary departure (must decrement staffCount atomically).
    val mRef = TuitionPaths.memberDoc(db, tid, uid)
    val mSnap = mRef.get().await()
    if (mSnap.exists() && mSnap.getString("role") == "TEACHER") {
        db.runTransaction { tx ->
            val freshT = tx.get(tRef)
            val freshM = tx.get(mRef)
            if (!freshT.exists() || !freshM.exists()) return@runTransaction
            val currentStaff = freshT.getLong("staffCount") ?: 1L
            tx.delete(mRef)
            tx.update(
                tRef,
                TuitionPaths.staffRemoveTuitionUpdate(
                    newCount = currentStaff - 1L,
                    memberUid = uid
                )
            )
        }.await()
    }

    // Parent access cleanup inside this tuition (leaves other tuitions & tuition data untouched).
    val pRef = TuitionPaths.parentAccessDoc(db, tid, uid)
    val pSnap = pRef.get().await()
    if (pSnap.exists()) {
        pRef.delete().await()
    }
}

/**
 * Deletes the signed-in user's Tuition Tracker profile and Firebase Auth account.
 * Re-authenticates with Google or password first so cancelling leaves all cloud data intact.
 * - Owners MUST delete all owned tuitions (ACTIVE or DELETING) first; otherwise deletion is blocked.
 * - Supporting teachers and parents remove only their own access/link, never touching tuition data
 *   or any other tuition.
 */
fun AppVM.deleteAccount(
    uiContext: Context,
    password: String? = null,
    onResult: (error: String?, cancelled: Boolean) -> Unit
) {
    val currentUser = auth.currentUser ?: run {
        onResult(str(R.string.err_sign_in_first), false)
        return
    }
    val uid = currentUser.uid
    val usePassword = usesPasswordAuth()

    viewModelScope.launch {
        try {
            val reauth = if (usePassword) {
                reauthenticateWithPassword(uiContext, password.orEmpty())
            } else {
                reauthenticateWithGoogle(uiContext)
            }
            when (reauth) {
                ReauthResult.Cancelled -> {
                    onResult(null, true)
                    return@launch
                }
                ReauthResult.WrongAccount -> {
                    onResult(str(R.string.account_delete_wrong_account), false)
                    return@launch
                }
                is ReauthResult.Error -> {
                    onResult(reauth.message, false)
                    return@launch
                }
                ReauthResult.Success -> Unit
            }

            if (currentUser.isEmailVerified) {
                val profileDoc = TuitionPaths.userDoc(db, uid)
                val profileSnap = profileDoc.get().await()
                val profile = if (profileSnap.exists()) {
                    profileSnap.toObject(UserProfile::class.java)?.copy(id = uid)
                } else {
                    null
                }
                val candidateIds = buildSet {
                    profile?.tuitionIds.orEmpty().filter { it.isNotBlank() }.forEach { add(it) }
                    profile?.childLinks.orEmpty().map { it.tuitionId }.filter { it.isNotBlank() }.forEach { add(it) }
                    currentTuitionIdOrNull()?.let { add(it) }
                }

                // Server-side guard: owners must delete every owned non-DELETED tuition first.
                val blockingNames = mutableListOf<String>()
                val toLeave = mutableListOf<String>()
                for (tid in candidateIds) {
                    val tSnap = try {
                        TuitionPaths.tuitionDoc(db, tid).get().await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: FirebaseFirestoreException) {
                        if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) null else throw e
                    }
                    if (tSnap == null || !tSnap.exists() || tSnap.getString("status") == TUITION_STATUS_DELETED) {
                        continue
                    }
                    val mSnap = try {
                        TuitionPaths.memberDoc(db, tid, uid).get().await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: FirebaseFirestoreException) {
                        if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) null else throw e
                    }
                    val isOwner = mSnap != null && mSnap.exists() && mSnap.getString("role") == "OWNER"
                    if (isOwner) {
                        blockingNames += tSnap.getString("name")?.takeIf { it.isNotBlank() } ?: tid
                    } else {
                        toLeave += tid
                    }
                }

                if (blockingNames.isNotEmpty()) {
                    onResult(
                        str(R.string.account_delete_owner_blocked_err, blockingNames.joinToString(", ")),
                        false
                    )
                    return@launch
                }

                for (tid in toLeave) {
                    try {
                        leaveOrUnlinkTuition(tid, uid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: FirebaseFirestoreException) {
                        if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                    }
                }

                if (profileSnap.exists()) {
                    profileDoc.delete().await()
                }
            }

            // Remove Firebase Auth account.
            currentUser.delete().await()

            // Clear listeners, caches, downloaded/exported files, notifications, background checks, prefs, and Credential Manager state.
            withContext(NonCancellable) {
                val app = getApplication<Application>()
                clearSessionScope(
                    oldUid = uid,
                    oldTuitionId = currentTuitionIdOrNull(),
                    cancelScheduler = true
                )
                profileError.value = null
                tuitionMemberships.value = emptyList()
                activeTuitionId.value = ""
                lastLoadedUid = null
                val keysToRemove = childPrefs.all.keys.filter { key ->
                    key == "child_$uid" ||
                        key.startsWith("child_${uid}_") ||
                        key == "active_tuition_$uid" ||
                        key.startsWith("deleting_codes_${uid}_")
                }
                if (keysToRemove.isNotEmpty()) {
                    childPrefs.edit { keysToRemove.forEach { remove(it) } }
                }
                try {
                    CredentialManager.create(app)
                        .clearCredentialState(ClearCredentialStateRequest())
                } catch (_: Exception) {
                }
                user = null
                signedIn = false
                emailNeedsVerification = false
                currentEmail = ""
                message = str(R.string.account_deleted_msg)
            }
            onResult(null, false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            onResult(friendlyErr(e, R.string.account_delete_failed), false)
        }
    }
}
