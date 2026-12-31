package com.example

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

const val TUITION_STATUS_ACTIVE = "ACTIVE"
const val TUITION_STATUS_DELETING = "DELETING"
const val TUITION_STATUS_DELETED = "DELETED"

const val MAX_STUDENTS_PER_TUITION = 200L
const val MAX_STAFF_PER_TUITION = 10L
const val MAX_TUITIONS_PER_USER = 20
const val MAX_CHILD_LINKS_PER_USER = 30
const val CONSENT_VERSION_TESTING = "1.0"

const val STUDENT_OP_CREATE = "CREATE"
const val STUDENT_OP_DELETE = "DELETE"
const val STAFF_OP_ADD = "ADD"
const val STAFF_OP_REMOVE = "REMOVE"
const val STAFF_OP_DELETE_TUITION = "DELETE_TUITION"

/**
 * Single source of truth for all multi-tutor Firestore paths and rule-aligned payload builders.
 * Matches `firestore.rules` 1:1.
 */
object TuitionPaths {
    const val COL_USERS = "users"
    const val COL_CODES = "codes"
    const val COL_TUITIONS = "tuitions"

    const val SUB_MEMBERS = "members"
    const val SUB_INVITES = "invites"
    const val SUB_PARENT_ACCESS = "parentAccess"
    const val SUB_STUDENTS = "students"
    const val SUB_ATTENDANCE = "attendance"
    const val SUB_PRESENCE = "presence"
    const val SUB_PAYMENTS = "payments"
    const val SUB_PAYMENT_CLAIMS = "paymentClaims"
    const val SUB_CLAIM_PROOFS = "claimProofs"
    const val SUB_HOMEWORK = "homework"
    const val SUB_HOMEWORK_DATA = "homeworkData"
    const val SUB_CHATS = "chats"
    const val SUB_MESSAGES = "messages"
    const val SUB_PROGRESS = "progress"
    const val SUB_ANNOUNCEMENTS = "announcements"
    const val SUB_HOLIDAYS = "holidays"
    const val SUB_SETTINGS = "settings"

    val STUDENT_LINKED_SUBCOLLECTIONS = listOf(
        SUB_ATTENDANCE,
        SUB_PAYMENTS,
        SUB_HOMEWORK,
        SUB_HOMEWORK_DATA,
        SUB_PAYMENT_CLAIMS,
        SUB_CLAIM_PROOFS,
        SUB_MESSAGES,
        SUB_PROGRESS
    )

    val TUITION_NON_STUDENT_SUBCOLLECTIONS = listOf(
        SUB_ATTENDANCE,
        SUB_PAYMENTS,
        SUB_HOMEWORK,
        SUB_HOMEWORK_DATA,
        SUB_PAYMENT_CLAIMS,
        SUB_CLAIM_PROOFS,
        SUB_MESSAGES,
        SUB_CHATS,
        SUB_PRESENCE,
        SUB_ANNOUNCEMENTS,
        SUB_HOLIDAYS,
        SUB_PROGRESS,
        SUB_SETTINGS,
        SUB_INVITES,
        SUB_PARENT_ACCESS
    )

    fun userDoc(db: FirebaseFirestore, uid: String): DocumentReference =
        db.collection(COL_USERS).document(uid)

    fun codeDoc(db: FirebaseFirestore, code: String): DocumentReference =
        db.collection(COL_CODES).document(code)

    fun tuitionDoc(db: FirebaseFirestore, tuitionId: String): DocumentReference {
        require(tuitionId.isNotBlank()) { "tuitionId must not be blank" }
        return db.collection(COL_TUITIONS).document(tuitionId)
    }

    fun tuitionCollection(db: FirebaseFirestore, tuitionId: String, name: String): CollectionReference =
        tuitionDoc(db, tuitionId).collection(name)

    fun memberDoc(db: FirebaseFirestore, tuitionId: String, uid: String): DocumentReference =
        tuitionCollection(db, tuitionId, SUB_MEMBERS).document(uid)

    fun inviteDoc(db: FirebaseFirestore, tuitionId: String, emailLower: String): DocumentReference =
        tuitionCollection(db, tuitionId, SUB_INVITES).document(emailLower.trim().lowercase())

    fun parentAccessDoc(db: FirebaseFirestore, tuitionId: String, uid: String): DocumentReference =
        tuitionCollection(db, tuitionId, SUB_PARENT_ACCESS).document(uid)

    // Relative path strings (useful for logging, tests, and error handlers)
    fun tuitionPath(tuitionId: String): String = "$COL_TUITIONS/$tuitionId"
    fun subPath(tuitionId: String, subcollection: String): String = "$COL_TUITIONS/$tuitionId/$subcollection"
    fun docPath(tuitionId: String, subcollection: String, docId: String): String =
        "$COL_TUITIONS/$tuitionId/$subcollection/$docId"

