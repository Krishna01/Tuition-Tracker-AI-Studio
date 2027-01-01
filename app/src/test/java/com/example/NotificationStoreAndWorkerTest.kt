package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkerParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotificationStoreAndWorkerTest {

    private lateinit var ctx: Context

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        NotificationStore.clear(ctx, "u1")
        NotificationStore.clear(ctx, "u2")
    }

    @Test
    fun `store initializes watermark once and subtracts clock skew buffer for queries`() {
        assertFalse(NotificationStore.isInitialized(ctx, "u1"))
        val t0 = 1_700_000_000_000L
        NotificationStore.ensureInitialized(ctx, "u1", t0)
        assertTrue(NotificationStore.isInitialized(ctx, "u1"))
        assertEquals(t0, NotificationStore.lastCheckMs(ctx, "u1"))
        assertEquals(t0 - NotificationLogic.CLOCK_SKEW_BUFFER_MS, NotificationStore.querySinceMs(ctx, "u1"))

        // Calling ensureInitialized again must not overwrite existing watermark
        NotificationStore.ensureInitialized(ctx, "u1", t0 + 999_999L)
        assertEquals(t0, NotificationStore.lastCheckMs(ctx, "u1"))
    }

    @Test
    fun `store deduplicates alerts across live and background runs and isolates accounts`() {
        val a1 = AlertItem("hw:h1", "New homework", "Algebra", 1_000L)
        val a2 = AlertItem("pay:p1", "Payment", "₹1,500", 2_000L)

        // Simulate live listener recording hw:h1 silently on baseline
        NotificationStore.recordSeen(ctx, "u1", listOf(a1.key))

        // Background worker sees both a1 and a2 -> only a2 is returned
        val fresh1 = NotificationStore.filterNewAndMarkSeen(ctx, "u1", listOf(a1, a2), advanceToMs = 3_000L)
        assertEquals(listOf("pay:p1"), fresh1.map { it.key })
        assertEquals(3_000L, NotificationStore.lastCheckMs(ctx, "u1"))

        // Subsequent background or live run returns empty
        val fresh2 = NotificationStore.filterNewAndMarkSeen(ctx, "u1", listOf(a1, a2), advanceToMs = 4_000L)
        assertTrue(fresh2.isEmpty())

        // Different account is completely isolated
        val otherFresh = NotificationStore.filterNewAndMarkSeen(ctx, "u2", listOf(a1, a2), advanceToMs = 4_000L)
        assertEquals(listOf("hw:h1", "pay:p1"), otherFresh.map { it.key })
    }

    @Test
    fun `store clear resets initialized flag, watermark, and seen keys`() {
        NotificationStore.ensureInitialized(ctx, "u1", 5_000L)
        NotificationStore.recordSeen(ctx, "u1", listOf("ann:a1"))

        NotificationStore.clear(ctx, "u1")

        assertFalse(NotificationStore.isInitialized(ctx, "u1"))
        assertEquals(0L, NotificationStore.lastCheckMs(ctx, "u1"))
        val fresh = NotificationStore.filterNewAndMarkSeen(
            ctx,
            "u1",
            listOf(AlertItem("ann:a1", "Ann", "Body", 6_000L))
        )
        assertEquals(1, fresh.size)
    }

    @Test
    fun `store bounds seen keys to most recent 500 entries`() {
        val keys = (1..520).map { "k:$it" }
        NotificationStore.recordSeen(ctx, "u1", keys)

        // Oldest keys (k:1..k:20) should be evicted; newest (k:520) should remain seen.
        val res = NotificationStore.filterNewAndMarkSeen(
            ctx,
            "u1",
            listOf(
                AlertItem("k:1", "t", "b", 10L),
                AlertItem("k:520", "t", "b", 20L)
            )
        )
        assertEquals(listOf("k:1"), res.map { it.key })
    }

    @Test
    fun `notification worker keeps public reflective constructor and 60 min interval`() {
        val ctor = NotificationWorker::class.java.getConstructor(
            Context::class.java,
            WorkerParameters::class.java
        )
        assertNotNull(ctor)
        assertEquals(60L, NotificationScheduler.INTERVAL_MINUTES)
        assertEquals("tuition_bg_notifications", NotificationScheduler.WORK_NAME)
    }

    @Test
    fun `localized notification strings resolve in English, Hindi, and Telugu`() {
        for (tag in listOf("en", "hi", "te")) {
            LocaleHelper.applyLanguage(ctx, tag)
            val wrapped = LocaleHelper.wrapContext(ctx)
            val text = AndroidAlertText(wrapped)
            assertTrue(text.claimNewTitle().isNotBlank())
            assertTrue(text.claimNewBody("Aarav", "₹1,500").contains("Aarav"))
            assertTrue(text.hwParentTitle().isNotBlank())
            assertTrue(text.hwParentBody("Aarav", "Math").contains("Math"))
            assertTrue(text.msgParentTitle("Aarav").contains("Aarav"))
            assertTrue(text.annTitle("Holiday").contains("Holiday"))
            assertTrue(text.hwTeacherTitle("Aarav").contains("Aarav"))
            assertTrue(text.paymentTitle("Aarav").contains("Aarav"))
            assertTrue(text.paymentBody("₹1,500").contains("1,500"))
            assertTrue(text.claimRejectedTitle().isNotBlank())
            assertTrue(text.msgTeacherTitle("Aarav").contains("Aarav"))
            assertTrue(text.entryTitle("Aarav").contains("Aarav"))
            assertTrue(text.entryBody("4:00 PM").contains("4:00"))
            assertTrue(text.exitTitle("Aarav").contains("Aarav"))
            assertTrue(text.exitBody("5:30 PM").contains("5:30"))
            assertTrue(text.progressTitle("Aarav").contains("Aarav"))
            assertTrue(text.progressBody("Maths Test", "45/50 (90%)").contains("45/50"))
            assertTrue(text.progressBody("Class Note", "").contains("Class Note"))
        }
    }
}
