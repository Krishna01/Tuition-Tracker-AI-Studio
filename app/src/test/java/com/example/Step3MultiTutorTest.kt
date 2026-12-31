package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.firestore.IgnoreExtraProperties
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step3MultiTutorTest {

    private lateinit var ctx: Context

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        AttachmentCache.clear(ctx)
        Export.clearSharedFiles(ctx)
        NotificationStore.clearAllForAccount(ctx, "u1")
        NotificationStore.clearAllForAccount(ctx, "u2")
    }

    @After
    fun tearDown() {
        AttachmentCache.clear(ctx)
        Export.clearSharedFiles(ctx)
        NotificationStore.clearAllForAccount(ctx, "u1")
        NotificationStore.clearAllForAccount(ctx, "u2")
    }

    // ---------- TuitionPaths scoping & rule-aligned payloads ----------

    @Test
    fun tuitionPaths_isolateSubcollectionsAndRejectBlankTuitionId() {
        assertEquals("tuitions/tA", TuitionPaths.tuitionPath("tA"))
        assertEquals("tuitions/tA/students", TuitionPaths.subPath("tA", TuitionPaths.SUB_STUDENTS))
        assertEquals("tuitions/tB/students", TuitionPaths.subPath("tB", TuitionPaths.SUB_STUDENTS))
        assertNotEquals(
            TuitionPaths.docPath("tA", TuitionPaths.SUB_PAYMENTS, "p1"),
            TuitionPaths.docPath("tB", TuitionPaths.SUB_PAYMENTS, "p1")
        )
        assertFalse(TuitionPaths.TUITION_NON_STUDENT_SUBCOLLECTIONS.contains(TuitionPaths.SUB_STUDENTS))
        assertFalse(TuitionPaths.TUITION_NON_STUDENT_SUBCOLLECTIONS.contains(TuitionPaths.SUB_MEMBERS))
    }

    @Test
    fun tuitionPaths_payloadBuildersMatchFirestoreRulesContract() {
        val tuition = TuitionPaths.newTuitionPayload(name = "  Bright Minds  ", ownerUid = "owner1", createdAt = 123L)
        assertEquals(
            setOf("name", "ownerUid", "status", "studentCount", "maxStudents", "staffCount", "maxStaff", "createdAt"),
            tuition.keys
        )
        assertEquals("Bright Minds", tuition["name"])
        assertEquals("owner1", tuition["ownerUid"])
        assertEquals(TUITION_STATUS_ACTIVE, tuition["status"])
        assertEquals(0L, tuition["studentCount"])
        assertEquals(MAX_STUDENTS_PER_TUITION, tuition["maxStudents"])
        assertEquals(1L, tuition["staffCount"])
        assertEquals(MAX_STAFF_PER_TUITION, tuition["maxStaff"])

        val owner = TuitionPaths.newOwnerMemberPayload(
            email = "  Owner@Example.COM ",
            displayName = " Teacher A ",
            ownerUid = "owner1",
            addedAt = 123L
        )
        assertEquals(setOf("role", "email", "displayName", "addedBy", "addedAt"), owner.keys)
        assertEquals("OWNER", owner["role"])
        assertEquals("owner@example.com", owner["email"])
        assertEquals("Teacher A", owner["displayName"])
        assertEquals("owner1", owner["addedBy"])

        val code = TuitionPaths.parentCodePayload(tuitionId = "tA", studentId = "s1", createdAt = 123L)
        assertEquals(setOf("type", "tuitionId", "studentId", "active", "createdAt"), code.keys)
        assertEquals("PARENT", code["type"])
        assertEquals(true, code["active"])

        assertEquals(
            mapOf("studentCount" to 1L, "lastStudentOp" to STUDENT_OP_CREATE, "lastStudentId" to "s1"),
            TuitionPaths.studentCreateTuitionUpdate(1L, "s1")
        )
        assertEquals(
            mapOf("studentCount" to 0L, "lastStudentOp" to STUDENT_OP_DELETE, "lastStudentId" to "s1"),
            TuitionPaths.studentDeleteTuitionUpdate(0L, "s1")
        )
        assertEquals(
            mapOf("staffCount" to 1L, "lastStaffOp" to STAFF_OP_REMOVE, "lastStaffUid" to "staff1"),
            TuitionPaths.staffRemoveTuitionUpdate(1L, "staff1")
        )
        assertEquals(mapOf("status" to TUITION_STATUS_DELETING), TuitionPaths.tuitionDeletingUpdate())
        val tombstone = TuitionPaths.tuitionDeletedUpdate(ownerUid = "owner1", deletedAt = 999L)
        assertEquals(
            setOf("status", "staffCount", "deletedAt", "lastStaffOp", "lastStaffUid"),
            tombstone.keys
        )
        assertEquals(TUITION_STATUS_DELETED, tombstone["status"])
        assertEquals(0L, tombstone["staffCount"])
        assertEquals(STAFF_OP_DELETE_TUITION, tombstone["lastStaffOp"])
        assertEquals("owner1", tombstone["lastStaffUid"])
    }

    // ---------- TuitionDeletionOrder ----------

    @Test
    fun deletionOrder_marksDeletingFirstDeletesCodesAndSingleDocsBeforeDeletedTombstone() {
        val steps = TuitionDeletionOrder.plan(
            ownerUid = "owner1",
            students = listOf("s1" to "CODE1111", "s2" to "CODE2222", "s1" to "DUP_IGNORED"),
            supportingTeacherUids = listOf("t1", "owner1", "t2", "t1", ""),
            extraParentCodes = setOf("CODE1111", "OLDROT01", " ")
        )

        assertEquals(TuitionDeletionStep.MarkDeleting, steps.first())
        assertEquals(TuitionDeletionStep.MarkDeletedTombstone("owner1"), steps.last())

        val tombstoneIdx = steps.indexOfLast { it is TuitionDeletionStep.MarkDeletedTombstone }
        val studentSteps = steps.filterIsInstance<TuitionDeletionStep.DeleteStudent>()
        assertEquals(listOf("s1", "s2"), studentSteps.map { it.studentId })
        studentSteps.forEach { step ->
            assertTrue(steps.indexOf(step) < tombstoneIdx)
        }

        val extraCodeSteps = steps.filterIsInstance<TuitionDeletionStep.DeleteParentCode>()
        assertEquals(listOf("OLDROT01"), extraCodeSteps.map { it.code })
        extraCodeSteps.forEach { step ->
            assertTrue(steps.indexOf(step) < tombstoneIdx)
        }

        val staffSteps = steps.filterIsInstance<TuitionDeletionStep.RemoveSupportingTeacher>()
        assertEquals(listOf("t1", "t2"), staffSteps.map { it.uid })
        staffSteps.forEach { step ->
            assertTrue(steps.indexOf(step) < tombstoneIdx)
        }

        // All non-student subcollections are cleared before students are deleted.
        val firstStudentIdx = steps.indexOfFirst { it is TuitionDeletionStep.DeleteStudent }
        steps.filterIsInstance<TuitionDeletionStep.DeleteSubcollection>().forEach { sub ->
            assertTrue(steps.indexOf(sub) < firstStudentIdx)
        }
    }

    // ---------- AttachmentCache.ensureScope ----------

    @Test
    fun attachmentCache_ensureScopeClearsOnTuitionOrAccountSwitchAndBlankScope() {
        AttachmentCache.ensureScope(ctx, "u1", "t1")
        AttachmentCache.put(ctx, AttachmentCache.KIND_HOMEWORK, "hw1", "sheet.pdf", byteArrayOf(1, 2, 3))
        assertNotNull(AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "hw1", "sheet.pdf"))

        // Same user + same tuition keeps file intact.
        AttachmentCache.ensureScope(ctx, "u1", "t1")
        assertNotNull(AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "hw1", "sheet.pdf"))

        // Switching tuition clears cached files.
        AttachmentCache.ensureScope(ctx, "u1", "t2")
        assertNull(AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "hw1", "sheet.pdf"))

        // Switching account clears cached files.
        AttachmentCache.put(ctx, AttachmentCache.KIND_PROOF, "cl1", "proof.png", byteArrayOf(4, 5))
        AttachmentCache.ensureScope(ctx, "u2", "t2")
        assertNull(AttachmentCache.get(ctx, AttachmentCache.KIND_PROOF, "cl1", "proof.png"))

        // Blank tuitionId clears cached files.
        AttachmentCache.put(ctx, AttachmentCache.KIND_HOMEWORK, "hw2", "notes.txt", byteArrayOf(9))
        AttachmentCache.ensureScope(ctx, "u2", "")
        assertNull(AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "hw2", "notes.txt"))
    }

    // ---------- Export.clearSharedFiles ----------

    @Test
    fun export_clearSharedFilesRemovesExportsAndDownloadedAttachments() {
        val sharedDir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        val csv = File(sharedDir, "students.csv").apply { writeText("a,b\n1,2") }
        val zip = File(sharedDir, "export.zip").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val att = AttachmentCache.put(ctx, AttachmentCache.KIND_HOMEWORK, "hw9", "a.pdf", byteArrayOf(7))
        assertTrue(csv.exists())
        assertTrue(zip.exists())
        assertTrue(att.exists())

        Export.clearSharedFiles(ctx)

        assertFalse(csv.exists())
        assertFalse(zip.exists())
        assertFalse(att.exists())

        // Calling again when empty/missing is safe.
        Export.clearSharedFiles(ctx)
    }

    // ---------- NotificationStore tuition isolation ----------

    @Test
    fun notificationStore_scopesAndClearsByTuitionAndAccount() {
        val u1t1 = NotificationStore.scopeKey("u1", "t1")
        val u1t2 = NotificationStore.scopeKey("u1", "t2")
        val u2t1 = NotificationStore.scopeKey("u2", "t1")
        assertNotEquals(u1t1, u1t2)
        assertNotEquals(u1t1, u2t1)

        NotificationStore.ensureInitialized(ctx, u1t1, nowMs = 1_000L)
        NotificationStore.ensureInitialized(ctx, u1t2, nowMs = 2_000L)
        NotificationStore.ensureInitialized(ctx, u2t1, nowMs = 3_000L)
        NotificationStore.recordSeen(ctx, u1t1, listOf("alert_a"))
        NotificationStore.recordSeen(ctx, u1t2, listOf("alert_b"))
        NotificationStore.recordSeen(ctx, u2t1, listOf("alert_c"))

        NotificationStore.clearTuition(ctx, "u1", "t1")
        assertFalse(NotificationStore.isInitialized(ctx, u1t1))
        assertTrue(NotificationStore.isInitialized(ctx, u1t2))
        assertTrue(NotificationStore.isInitialized(ctx, u2t1))

        NotificationStore.clearAllForAccount(ctx, "u1")
        assertFalse(NotificationStore.isInitialized(ctx, u1t2))
        assertTrue(NotificationStore.isInitialized(ctx, u2t1))
    }

    // ---------- Multi-tutor data models ----------

    @Test
    fun multiTutorModels_haveKeepAndIgnoreExtraPropertiesWithSafeDefaults() {
        listOf(
            UserProfile::class.java,
            Tuition::class.java,
            TuitionMember::class.java,
            TuitionInvite::class.java,
            ParentAccess::class.java,
            ChildLink::class.java
        ).forEach { cls ->
            assertNotNull(
                "${cls.simpleName} must have @IgnoreExtraProperties",
                cls.getAnnotation(IgnoreExtraProperties::class.java)
            )
            assertNotNull(
                "${cls.simpleName} must have a no-arg constructor for Firestore",
                cls.getDeclaredConstructor()
            )
        }

        val t = Tuition()
        assertEquals(TUITION_STATUS_ACTIVE, t.status)
        assertEquals(0L, t.studentCount)
        assertEquals(MAX_STUDENTS_PER_TUITION, t.maxStudents)
        assertEquals(1L, t.staffCount)
        assertEquals(MAX_STAFF_PER_TUITION, t.maxStaff)

        val pa = ParentAccess()
        assertFalse(pa.adultConfirmed)
        assertFalse(pa.consentAccepted)
        assertTrue(pa.studentIds.isEmpty())

        assertEquals(15L, NotificationScheduler.INTERVAL_MINUTES)
    }
}
