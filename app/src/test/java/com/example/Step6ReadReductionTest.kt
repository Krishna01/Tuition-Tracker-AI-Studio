package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.Timestamp
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step6ReadReductionTest {

    private lateinit var ctx: Context

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        AttachmentCache.clear(ctx)
    }

    @After
    fun tearDown() {
        AttachmentCache.clear(ctx)
    }

    // ---------- Suggestion 3: progress createdAt filtering ----------

    @Test
    fun progressAlerts_notifyBackdatedScoreWithNewCreatedAtAndIgnoreMissingOrOldCreatedAt() {
        val sinceMs = 1_700_000_000_000L
        val records = listOf(
            ProgressRecord(
                id = "backdated_new",
                studentId = "s1",
                title = "Old Unit Test",
                date = "2020-01-15",
                marks = 42.0,
                maxMarks = 50.0,
                createdAt = Timestamp(Date(sinceMs + 10_000L))
            ),
            ProgressRecord(
                id = "recent_date_old_ts",
                studentId = "s1",
                title = "Old Entry",
                date = "2026-12-27",
                marks = 45.0,
                maxMarks = 50.0,
                createdAt = Timestamp(Date(sinceMs - 10_000L))
            ),
            ProgressRecord(
                id = "missing_ts",
                studentId = "s1",
                title = "No Timestamp",
                date = "2026-12-27",
                marks = 48.0,
                maxMarks = 50.0,
                createdAt = null
            )
        )

        val alerts = NotificationLogic.evaluateParentProgressAlerts(
            records = records,
            linkedIds = setOf("s1"),
            studentNames = mapOf("s1" to "Aarav"),
            text = AndroidAlertText(LocaleHelper.wrapContext(ctx)),
            sinceMs = sinceMs
        )

        assertEquals(listOf("prog:backdated_new"), alerts.map { it.key })
    }

    // ---------- Suggestion 7: AttachmentCache ----------

    @Test
    fun attachmentCache_storesRetrievesIsolatesByKindAndDocIdAndPreventsTraversal() {
        val hwBytes = "homework-content".toByteArray()
        val proofBytes = "proof-content".toByteArray()
        val hw2Bytes = "homework-2".toByteArray()

        AttachmentCache.put(ctx, AttachmentCache.KIND_HOMEWORK, "doc1", "file.pdf", hwBytes)
        AttachmentCache.put(ctx, AttachmentCache.KIND_PROOF, "doc1", "file.pdf", proofBytes)
        AttachmentCache.put(ctx, AttachmentCache.KIND_HOMEWORK, "doc2", "file.pdf", hw2Bytes)

        val hwFile = AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "doc1", "file.pdf")
        val proofFile = AttachmentCache.get(ctx, AttachmentCache.KIND_PROOF, "doc1", "file.pdf")
        val hw2File = AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "doc2", "file.pdf")
        assertNotNull(hwFile)
        assertNotNull(proofFile)
        assertNotNull(hw2File)
        assertArrayEquals(hwBytes, hwFile!!.readBytes())
        assertArrayEquals(proofBytes, proofFile!!.readBytes())
        assertArrayEquals(hw2Bytes, hw2File!!.readBytes())

        // Traversal characters must remain contained inside cacheDir/shared/attachments
        val baseDir = File(ctx.cacheDir, "shared/attachments").canonicalPath + File.separator
        val traversal = AttachmentCache.put(ctx, "hw", "../evil", "../../secret.pdf", byteArrayOf(1, 2, 3))
        assertTrue(traversal.canonicalPath.startsWith(baseDir))

        // Removing one entry leaves others intact
        AttachmentCache.remove(ctx, AttachmentCache.KIND_HOMEWORK, "doc1", "file.pdf")
        assertNull(AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "doc1", "file.pdf"))
        assertNotNull(AttachmentCache.get(ctx, AttachmentCache.KIND_PROOF, "doc1", "file.pdf"))
    }

    @Test
    fun attachmentCache_clearsOnAccountSwitchNullOwnerAndExplicitClear() {
        AttachmentCache.ensureOwner(ctx, "user_a")
        AttachmentCache.put(ctx, AttachmentCache.KIND_HOMEWORK, "h1", "sheet.pdf", byteArrayOf(1, 2, 3))
        AttachmentCache.put(ctx, AttachmentCache.KIND_PROOF, "c1", "upi.jpg", byteArrayOf(4, 5, 6))

        // Same owner preserves cached files
        AttachmentCache.ensureOwner(ctx, "user_a")
        assertNotNull(AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "h1", "sheet.pdf"))
        assertNotNull(AttachmentCache.get(ctx, AttachmentCache.KIND_PROOF, "c1", "upi.jpg"))

        // Switching account clears everything
        AttachmentCache.ensureOwner(ctx, "user_b")
        assertNull(AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "h1", "sheet.pdf"))
        assertNull(AttachmentCache.get(ctx, AttachmentCache.KIND_PROOF, "c1", "upi.jpg"))

        // Null/blank owner (e.g. unverified session) clears everything
        AttachmentCache.put(ctx, AttachmentCache.KIND_HOMEWORK, "h2", "note.pdf", byteArrayOf(7, 8, 9))
        AttachmentCache.ensureOwner(ctx, null)
        assertNull(AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, "h2", "note.pdf"))

        // Explicit clear (sign-out / account deletion) removes all files
        AttachmentCache.ensureOwner(ctx, "user_c")
        AttachmentCache.put(ctx, AttachmentCache.KIND_PROOF, "c2", "p.jpg", byteArrayOf(9, 9))
        AttachmentCache.clear(ctx)
        assertNull(AttachmentCache.get(ctx, AttachmentCache.KIND_PROOF, "c2", "p.jpg"))
        val dir = File(ctx.cacheDir, "shared/attachments")
        assertFalse(dir.exists())
    }

    // ---------- Suggestion 8: attendance overlap clamping & export merge ----------

    @Test
    fun dayBeforeIso_handlesYearBoundaryAndLeapYear() {
        assertEquals("2025-12-31", dayBeforeIso("2026-01-01"))
        assertEquals("2024-02-29", dayBeforeIso("2024-03-01"))
        assertEquals("2026-02-28", dayBeforeIso("2026-03-01"))
        assertNull(dayBeforeIso("invalid"))
    }

    @Test
    fun attendanceHistoryQueryEnd_clampsStraddlingMonthAndSkipsLiveWindow() {
        // Fully inside recent window -> null (0 extra reads)
        assertNull(attendanceHistoryQueryEnd("2026-12-01", "2026-12-31", "2026-11-01"))
        // Cutoff equals month start -> fully covered by live window
        assertNull(attendanceHistoryQueryEnd("2026-11-01", "2026-11-30", "2026-11-01"))
        // Fully before cutoff -> full month end
        assertEquals("2026-09-30", attendanceHistoryQueryEnd("2026-09-01", "2026-09-30", "2026-10-28"))
        // Straddling month -> clamped to day before cutoff
        assertEquals("2026-10-27", attendanceHistoryQueryEnd("2026-10-01", "2026-10-31", "2026-10-28"))
        // Cutoff on the 2nd -> only fetch the 1st
        assertEquals("2026-10-01", attendanceHistoryQueryEnd("2026-10-01", "2026-10-31", "2026-10-02"))
    }

    @Test
    fun mergeAttendanceRecords_prefersRecentOnDuplicateIdAndGuardsReuse() {
        val older = listOf(
            Attendance(id = "s1_2026-08-01", studentId = "s1", date = "2026-08-01", present = true),
            Attendance(id = "s1_2026-10-28", studentId = "s1", date = "2026-10-28", present = false)
        )
        val recent = listOf(
            Attendance(id = "s1_2026-10-28", studentId = "s1", date = "2026-10-28", present = true),
            Attendance(id = "s1_2026-11-05", studentId = "s1", date = "2026-11-05", present = true)
        )

        val merged = mergeAttendanceRecords(recent, older)
        assertEquals(3, merged.size)
        val boundary = merged.first { it.id == "s1_2026-10-28" }
        assertTrue(boundary.present)

        assertTrue(shouldReuseRecentForExport(recentLoaded = true, hasRecentSnapshot = true))
        assertFalse(shouldReuseRecentForExport(recentLoaded = false, hasRecentSnapshot = true))
        assertFalse(shouldReuseRecentForExport(recentLoaded = true, hasRecentSnapshot = false))
    }

    // ---------- Suggestion 11: targeted retrySync planner ----------

    @Test
    fun planRetrySections_targetsOnlyFailedSectionsOrThread() {
        val sectionOnly = planRetrySections(setOf("payments", "attendance"), hasThreadError = false)
        assertFalse(sectionOnly.fullAttach)
        assertEquals(setOf("payments", "attendance"), sectionOnly.sections)
        assertFalse(sectionOnly.retryThread)

        val sectionAndThread = planRetrySections(setOf("homework"), hasThreadError = true)
        assertFalse(sectionAndThread.fullAttach)
        assertEquals(setOf("homework"), sectionAndThread.sections)
        assertTrue(sectionAndThread.retryThread)

        val threadOnly = planRetrySections(emptySet(), hasThreadError = true)
        assertFalse(threadOnly.fullAttach)
        assertTrue(threadOnly.sections.isEmpty())
        assertTrue(threadOnly.retryThread)

        val noneFailed = planRetrySections(emptySet(), hasThreadError = false)
        assertTrue(noneFailed.fullAttach)
        assertTrue(noneFailed.retryThread)
    }
}