    // Rule-aligned payload builders
    fun newTuitionPayload(
        name: String,
        ownerUid: String,
        createdAt: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "name" to name.trim().take(100),
        "ownerUid" to ownerUid,
        "status" to TUITION_STATUS_ACTIVE,
        "studentCount" to 0L,
        "maxStudents" to MAX_STUDENTS_PER_TUITION,
        "staffCount" to 1L,
        "maxStaff" to MAX_STAFF_PER_TUITION,
        "createdAt" to createdAt
    )

    fun newOwnerMemberPayload(
        email: String,
        displayName: String,
        ownerUid: String,
        addedAt: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "role" to "OWNER",
        "email" to email.trim().lowercase().take(254),
        "displayName" to displayName.trim().take(100),
        "addedBy" to ownerUid,
        "addedAt" to addedAt
    )

    fun parentCodePayload(
        tuitionId: String,
        studentId: String,
        createdAt: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "type" to "PARENT",
        "tuitionId" to tuitionId,
        "studentId" to studentId,
        "active" to true,
        "createdAt" to createdAt
    )

    fun studentCreateTuitionUpdate(newCount: Long, studentId: String): Map<String, Any> = mapOf(
        "studentCount" to newCount,
        "lastStudentOp" to STUDENT_OP_CREATE,
        "lastStudentId" to studentId
    )

    fun studentDeleteTuitionUpdate(newCount: Long, studentId: String): Map<String, Any> = mapOf(
        "studentCount" to newCount,
        "lastStudentOp" to STUDENT_OP_DELETE,
        "lastStudentId" to studentId
    )

    fun staffRemoveTuitionUpdate(newCount: Long, memberUid: String): Map<String, Any> = mapOf(
        "staffCount" to newCount,
        "lastStaffOp" to STAFF_OP_REMOVE,
        "lastStaffUid" to memberUid
    )

    fun tuitionDeletingUpdate(): Map<String, Any> = mapOf(
        "status" to TUITION_STATUS_DELETING
    )

    fun tuitionDeletedUpdate(
        ownerUid: String,
        deletedAt: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "status" to TUITION_STATUS_DELETED,
        "staffCount" to 0L,
        "deletedAt" to deletedAt,
        "lastStaffOp" to STAFF_OP_DELETE_TUITION,
        "lastStaffUid" to ownerUid
    )
}

/**
 * Pure deletion-step planner ensuring:
 * 1. Tuition is marked DELETING first (blocks new writes).
 * 2. Non-student subcollections are cleared.
 * 3. Every student's parent code is deleted BEFORE marking the tuition DELETED.
 * 4. Every student is deleted one at a time (each with studentCount - 1 and lastStudentId).
 * 5. Every supporting teacher is removed one at a time (each with staffCount - 1 and lastStaffUid).
 * 6. Only after all students, codes, and supporting teachers are gone is the tuition marked DELETED
 *    (tombstone — never deleted, never reusable).
 */
sealed class TuitionDeletionStep {
    data object MarkDeleting : TuitionDeletionStep()
    data class DeleteSubcollection(val name: String) : TuitionDeletionStep()
    data class DeleteParentCode(val code: String) : TuitionDeletionStep()
    data class DeleteStudent(val studentId: String, val parentCode: String) : TuitionDeletionStep()
    data class RemoveSupportingTeacher(val uid: String) : TuitionDeletionStep()
    data class MarkDeletedTombstone(val ownerUid: String) : TuitionDeletionStep()
}

object TuitionDeletionOrder {
    fun plan(
        ownerUid: String,
        students: List<Pair<String, String>>, // (studentId, parentCode)
        supportingTeacherUids: List<String>,
        extraParentCodes: Set<String> = emptySet()
    ): List<TuitionDeletionStep> = buildList {
        add(TuitionDeletionStep.MarkDeleting)
        TuitionPaths.TUITION_NON_STUDENT_SUBCOLLECTIONS.forEach { name ->
            add(TuitionDeletionStep.DeleteSubcollection(name))
        }
        val deletedCodes = mutableSetOf<String>()
        students.distinctBy { it.first }.forEach { (sid, rawCode) ->
            val code = rawCode.trim()
            if (code.isNotBlank()) deletedCodes += code
            add(TuitionDeletionStep.DeleteStudent(sid, code))
        }
        extraParentCodes.map { it.trim() }
            .filter { it.isNotBlank() && it !in deletedCodes }
            .distinct()
            .forEach { code ->
                add(TuitionDeletionStep.DeleteParentCode(code))
            }
        supportingTeacherUids
            .filter { it.isNotBlank() && it != ownerUid }
            .distinct()
            .forEach { uid ->
                add(TuitionDeletionStep.RemoveSupportingTeacher(uid))
            }
        add(TuitionDeletionStep.MarkDeletedTombstone(ownerUid))
    }
}
