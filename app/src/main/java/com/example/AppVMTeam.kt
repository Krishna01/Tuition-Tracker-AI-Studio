package com.example

import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class CreateTuitionError {
    EMPTY_NAME,
    EMPTY_TUITION_NAME,
    RESPONSIBILITY_NOT_ACCEPTED
}

enum class InviteEmailError {
    EMPTY,
    INVALID_FORMAT,
    SELF_INVITE
}

sealed class InviteLookupResult {
    data class Found(val tuitionId: String, val invite: TuitionInvite) : InviteLookupResult()
    data class AlreadyHandled(val status: String) : InviteLookupResult()
    data object AlreadyDeclined : InviteLookupResult()
    data object NotFound : InviteLookupResult()
    data class Error(val message: String) : InviteLookupResult()
}

internal fun validateCreateTuition(
    displayName: String,
    tuitionName: String,
    responsibilityAccepted: Boolean
): CreateTuitionError? = when {
    displayName.trim().isBlank() -> CreateTuitionError.EMPTY_NAME
    tuitionName.trim().isBlank() -> CreateTuitionError.EMPTY_TUITION_NAME
    !responsibilityAccepted -> CreateTuitionError.RESPONSIBILITY_NOT_ACCEPTED
    else -> null
}

internal fun normalizeInviteEmail(raw: String): String =
    raw.trim().lowercase()

private val INVITE_EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

internal fun validateTeacherInviteEmail(raw: String, currentEmail: String): InviteEmailError? {
    val clean = normalizeInviteEmail(raw)
    return when {
        clean.isBlank() -> InviteEmailError.EMPTY
        clean.length > 254 || !INVITE_EMAIL_REGEX.matches(clean) -> InviteEmailError.INVALID_FORMAT
        clean == normalizeInviteEmail(currentEmail) -> InviteEmailError.SELF_INVITE
        else -> null
    }
}

internal fun declinedInvitePrefKey(uid: String, tuitionId: String): String =
    "declined_invite_${uid}_${tuitionId.trim()}"

/** Centralized role-gating check used by Drawer, TopAppBar, and screen routing. */
internal fun isNavAllowedForUser(route: String, user: User): Boolean = when (route) {
    "payment", "export", "studentForm" -> user.isOwner()
    "fees" -> user.isOwner() || user.role == "PARENT"
    "students", "studentView", "team" -> user.isStaff() || (user.role == "TEACHER" && user.tuitionRole.isBlank())
    "profile" -> user.role != "TEACHER"
    "allChildren" -> true
    else -> true
}

internal fun roleLabelRes(tuitionRole: String): Int = when (tuitionRole) {
    "OWNER" -> R.string.role_owner
    "TEACHER" -> R.string.role_supporting_teacher
    else -> R.string.role_parent
}

/** Loads active tuition metadata, team members, and invites (respecting owner-only list rules). */
fun AppVM.loadTeam() {
    val u = user ?: return
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    teamLoading.value = true
    teamError.value = null
    viewModelScope.launch {
        try {
            val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            val tSnap = TuitionPaths.tuitionDoc(db, tid).get().await()
            if (token != scopeToken) return@launch
            activeTuitionMeta.value = if (tSnap.exists()) {
                tSnap.toObject(Tuition::class.java, behavior)?.copy(id = tSnap.id)
            } else {
                null
            }

            if (u.isOwner()) {
                val membersSnap = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_MEMBERS).get().await()
                val invitesSnap = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_INVITES).get().await()
                if (token != scopeToken) return@launch
                teamMembers.value = membersSnap.documents
                    .mapNotNull { it.toObject(TuitionMember::class.java, behavior)?.copy(id = it.id) }
                    .sortedWith(compareBy<TuitionMember> { if (it.role == "OWNER") 0 else 1 }.thenBy { it.displayName.lowercase() })
                teamInvites.value = invitesSnap.documents
                    .mapNotNull { it.toObject(TuitionInvite::class.java, behavior)?.copy(id = it.id) }
                    .sortedWith(
                        compareBy<TuitionInvite> {
                            when (it.status) {
                                "PENDING" -> 0
                                "ACCEPTED" -> 1
                                else -> 2
                            }
                        }.thenBy { it.email }
                    )
            } else {
                val selfSnap = TuitionPaths.memberDoc(db, tid, u.id).get().await()
                if (token != scopeToken) return@launch
                val selfMember = if (selfSnap.exists()) {
                    selfSnap.toObject(TuitionMember::class.java, behavior)?.copy(id = selfSnap.id)
                } else {
                    null
                }
                teamMembers.value = listOfNotNull(selfMember)
                teamInvites.value = emptyList()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_MEMBERS))
            teamError.value = friendlyErr(e, R.string.team_err_load)
        } finally {
            if (token == scopeToken) teamLoading.value = false
        }
    }
}

