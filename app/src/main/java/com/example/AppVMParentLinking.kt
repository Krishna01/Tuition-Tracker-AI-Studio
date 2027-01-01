package com.example

import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class ParentCodeError {
    EMPTY_NAME,
    INVALID_FORMAT,
    WRONG_CODE,
    REVOKED,
    ALREADY_USED,
    CONSENT_NOT_ACCEPTED,
    MAX_CHILDREN_IN_TUITION,
    MAX_CHILDREN_TOTAL,
    TUITION_UNAVAILABLE
}

sealed class ParentCodeCheckResult {
    data class Valid(val tuitionId: String, val studentId: String) : ParentCodeCheckResult()
    data class Invalid(val error: ParentCodeError) : ParentCodeCheckResult()
}

data class LinkedChildSummary(
    val tuitionId: String,
    val tuitionName: String,
    val studentId: String,
    val studentName: String,
    val grade: String = "",
    val batchTime: String = ""
)

data class TuitionChildrenGroup(
    val tuitionId: String,
    val tuitionName: String,
    val children: List<LinkedChildSummary>,
    val unavailable: Boolean = false
)

internal fun normalizeParentCode(raw: String): String =
    raw.uppercase().filter { it.isLetterOrDigit() }

internal fun validateParentSetup(
    name: String,
    rawCode: String,
    adultConfirmed: Boolean,
    consentAccepted: Boolean
): ParentCodeError? {
    val cleanCode = normalizeParentCode(rawCode)
    return when {
        name.trim().isBlank() -> ParentCodeError.EMPTY_NAME
        cleanCode.length != 8 -> ParentCodeError.INVALID_FORMAT
        !adultConfirmed || !consentAccepted -> ParentCodeError.CONSENT_NOT_ACCEPTED
        else -> null
    }
}

internal fun classifyParentCodeSnapshot(
    exists: Boolean,
    active: Boolean,
    used: Boolean,
    type: String?,
    tuitionId: String?,
    studentId: String?,
    alreadyLinkedInTuition: Set<String>
): ParentCodeCheckResult {
    if (!exists) return ParentCodeCheckResult.Invalid(ParentCodeError.WRONG_CODE)
    if (used) return ParentCodeCheckResult.Invalid(ParentCodeError.ALREADY_USED)
    if (!active) return ParentCodeCheckResult.Invalid(ParentCodeError.REVOKED)
    if (type != null && type.isNotBlank() && type != "PARENT") {
        return ParentCodeCheckResult.Invalid(ParentCodeError.WRONG_CODE)
    }
    val tid = tuitionId?.trim().orEmpty()
    val sid = studentId?.trim().orEmpty()
    if (tid.isBlank() || sid.isBlank()) {
        return ParentCodeCheckResult.Invalid(ParentCodeError.WRONG_CODE)
    }
    if (sid in alreadyLinkedInTuition) {
        return ParentCodeCheckResult.Invalid(ParentCodeError.ALREADY_USED)
    }
    return ParentCodeCheckResult.Valid(tuitionId = tid, studentId = sid)
}

internal fun mapParentCodeException(isPermissionDenied: Boolean): ParentCodeError =
    if (isPermissionDenied) ParentCodeError.REVOKED else ParentCodeError.WRONG_CODE

internal fun buildParentAccessCreatePayload(
    studentId: String,
    code: String,
    consentVersion: String = CONSENT_VERSION_TESTING,
    consentAt: Any = FieldValue.serverTimestamp()
): Map<String, Any> = mapOf(
    "studentIds" to listOf(studentId),
    "lastCode" to code,
    "adultConfirmed" to true,
    "consentAccepted" to true,
    "consentAt" to consentAt,
    "consentVersion" to consentVersion
)

internal fun buildParentAccessAddChildPayload(
    nextStudentIds: List<String>,
    code: String,
    consentVersion: String = CONSENT_VERSION_TESTING,
    consentAt: Any = FieldValue.serverTimestamp()
): Map<String, Any> = mapOf(
    "studentIds" to nextStudentIds,
    "lastCode" to code,
    "consentAt" to consentAt,
    "consentVersion" to consentVersion
)

internal fun parentCodeErrorMessageRes(error: ParentCodeError): Int = when (error) {
    ParentCodeError.EMPTY_NAME -> R.string.err_enter_name
    ParentCodeError.INVALID_FORMAT -> R.string.err_enter_code_8
    ParentCodeError.WRONG_CODE -> R.string.err_code_not_found
    ParentCodeError.REVOKED -> R.string.err_code_revoked
    ParentCodeError.ALREADY_USED -> R.string.err_code_already_used
    ParentCodeError.CONSENT_NOT_ACCEPTED -> R.string.parent_consent_err_required
    ParentCodeError.MAX_CHILDREN_IN_TUITION -> R.string.err_max_children
    ParentCodeError.MAX_CHILDREN_TOTAL -> R.string.err_max_children_total
    ParentCodeError.TUITION_UNAVAILABLE -> R.string.err_code_tuition_unavailable
}

