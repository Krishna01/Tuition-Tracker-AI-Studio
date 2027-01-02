package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step6DeletionTest {

    private lateinit var ctx: Application

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        AttachmentCache.clear(ctx)
        Export.clearSharedFiles(ctx)
        NotificationStore.clearAllForAccount(ctx, "u1")
        NotificationStore.clearAllForAccount(ctx, "u2")
    }

    @Test
    fun matchesTuitionNameConfirmation_requiresExactTrimmedNonEmptyMatch() {
        assertTrue(matchesTuitionNameConfirmation("Alpha Tuition", "Alpha Tuition"))
        assertTrue(matchesTuitionNameConfirmation("  Alpha Tuition  ", "Alpha Tuition"))
        assertFalse(matchesTuitionNameConfirmation("alpha tuition", "Alpha Tuition"))
        assertFalse(matchesTuitionNameConfirmation("Alpha", "Alpha Tuition"))
        assertFalse(matchesTuitionNameConfirmation("", "Alpha Tuition"))
        assertFalse(matchesTuitionNameConfirmation("   ", "   "))
    }

    @Test
    fun ownedNonDeletedTuitions_blocksOnlyActiveAndDeletingOwnedTuitions() {
        val memberships = listOf(
            TuitionMembership("tActive", "Alpha", "OWNER", TUITION_STATUS_ACTIVE),
            TuitionMembership("tDeleting", "Beta", "OWNER", TUITION_STATUS_DELETING),
            TuitionMembership("tDeleted", "Gamma", "OWNER", TUITION_STATUS_DELETED),
            TuitionMembership("tSupport", "Delta", "TEACHER", TUITION_STATUS_ACTIVE),
            TuitionMembership("tParent", "Epsilon", "PARENT", TUITION_STATUS_ACTIVE, listOf("s1"))
        )
        val blocking = ownedNonDeletedTuitions(memberships)
        assertEquals(listOf("tActive", "tDeleting"), blocking.map { it.tuitionId })

        val nonOwnerOnly = memberships.filter { it.role != "OWNER" || it.status == TUITION_STATUS_DELETED }
        assertTrue(ownedNonDeletedTuitions(nonOwnerOnly).isEmpty())
    }

    @Test
    fun extractParentCodesForDeletion_mergesStudentParentAccessAndPersistedCodes() {
        val codes = extractParentCodesForDeletion(
            studentCodes = listOf(" CODEA111 ", "", "   "),
            parentAccessLastCodes = listOf("CODEA111", "CODEA222"),
            persistedCodes = setOf("CODEA333", "CODEA222", " ")
        )
        assertEquals(setOf("CODEA111", "CODEA222", "CODEA333"), codes)
    }

    @Test
    fun tuitionDeletionOrder_resumeWithOnlyOrphanCodeAndSupportingTeacherStillFinalizesCorrectly() {
        val steps = TuitionDeletionOrder.plan(
            ownerUid = "ownerA",
            students = emptyList(),
            supportingTeacherUids = listOf("teacherA", "ownerA", " "),
            extraParentCodes = setOf("ORPHAN01", "ORPHAN01", " ")
        )
        val orphanSteps = steps.filterIsInstance<TuitionDeletionStep.DeleteParentCode>()
        assertEquals(listOf("ORPHAN01"), orphanSteps.map { it.code })

        val staffSteps = steps.filterIsInstance<TuitionDeletionStep.RemoveSupportingTeacher>()
        assertEquals(listOf("teacherA"), staffSteps.map { it.uid })

        val tombstoneIdx = steps.indexOfLast { it is TuitionDeletionStep.MarkDeletedTombstone }
        assertEquals(steps.lastIndex, tombstoneIdx)
        assertTrue(steps.indexOf(orphanSteps.first()) < tombstoneIdx)
        assertTrue(steps.indexOf(staffSteps.first()) < tombstoneIdx)
    }

    @Test
    fun deletingCodesPrefKey_isScopedByAccountAndTuition() {
        val k1 = deletingCodesPrefKey("u1", "tA")
        val k2 = deletingCodesPrefKey("u1", "tB")
        val k3 = deletingCodesPrefKey("u2", "tA")
        assertTrue(k1 != k2 && k1 != k3 && k2 != k3)
    }

    @Test
    fun deviceCleanup_deletingOneTuitionClearsFilesAndOnlyThatTuitionsNotifState() {
        val shared = File(ctx.cacheDir, "shared").apply { mkdirs() }
        val exportFile = File(shared, "export.zip").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val attFile = AttachmentCache.put(ctx, AttachmentCache.KIND_HOMEWORK, "hw1", "a.pdf", byteArrayOf(4, 5))

        val u1tA = NotificationStore.scopeKey("u1", "tA")
        val u1tB = NotificationStore.scopeKey("u1", "tB")
        val u2tB = NotificationStore.scopeKey("u2", "tB")
        NotificationStore.ensureInitialized(ctx, u1tA, 100L)
        NotificationStore.ensureInitialized(ctx, u1tB, 200L)
        NotificationStore.ensureInitialized(ctx, u2tB, 300L)

        AttachmentCache.clear(ctx)
        Export.clearSharedFiles(ctx)
        NotificationStore.clearTuition(ctx, "u1", "tA")

        assertFalse(exportFile.exists())
        assertFalse(attFile.exists())
        assertFalse(NotificationStore.isInitialized(ctx, u1tA))
        assertTrue(NotificationStore.isInitialized(ctx, u1tB))
        assertTrue(NotificationStore.isInitialized(ctx, u2tB))
    }

    @Test
    fun localizedStep6Strings_resolveInEnglishHindiAndTelugu() {
        val keys = listOf(
            R.string.tuition_delete_title,
            R.string.tuition_resume_delete_title,
            R.string.tuition_resume_delete_button,
            R.string.tuition_status_deleting_badge,
            R.string.account_delete_owner_must_delete_first,
            R.string.account_delete_supporting_body
        )
        for (tag in listOf("en", "hi", "te")) {
            LocaleHelper.applyLanguage(ctx, tag)
            val wrapped = LocaleHelper.wrapContext(ctx)
            for (res in keys) {
                assertTrue("Missing $res for $tag", wrapped.getString(res).isNotBlank())
            }
            assertTrue(wrapped.getString(R.string.tuition_delete_body, "Alpha").contains("Alpha"))
            assertTrue(wrapped.getString(R.string.account_delete_owner_blocked_err, "Alpha").contains("Alpha"))
        }
    }
}