/** Creates an additional tuition for an already signed-in verified user and switches into it. */
fun AppVM.createAdditionalTuition(
    tuitionName: String,
    responsibilityAccepted: Boolean,
    onDone: (error: String?) -> Unit
) {
    val cu = auth.currentUser ?: run { onDone(str(R.string.err_sign_in_first)); return }
    val uid = cu.uid
    val displayName = user?.name?.takeIf { it.isNotBlank() } ?: cu.displayName.orEmpty().ifBlank { cu.email.orEmpty().substringBefore("@") }
    val cleanTuition = tuitionName.trim()
    when (validateCreateTuition(displayName, cleanTuition, responsibilityAccepted)) {
        CreateTuitionError.EMPTY_NAME -> { onDone(str(R.string.err_enter_name)); return }
        CreateTuitionError.EMPTY_TUITION_NAME -> { onDone(str(R.string.tuition_err_name)); return }
        CreateTuitionError.RESPONSIBILITY_NOT_ACCEPTED -> { onDone(str(R.string.tuition_err_responsibility)); return }
        null -> Unit
    }
    if (tuitionMemberships.value.size >= MAX_TUITIONS_PER_USER) {
        onDone(str(R.string.tuition_err_limit))
        return
    }
    viewModelScope.launch {
        try {
            val userRef = TuitionPaths.userDoc(db, uid)
            val userSnap = userRef.get().await()
            val tid = db.collection(TuitionPaths.COL_TUITIONS).document().id
            val batch = db.batch()
            batch.set(
                TuitionPaths.tuitionDoc(db, tid),
                TuitionPaths.newTuitionPayload(name = cleanTuition, ownerUid = uid)
            )
            batch.set(
                TuitionPaths.memberDoc(db, tid, uid),
                TuitionPaths.newOwnerMemberPayload(
                    email = cu.email.orEmpty(),
                    displayName = displayName,
                    ownerUid = uid
                )
            )
            if (userSnap.exists()) {
                batch.update(userRef, "tuitionIds", FieldValue.arrayUnion(tid))
            } else {
                batch.set(
                    userRef,
                    mapOf(
                        "name" to displayName.take(100),
                        "email" to normalizeInviteEmail(cu.email.orEmpty()).take(254),
                        "tuitionIds" to listOf(tid),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            childPrefs.edit { putString("active_tuition_$uid", tid) }
            message = str(R.string.tuition_created_msg, cleanTuition)
            loadProfile()
            onDone(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, TuitionPaths.COL_TUITIONS)
            onDone(friendlyErr(e, R.string.err_create_teacher))
        }
    }
}

/** Owner invites a supporting teacher by verified email address. */
fun AppVM.inviteTeacher(rawEmail: String, onDone: (error: String?) -> Unit) {
    val u = user ?: run { onDone(str(R.string.err_sign_in_first)); return }
    if (!u.isOwner()) { onDone(str(R.string.team_owner_only_msg)); return }
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val myEmail = auth.currentUser?.email.orEmpty()
    when (validateTeacherInviteEmail(rawEmail, myEmail)) {
        InviteEmailError.EMPTY -> { onDone(str(R.string.team_err_email_empty)); return }
        InviteEmailError.INVALID_FORMAT -> { onDone(str(R.string.team_err_email_invalid)); return }
        InviteEmailError.SELF_INVITE -> { onDone(str(R.string.team_err_self_invite)); return }
        null -> Unit
    }
    val email = normalizeInviteEmail(rawEmail)
    val meta = activeTuitionMeta.value
    if (meta != null && meta.staffCount >= meta.maxStaff) {
        onDone(str(R.string.team_err_staff_full, meta.maxStaff))
        return
    }
    viewModelScope.launch {
        try {
            val invRef = TuitionPaths.inviteDoc(db, tid, email)
            val existing = invRef.get().await()
            if (token != scopeToken) return@launch
            if (existing.exists()) {
                when (existing.getString("status")) {
                    "PENDING" -> { onDone(str(R.string.team_err_already_invited)); return@launch }
                    "ACCEPTED" -> { onDone(str(R.string.team_err_already_member)); return@launch }
                    else -> invRef.delete().await()
                }
            }
            invRef.set(
                mapOf(
                    "email" to email,
                    "role" to "TEACHER",
                    "status" to "PENDING",
                    "invitedBy" to u.id,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (token != scopeToken) return@launch
            message = str(R.string.team_invite_sent, email)
            loadTeam()
            onDone(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.CREATE, TuitionPaths.subPath(tid, TuitionPaths.SUB_INVITES))
            onDone(friendlyErr(e, R.string.team_err_invite))
        }
    }
}

/** Owner revokes a pending invite. */
fun AppVM.revokeInvite(invite: TuitionInvite, onDone: ((Boolean) -> Unit)? = null) {
    val u = user ?: run { onDone?.invoke(false); return }
    if (!u.isOwner()) { onDone?.invoke(false); return }
    val tid = currentTuitionIdOrNull() ?: run { onDone?.invoke(false); return }
    val token = scopeToken
    val email = normalizeInviteEmail(invite.email.ifBlank { invite.id })
    ioResult(TuitionPaths.docPath(tid, TuitionPaths.SUB_INVITES, email), OperationType.UPDATE, onDone) {
        TuitionPaths.inviteDoc(db, tid, email).update(
            mapOf(
                "status" to "REVOKED",
                "revokedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        if (token == scopeToken) {
            message = str(R.string.team_invite_revoked, email)
            loadTeam()
        }
        true
    }
}

/** Owner removes exactly one supporting teacher atomically with staffCount - 1. */
fun AppVM.removeSupportingTeacher(member: TuitionMember, onDone: ((Boolean) -> Unit)? = null) {
    val u = user ?: run { onDone?.invoke(false); return }
    if (!u.isOwner() || member.id == u.id || member.role != "TEACHER") {
        onDone?.invoke(false)
        return
    }
    val tid = currentTuitionIdOrNull() ?: run { onDone?.invoke(false); return }
    val token = scopeToken
    ioResult(TuitionPaths.docPath(tid, TuitionPaths.SUB_MEMBERS, member.id), OperationType.DELETE, onDone) {
        val tRef = TuitionPaths.tuitionDoc(db, tid)
        val mRef = TuitionPaths.memberDoc(db, tid, member.id)
        db.runTransaction { tx ->
            val tSnap = tx.get(tRef)
            val mSnap = tx.get(mRef)
            if (!tSnap.exists() || !mSnap.exists()) return@runTransaction
            val currentStaff = tSnap.getLong("staffCount") ?: 1L
            tx.delete(mRef)
            tx.update(tRef, TuitionPaths.staffRemoveTuitionUpdate(currentStaff - 1L, member.id))
        }.await()
        if (token == scopeToken) {
            message = str(R.string.team_member_removed, member.displayName.ifBlank { member.email })
            loadTeam()
        }
        true
    }
}

/** Supporting teacher leaves the active tuition atomically with staffCount - 1. */
fun AppVM.leaveActiveTuition(onDone: (error: String?) -> Unit) {
    val u = user ?: run { onDone(str(R.string.err_sign_in_first)); return }
    if (!u.isSupportingTeacher()) { onDone(str(R.string.team_owner_cannot_leave)); return }
    val tid = currentTuitionIdOrNull() ?: return
    val uid = u.id
    viewModelScope.launch {
        try {
            val tRef = TuitionPaths.tuitionDoc(db, tid)
            val mRef = TuitionPaths.memberDoc(db, tid, uid)
            val uRef = TuitionPaths.userDoc(db, uid)
            db.runTransaction { tx ->
                val tSnap = tx.get(tRef)
                val mSnap = tx.get(mRef)
                val uSnap = tx.get(uRef)
                if (!tSnap.exists() || !mSnap.exists()) return@runTransaction
                val currentStaff = tSnap.getLong("staffCount") ?: 1L
                tx.delete(mRef)
                tx.update(tRef, TuitionPaths.staffRemoveTuitionUpdate(currentStaff - 1L, uid))
                if (uSnap.exists()) {
                    tx.update(uRef, "tuitionIds", FieldValue.arrayRemove(tid))
                }
            }.await()
            clearSessionScope(oldUid = uid, oldTuitionId = tid, cancelScheduler = false)
            childPrefs.edit { remove("active_tuition_$uid") }
            message = str(R.string.team_left_tuition)
            loadProfile()
            onDone(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, TuitionPaths.docPath(tid, TuitionPaths.SUB_MEMBERS, uid))
            onDone(friendlyErr(e, R.string.team_err_leave))
        }
    }
}

/**
 * Checks if the signed-in verified email has an invite inside [tuitionId].
 * Reads only `invites/{emailLower}` because non-members cannot read `/tuitions/{tid}`.
 */
fun AppVM.lookupInvite(tuitionId: String, onResult: (InviteLookupResult) -> Unit) {
    val cu = auth.currentUser ?: run { onResult(InviteLookupResult.Error(str(R.string.err_sign_in_first))); return }
    val tid = tuitionId.trim()
    val email = normalizeInviteEmail(cu.email.orEmpty())
    if (tid.isBlank() || email.isBlank()) {
        onResult(InviteLookupResult.Error(str(R.string.invite_err_tuition_id)))
        return
    }
    if (childPrefs.getBoolean(declinedInvitePrefKey(cu.uid, tid), false)) {
        onResult(InviteLookupResult.AlreadyDeclined)
        return
    }
    viewModelScope.launch {
        try {
            val snap = TuitionPaths.inviteDoc(db, tid, email).get().await()
            if (!snap.exists()) {
                onResult(InviteLookupResult.NotFound)
                return@launch
            }
            val invite = snap.toObject(TuitionInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(id = snap.id) ?: run {
                onResult(InviteLookupResult.NotFound)
                return@launch
            }
            if (invite.status == "PENDING") {
                onResult(InviteLookupResult.Found(tid, invite))
            } else {
                onResult(InviteLookupResult.AlreadyHandled(invite.status))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                onResult(InviteLookupResult.NotFound)
            } else {
                handleFirestoreError(e, OperationType.GET, TuitionPaths.docPath(tid, TuitionPaths.SUB_INVITES, email))
                onResult(InviteLookupResult.Error(friendlyErr(e, R.string.invite_err_lookup)))
            }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, TuitionPaths.docPath(tid, TuitionPaths.SUB_INVITES, email))
            onResult(InviteLookupResult.Error(friendlyErr(e, R.string.invite_err_lookup)))
        }
    }
}

/**
 * Atomically accepts a PENDING teacher invite without reading `/tuitions/{tid}`
 * (using FieldValue.increment(1) to match firestore.rules branch 6).
 */
fun AppVM.acceptInvite(
    tuitionId: String,
    invite: TuitionInvite,
    displayName: String,
    onDone: (error: String?) -> Unit
) {
    val cu = auth.currentUser ?: run { onDone(str(R.string.err_sign_in_first)); return }
    val uid = cu.uid
    val tid = tuitionId.trim()
    val email = normalizeInviteEmail(cu.email.orEmpty())
    val cleanName = displayName.trim().ifBlank { cu.displayName.orEmpty().ifBlank { email.substringBefore("@") } }.take(100)
    if (tid.isBlank() || email.isBlank() || invite.invitedBy.isBlank()) {
        onDone(str(R.string.invite_err_not_found))
        return
    }
    viewModelScope.launch {
        try {
            val userRef = TuitionPaths.userDoc(db, uid)
            val userSnap = userRef.get().await()
            val batch = db.batch()
            batch.update(
                TuitionPaths.tuitionDoc(db, tid),
                mapOf(
                    "staffCount" to FieldValue.increment(1L),
                    "lastStaffOp" to STAFF_OP_ADD,
                    "lastStaffUid" to uid
                )
            )
            batch.update(
                TuitionPaths.inviteDoc(db, tid, email),
                mapOf(
                    "status" to "ACCEPTED",
                    "acceptedBy" to uid,
                    "acceptedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                TuitionPaths.memberDoc(db, tid, uid),
                mapOf(
                    "role" to "TEACHER",
                    "email" to email,
                    "displayName" to cleanName,
                    "addedBy" to invite.invitedBy,
                    "addedAt" to FieldValue.serverTimestamp()
                )
            )
            if (userSnap.exists()) {
                batch.update(userRef, "tuitionIds", FieldValue.arrayUnion(tid))
            } else {
                batch.set(
                    userRef,
                    mapOf(
                        "name" to cleanName,
                        "email" to email,
                        "tuitionIds" to listOf(tid),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            childPrefs.edit {
                remove(declinedInvitePrefKey(uid, tid))
                putString("active_tuition_$uid", tid)
            }
            message = str(R.string.invite_accepted_msg)
            loadProfile()
            onDone(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, TuitionPaths.docPath(tid, TuitionPaths.SUB_INVITES, email))
            onDone(friendlyErr(e, R.string.invite_err_accept))
        }
    }
}

/**
 * Declines an invite locally (firestore.rules intentionally restricts invitee updates to ACCEPTED only,
 * so declining hides the invite locally without joining or modifying server records).
 */
fun AppVM.declineInvite(tuitionId: String) {
    val uid = auth.currentUser?.uid ?: return
    val tid = tuitionId.trim()
    if (tid.isBlank()) return
    childPrefs.edit { putBoolean(declinedInvitePrefKey(uid, tid), true) }
    message = str(R.string.invite_declined_msg)
}
