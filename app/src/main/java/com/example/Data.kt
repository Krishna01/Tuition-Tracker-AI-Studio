package com.example

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties

// Plain models stored in Firebase Firestore. Every field has a default so Firestore can build them.

@Keep
@IgnoreExtraProperties
data class User(
    @DocumentId
    val id: String = "",
    val role: String = "",          // "TEACHER" or "PARENT"
    val name: String = "",
    @get:Exclude val studentId: String? = null,  // the child currently selected (parents, local preference)
    val studentIds: List<String> = emptyList(),  // every child linked to this parent account
    val parentCode: String = "",
    val lastCode: String = "",
    @get:Exclude val allKids: Boolean = false,   // parent is viewing all children at once (not stored)
    @get:Exclude val tuitionId: String = "",     // active tuition workspace ID (not stored in users doc)
    @get:Exclude val tuitionRole: String = ""    // "OWNER", "TEACHER", or "PARENT" inside active tuition
)

@Keep
@IgnoreExtraProperties
data class ChildLink(
    val tuitionId: String = "",
    val studentId: String = ""
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId
    val id: String = "",
    val name: String = "",
    val email: String = "",
    val tuitionIds: List<String> = emptyList(),
    val childLinks: List<ChildLink> = emptyList(),
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Tuition(
    @DocumentId
    val id: String = "",
    val name: String = "",
    val ownerUid: String = "",
    val status: String = TUITION_STATUS_ACTIVE, // ACTIVE, DELETING, DELETED
    val studentCount: Long = 0L,
    val maxStudents: Long = MAX_STUDENTS_PER_TUITION,
    val staffCount: Long = 1L,
    val maxStaff: Long = MAX_STAFF_PER_TUITION,
    val lastStudentOp: String = "",
    val lastStudentId: String = "",
    val lastStaffOp: String = "",
    val lastStaffUid: String = "",
    val createdAt: Timestamp? = null,
    val deletedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TuitionMember(
    @DocumentId
    val id: String = "",
    val role: String = "", // "OWNER" or "TEACHER"
    val email: String = "",
    val displayName: String = "",
    val addedBy: String = "",
    val addedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TuitionInvite(
    @DocumentId
    val id: String = "",
    val email: String = "",
    val role: String = "TEACHER",
    val status: String = "PENDING", // PENDING, ACCEPTED, REVOKED
    val invitedBy: String = "",
    val acceptedBy: String = "",
    val createdAt: Timestamp? = null,
    val acceptedAt: Timestamp? = null,
    val revokedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ParentAccess(
    @DocumentId
    val id: String = "",
    val studentIds: List<String> = emptyList(),
    val lastCode: String = "",
    val adultConfirmed: Boolean = false,
    val consentAccepted: Boolean = false,
    val consentAt: Timestamp? = null,
    val consentVersion: String = ""
)

data class TuitionMembership(
    val tuitionId: String,
    val name: String,
    val role: String, // "OWNER", "TEACHER", or "PARENT"
    val status: String,
    val studentIds: List<String> = emptyList(),
    val consentAt: Timestamp? = null
)

/** All children of a parent account. */
fun User.children(): List<String> = studentIds.ifEmpty { listOfNotNull(studentId) }

/** The children whose data is currently shown (one child, or all of them). */
fun User.kidIds(): List<String> = if (allKids) children() else listOfNotNull(studentId)

/** True when the user is the OWNER of the active tuition. */
fun User.isOwner(): Boolean = role == "TEACHER" && tuitionRole == "OWNER"

/** True when the user is a supporting TEACHER (not owner) in the active tuition. */
fun User.isSupportingTeacher(): Boolean = role == "TEACHER" && tuitionRole == "TEACHER"

/** True when the user is either OWNER or supporting TEACHER in the active tuition. */
fun User.isStaff(): Boolean = role == "TEACHER" && tuitionRole in listOf("OWNER", "TEACHER")

@Keep
@IgnoreExtraProperties
data class FeeChange(
    val from: String = "",         // "yyyy-MM"
    val fee: Double = 0.0
)

@Keep
@IgnoreExtraProperties
data class Student(
    @DocumentId
    val id: String = "",
    val name: String = "",
    val dob: String = "",
    val joinDate: String = "",
    val endDate: String? = null,
    val monthlyFee: Double = 0.0,
    val feeHistory: List<FeeChange> = emptyList(), // optional [{from: "yyyy-MM", fee}]
    val guardianName: String = "",
    val phone: String = "",
    val grade: String = "",
    val subjects: String = "",
    val notes: String = "",
    val parentCode: String = "",   // code the teacher gives to the parent
    val batchTime: String = ""     // batch start time "HH:mm" (optional)
)

@Keep
@IgnoreExtraProperties
data class Attendance(
    @DocumentId
    val id: String = "",
    val studentId: String = "",
    val date: String = "",
    val present: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class Payment(
    @DocumentId
    val id: String = "",
    val studentId: String = "",
    val date: String = "",
    val amount: Double = 0.0,
    val mode: String = "",
    val note: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Homework(
    @DocumentId
    val id: String = "",
    val studentId: String = "",
    val title: String = "",
    val fileName: String = "",
    val mime: String = "",
    val sizeKb: Long = 0,
    val uploadedBy: String = "",   // "Teacher" or "Parent"
    val date: String = "",
    val dueDate: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Announcement(
    @DocumentId
    val id: String = "",
    val title: String = "",
    val body: String = "",
    val date: String = "",
    val audience: String = "ALL",  // ALL, class:8 or batch:16:00
    val validUntil: String = "",   // optional last day to show it (yyyy-MM-dd)
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UpiSettings(
    val upiId: String = "",
    val payeeName: String = "",
    val centreName: String = ""
)

@Keep
@IgnoreExtraProperties
data class PaymentClaim(
    @DocumentId
    val id: String = "",
    val studentId: String = "",
    val amount: Double = 0.0,
    val date: String = "",
    val note: String = "",
    val status: String = "PENDING",   // PENDING, CONFIRMED, REJECTED
    val proofName: String = "",
    val proofMime: String = "",
    val createdAt: Timestamp? = null,
    val decidedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId
    val id: String = "",
    val studentId: String = "",
    val text: String = "",
    val senderRole: String = "",   // TEACHER or PARENT
    val senderName: String = "",
    val createdAt: Timestamp? = null
)

/** One chat per child: teacher on one side, the child's parent/student account on the other. */
@Keep
@IgnoreExtraProperties
data class Chat(
    @DocumentId
    val id: String = "",           // = student id
    val lastText: String = "",
    val lastAt: Timestamp? = null,
    val lastSenderRole: String = "",
    val lastSenderName: String = "",
    val teacherReadAt: Timestamp? = null,
    val parentReadAt: Timestamp? = null
)

/** Today's entry / exit of one student. One document per student; overwritten each day (no history). */
@Keep
@IgnoreExtraProperties
data class Presence(
    @DocumentId
    val id: String = "",              // = student id
    val date: String = "",            // yyyy-MM-dd, only today's counts
    val entryAt: Timestamp? = null,
    val exitAt: Timestamp? = null
)

/** Shared tuition holiday keyed by date ("yyyy-MM-dd"). */
@Keep
@IgnoreExtraProperties
data class Holiday(
    @DocumentId
    val id: String = "",              // = date ("yyyy-MM-dd")
    val date: String = "",            // yyyy-MM-dd
    val title: String = "",
    val createdAt: Timestamp? = null
)

/** Test score or progress note recorded by the teacher for a single student. */
@Keep
@IgnoreExtraProperties
data class ProgressRecord(
    @DocumentId
    val id: String = "",
    val studentId: String = "",
    val title: String = "",
    val date: String = "",            // yyyy-MM-dd
    val marks: Double = 0.0,          // 0 when maxMarks == 0 (note-only)
    val maxMarks: Double = 0.0,       // 0 means note-only
    val note: String = "",
    val createdAt: Timestamp? = null
)