internal fun buildUnavailableTuitionGroups(
    profileChildLinks: List<ChildLink>,
    loadedTuitionIds: Set<String>
): List<TuitionChildrenGroup> =
    profileChildLinks
        .map { it.tuitionId.trim() }
        .filter { it.isNotBlank() && it !in loadedTuitionIds }
        .distinct()
        .map { tid ->
            TuitionChildrenGroup(
                tuitionId = tid,
                tuitionName = tid,
                children = emptyList(),
                unavailable = true
            )
        }

/**
 * Links a child from ANY active tuition using an 8-character parent code.
 * Requires the 18+/guardian consent checkbox per tuition and saves the consent timestamp.
 */
fun AppVM.linkChildByCode(
    rawCode: String,
    adultConfirmed: Boolean,
    consentAccepted: Boolean,
    cb: (String?) -> Unit
) {
    val cu = auth.currentUser ?: run { cb(str(R.string.err_sign_in_first)); return }
    val uid = cu.uid
    val code = normalizeParentCode(rawCode)
    if (code.length != 8) {
        cb(str(R.string.err_enter_code_8))
        return
    }
    if (!adultConfirmed || !consentAccepted) {
        cb(str(R.string.parent_consent_err_required))
        return
    }
    val oldTid = currentTuitionIdOrNull()
    val token = scopeToken

    viewModelScope.launch {
        try {
            val codeSnap = try {
                TuitionPaths.codeDoc(db, code).get().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    cb(str(parentCodeErrorMessageRes(mapParentCodeException(isPermissionDenied = true))))
                    return@launch
                }
                throw e
            }

            val prelim = classifyParentCodeSnapshot(
                exists = codeSnap.exists(),
                active = codeSnap.getBoolean("active") == true,
                used = codeSnap.getBoolean("used") == true,
                type = codeSnap.getString("type"),
                tuitionId = codeSnap.getString("tuitionId"),
                studentId = codeSnap.getString("studentId"),
                alreadyLinkedInTuition = emptySet()
            )
            val valid = when (prelim) {
                is ParentCodeCheckResult.Valid -> prelim
                is ParentCodeCheckResult.Invalid -> {
                    cb(str(parentCodeErrorMessageRes(prelim.error)))
                    return@launch
                }
            }
            val targetTid = valid.tuitionId
            val targetSid = valid.studentId

            // Check existing parentAccess for this tuition (allowed for own uid if tuition not DELETED).
            val accessSnap = try {
                TuitionPaths.parentAccessDoc(db, targetTid, uid).get().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    cb(str(R.string.err_code_tuition_unavailable))
                    return@launch
                }
                throw e
            }

            val existingKids = if (accessSnap.exists()) {
                accessSnap.toObject(ParentAccess::class.java)?.studentIds.orEmpty()
            } else {
                emptyList()
            }
            if (targetSid in existingKids) {
                cb(str(R.string.err_code_already_used))
                return@launch
            }
            if (existingKids.size >= 10) {
                cb(str(R.string.err_max_children))
                return@launch
            }

            val profileSnap = TuitionPaths.userDoc(db, uid).get().await()
            val profile = if (profileSnap.exists()) {
                profileSnap.toObject(UserProfile::class.java) ?: UserProfile()
            } else {
                UserProfile()
            }
            val alreadyInProfile = profile.childLinks.any { it.tuitionId == targetTid && it.studentId == targetSid }
            if (!alreadyInProfile && profile.childLinks.size >= MAX_CHILD_LINKS_PER_USER) {
                cb(str(R.string.err_max_children_total))
                return@launch
            }

            val accessRef = TuitionPaths.parentAccessDoc(db, targetTid, uid)
            val userRef = TuitionPaths.userDoc(db, uid)
            val batch = db.batch()
            if (accessSnap.exists()) {
                val nextKids = existingKids + targetSid
                batch.update(
                    accessRef,
                    buildParentAccessAddChildPayload(nextKids, code)
                )
            } else {
                batch.set(
                    accessRef,
                    buildParentAccessCreatePayload(targetSid, code)
                )
            }
            if (!alreadyInProfile) {
                batch.update(
                    userRef,
                    "childLinks",
                    FieldValue.arrayUnion(mapOf("tuitionId" to targetTid, "studentId" to targetSid))
                )
            }
            batch.commit().await()

            childPrefs.edit {
                putString("active_tuition_$uid", targetTid)
                putString("child_${uid}_$targetTid", targetSid)
            }
            if (oldTid != null && oldTid != targetTid && token == scopeToken) {
                clearSessionScope(oldUid = uid, oldTuitionId = oldTid, cancelScheduler = false)
            }
            message = str(R.string.link_child_success)
            loadProfile()
            cb(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            handleFirestoreError(e, OperationType.UPDATE, "codes/$code")
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                cb(str(R.string.err_code_revoked))
            } else {
                cb(friendlyErr(e, R.string.err_add_child_failed))
            }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "codes/$code")
            cb(friendlyErr(e, R.string.err_add_child_failed))
        }
    }
}

/**
 * Loads every linked child across all tuitions for the "All children" screen.
 * A revoked or deleted tuition is isolated and marked unavailable without stopping the others.
 */
fun AppVM.loadAllLinkedChildren() {
    val cu = auth.currentUser ?: return
    val uid = cu.uid
    val membershipsSnapshot = tuitionMemberships.value
    val parentMemberships = membershipsSnapshot.filter { it.role == "PARENT" && it.studentIds.isNotEmpty() }
    allChildrenLoading.value = true
    allChildrenHasUnavailable.value = false

    viewModelScope.launch {
        try {
            val groups = mutableListOf<TuitionChildrenGroup>()
            val loadedIds = mutableSetOf<String>()
            var sawUnavailable = false

            for (m in parentMemberships) {
                try {
                    val col = TuitionPaths.tuitionCollection(db, m.tuitionId, TuitionPaths.SUB_STUDENTS)
                    val kids = mutableListOf<LinkedChildSummary>()
                    for (sid in m.studentIds.distinct()) {
                        try {
                            val snap = col.document(sid).get().await()
                            if (snap.exists()) {
                                val st = snap.toObject(Student::class.java)?.copy(id = snap.id)
                                if (st != null) {
                                    kids += LinkedChildSummary(
                                        tuitionId = m.tuitionId,
                                        tuitionName = m.name.ifBlank { m.tuitionId },
                                        studentId = st.id,
                                        studentName = st.name,
                                        grade = st.grade,
                                        batchTime = st.batchTime
                                    )
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: FirebaseFirestoreException) {
                            // One student doc revoked/deleted does not stop other children.
                        }
                    }
                    groups += TuitionChildrenGroup(
                        tuitionId = m.tuitionId,
                        tuitionName = m.name.ifBlank { m.tuitionId },
                        children = kids
                    )
                    loadedIds += m.tuitionId
                } catch (e: CancellationException) {
                    throw e
                } catch (_: FirebaseFirestoreException) {
                    sawUnavailable = true
                    groups += TuitionChildrenGroup(
                        tuitionId = m.tuitionId,
                        tuitionName = m.name.ifBlank { m.tuitionId },
                        children = emptyList(),
                        unavailable = true
                    )
                    loadedIds += m.tuitionId
                }
            }

            // Detect any tuitions referenced in profile.childLinks that could not be loaded (revoked/deleted).
            try {
                val profileSnap = TuitionPaths.userDoc(db, uid).get().await()
                if (profileSnap.exists()) {
                    val profile = profileSnap.toObject(UserProfile::class.java) ?: UserProfile()
                    val unavailable = buildUnavailableTuitionGroups(profile.childLinks, loadedIds)
                    if (unavailable.isNotEmpty()) {
                        sawUnavailable = true
                        groups += unavailable
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best-effort unavailable detection only.
            }

            allChildrenHasUnavailable.value = sawUnavailable
            allChildrenGroups.value = groups
        } finally {
            allChildrenLoading.value = false
        }
    }
}

/** Switches to a target tuition and selects the requested child (or all children when null). */
fun AppVM.switchTuitionAndChild(
    targetTuitionId: String,
    targetStudentId: String?,
    onDone: ((Boolean) -> Unit)? = null
) {
    val cu = auth.currentUser ?: run { onDone?.invoke(false); return }
    val cleanTid = targetTuitionId.trim()
    val childKey = "child_${cu.uid}_$cleanTid"
    childPrefs.edit {
        putString(childKey, targetStudentId ?: "ALL")
    }
    if (currentTuitionIdOrNull() == cleanTid) {
        selectChild(targetStudentId)
        onDone?.invoke(true)
    } else {
        switchTuition(cleanTid, onDone)
    }
}
