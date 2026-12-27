package com.example

import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class NotificationLogicTest {

    private class FakeAlertText : AlertText {
        override fun studentFallback() = "Student"
        override fun claimNewTitle() = "New claim"
        override fun claimNewBody(studentName: String, amount: String) = "$studentName claimed $amount"
        override fun hwParentTitle() = "Parent HW"
        override fun hwParentBody(studentName: String, hwTitle: String) = "$studentName: $hwTitle"
        override fun msgParentTitle(studentName: String) = "Msg from $studentName parent"
        override fun msgBodyFallback() = "New message"
        override fun annTitle(annTitle: String) = "Ann: $annTitle"
        override fun annBodyFallback() = "View"
        override fun hwTeacherTitle(studentName: String) = "HW for $studentName"
        override fun hwTeacherBody(hwTitle: String) = hwTitle
        override fun paymentTitle(studentName: String) = "Paid for $studentName"
        override fun paymentBody(amount: String) = "$amount received"
        override fun claimRejectedTitle() = "Claim rejected"
        override fun claimRejectedBody(studentName: String, amount: String) = "$studentName: $amount"
        override fun msgTeacherTitle(studentName: String) = "Teacher msg ($studentName)"
        override fun entryTitle(studentName: String) = "$studentName entered"
        override fun entryBody(time: String) = "In at $time"
        override fun exitTitle(studentName: String) = "$studentName left"
        override fun exitBody(time: String) = "Out at $time"
        override fun progressTitle(studentName: String) = "Progress: $studentName"
        override fun progressBody(title: String, scoreText: String) =
            if (scoreText.isNotBlank()) "$title: $scoreText" else "Note: $title"
    }

    private val text = FakeAlertText()
    private val nowMs = System.currentTimeMillis()
    private fun ts(ms: Long) = Timestamp(Date(ms))

    private val aarav = Student(id = "s1", name = "Aarav", grade = "8", batchTime = "16:00")
    private val diya = Student(id = "s2", name = "Diya", grade = "10", batchTime = "18:00")
    private val other = Student(id = "s3", name = "Other", grade = "5", batchTime = "15:00")
    private val names = mapOf("s1" to "Aarav", "s2" to "Diya", "s3" to "Other")

    // ---------- Teacher alerts ----------

    @Test
    fun `teacher claim alerts include only pending claims after sinceMs`() {
        val claims = listOf(
            PaymentClaim(id = "c1", studentId = "s1", amount = 1500.0, status = "PENDING", createdAt = ts(nowMs)),
            PaymentClaim(id = "c2", studentId = "s1", amount = 1500.0, status = "CONFIRMED", createdAt = ts(nowMs)),
            PaymentClaim(id = "c3", studentId = "s1", amount = 1500.0, status = "REJECTED", createdAt = ts(nowMs)),
            PaymentClaim(id = "c4", studentId = "s2", amount = 2000.0, status = "PENDING", createdAt = ts(nowMs - 600_000L))
        )
        val alerts = NotificationLogic.evaluateTeacherClaimAlerts(claims, names, text, sinceMs = nowMs - 60_000L)
        assertEquals(listOf("claim_new:c1"), alerts.map { it.key })
        assertTrue(alerts.first().body.contains("Aarav"))
    }

    @Test
    fun `teacher homework alerts include only parent uploads`() {
        val hw = listOf(
            Homework(id = "h1", studentId = "s1", title = "Solved sheet", uploadedBy = "Parent", createdAt = ts(nowMs)),
            Homework(id = "h2", studentId = "s1", title = "Chapter 4", uploadedBy = "Teacher", createdAt = ts(nowMs))
        )
        val alerts = NotificationLogic.evaluateTeacherHomeworkAlerts(hw, names, text, sinceMs = nowMs - 60_000L)
        assertEquals(listOf("hw:h1"), alerts.map { it.key })
        assertEquals("Aarav: Solved sheet", alerts.first().body)
    }

    @Test
    fun `teacher chat alerts skip read messages, teacher messages, and active thread`() {
        val chats = listOf(
            Chat(id = "s1", lastText = "Will be late", lastSenderRole = "PARENT", lastAt = ts(nowMs), teacherReadAt = ts(nowMs - 10_000L)),
            Chat(id = "s2", lastText = "Already read", lastSenderRole = "PARENT", lastAt = ts(nowMs), teacherReadAt = ts(nowMs)),
            Chat(id = "s3", lastText = "Teacher reply", lastSenderRole = "TEACHER", lastAt = ts(nowMs)),
            Chat(id = "s4", lastText = "Viewing now", lastSenderRole = "PARENT", lastAt = ts(nowMs))
        )
        val alerts = NotificationLogic.evaluateTeacherChatAlerts(chats, names, text, sinceMs = nowMs - 60_000L, activeThreadId = "s4")
        assertEquals(listOf(NotificationLogic.chatKey("s1", nowMs)), alerts.map { it.key })
        assertEquals("Will be late", alerts.first().body)
    }

    // ---------- Parent alerts (all linked children) ----------

    @Test
    fun `parent announcements match class or batch and skip expired`() {
        val anns = listOf(
            Announcement(id = "a1", title = "Holiday", body = "Tomorrow off", audience = "ALL", validUntil = "", createdAt = ts(nowMs)),
            Announcement(id = "a2", title = "Class 8 test", audience = "class:8", validUntil = "2099-12-31", createdAt = ts(nowMs)),
            Announcement(id = "a3", title = "6pm shift", audience = "batch:18:00", validUntil = "", createdAt = ts(nowMs)),
            Announcement(id = "a4", title = "Class 5 only", audience = "class:5", validUntil = "", createdAt = ts(nowMs)),
            Announcement(id = "a5", title = "Expired", audience = "ALL", validUntil = "2020-01-01", createdAt = ts(nowMs))
        )
        val alerts = NotificationLogic.evaluateParentAnnouncementAlerts(
            anns,
            linkedStudents = listOf(aarav, diya),
            text = text,
            todayIso = "2026-12-27",
            sinceMs = nowMs - 60_000L
        )
        assertEquals(listOf("ann:a1", "ann:a2", "ann:a3"), alerts.map { it.key })
    }

    @Test
    fun `parent homework alerts include only teacher uploads for linked children`() {
        val hw = listOf(
            Homework(id = "h1", studentId = "s1", title = "Algebra", uploadedBy = "Teacher", createdAt = ts(nowMs)),
            Homework(id = "h2", studentId = "s2", title = "Grammar", uploadedBy = "Teacher", createdAt = ts(nowMs)),
            Homework(id = "h3", studentId = "s1", title = "My answer", uploadedBy = "Parent", createdAt = ts(nowMs)),
            Homework(id = "h4", studentId = "s3", title = "Other kid", uploadedBy = "Teacher", createdAt = ts(nowMs))
        )
        val alerts = NotificationLogic.evaluateParentHomeworkAlerts(hw, setOf("s1", "s2"), names, text, sinceMs = nowMs - 60_000L)
        assertEquals(listOf("hw:h1", "hw:h2"), alerts.map { it.key })
    }

    @Test
    fun `parent payment alerts include only linked children after sinceMs`() {
        val pays = listOf(
            Payment(id = "p1", studentId = "s1", amount = 1200.0, createdAt = ts(nowMs)),
            Payment(id = "p2", studentId = "s2", amount = 1800.0, createdAt = ts(nowMs)),
            Payment(id = "p3", studentId = "s3", amount = 900.0, createdAt = ts(nowMs)),
            Payment(id = "p4", studentId = "s1", amount = 1200.0, createdAt = ts(nowMs - 900_000L))
        )
        val alerts = NotificationLogic.evaluateParentPaymentAlerts(pays, setOf("s1", "s2"), names, text, sinceMs = nowMs - 60_000L)
        assertEquals(listOf("pay:p1", "pay:p2"), alerts.map { it.key })
    }

    @Test
    fun `parent rejected claim alerts skip pending, confirmed, unlinked, and missing decidedAt`() {
        val claims = listOf(
            PaymentClaim(id = "c1", studentId = "s1", amount = 1000.0, status = "REJECTED", decidedAt = ts(nowMs)),
            PaymentClaim(id = "c2", studentId = "s2", amount = 1500.0, status = "REJECTED", decidedAt = ts(nowMs)),
            PaymentClaim(id = "c3", studentId = "s1", amount = 1000.0, status = "CONFIRMED", decidedAt = ts(nowMs)),
            PaymentClaim(id = "c4", studentId = "s1", amount = 1000.0, status = "PENDING"),
            PaymentClaim(id = "c5", studentId = "s1", amount = 1000.0, status = "REJECTED", decidedAt = null),
            PaymentClaim(id = "c6", studentId = "s3", amount = 1000.0, status = "REJECTED", decidedAt = ts(nowMs))
        )
        val alerts = NotificationLogic.evaluateParentRejectedClaimAlerts(claims, setOf("s1", "s2"), names, text, sinceMs = nowMs - 60_000L)
        assertEquals(listOf("claim_rej:c1", "claim_rej:c2"), alerts.map { it.key })
    }

    @Test
    fun `parent chat alerts include only unread teacher messages for linked children`() {
        val chats = listOf(
            Chat(id = "s1", lastText = "Good progress", lastSenderRole = "TEACHER", lastAt = ts(nowMs), parentReadAt = ts(nowMs - 5_000L)),
            Chat(id = "s2", lastText = "Read already", lastSenderRole = "TEACHER", lastAt = ts(nowMs), parentReadAt = ts(nowMs)),
            Chat(id = "s1", lastText = "From parent", lastSenderRole = "PARENT", lastAt = ts(nowMs)),
            Chat(id = "s3", lastText = "Unlinked", lastSenderRole = "TEACHER", lastAt = ts(nowMs))
        )
        val alerts = NotificationLogic.evaluateParentChatAlerts(chats, setOf("s1", "s2"), names, text, sinceMs = nowMs - 60_000L)
        assertEquals(listOf(NotificationLogic.chatKey("s1", nowMs)), alerts.map { it.key })
    }

    @Test
    fun `parent presence alerts report entry and exit independently and ignore stale presence`() {
        val entryMs = nowMs - 30_000L
        val exitMs = nowMs - 5_000L
        val todayStr = today()
        val presences = listOf(
            Presence(id = "s1", date = todayStr, entryAt = ts(entryMs), exitAt = ts(exitMs)),
            Presence(id = "s2", date = todayStr, entryAt = ts(entryMs), exitAt = null),
            Presence(id = "s3", date = todayStr, entryAt = ts(entryMs), exitAt = null),
            Presence(id = "s2", date = "2020-01-01", entryAt = ts(nowMs - 86_400_000L * 5), exitAt = null)
        )
        val alerts = NotificationLogic.evaluateParentPresenceAlerts(
            presences,
            linkedStudentsById = mapOf("s1" to aarav.copy(batchTime = ""), "s2" to diya.copy(batchTime = "")),
            text = text,
            sinceMs = nowMs - 60_000L
        )
        assertEquals(
            listOf(
                NotificationLogic.entryKey("s1", entryMs),
                NotificationLogic.exitKey("s1", exitMs),
                NotificationLogic.entryKey("s2", entryMs)
            ),
            alerts.map { it.key }
        )
    }

    @Test
    fun `timestamp and date helpers handle skew window safely`() {
        assertTrue(NotificationLogic.shouldIncludeTimestamp(nowMs, null))
        assertFalse(NotificationLogic.shouldIncludeTimestamp(0L, nowMs - 1000L))
        assertTrue(NotificationLogic.shouldIncludeTimestamp(nowMs, nowMs))
        assertFalse(NotificationLogic.shouldIncludeTimestamp(nowMs - 1000L, nowMs))
        val cutoff = NotificationLogic.dateCutoffFromMs(nowMs)
        assertTrue(cutoff < today() || cutoff == today())
        assertEquals(10, cutoff.length)
    }

    @Test
    fun `parent progress alerts include only linked children newer than sinceMs`() {
        val records = listOf(
            ProgressRecord(id = "pr1", studentId = "s1", title = "Maths Test", date = "2026-05-01", marks = 45.0, maxMarks = 50.0, createdAt = ts(nowMs)),
            ProgressRecord(id = "pr2", studentId = "s2", title = "Class note", date = "2026-05-01", marks = 0.0, maxMarks = 0.0, note = "Attentive", createdAt = ts(nowMs)),
            ProgressRecord(id = "pr3", studentId = "s3", title = "Other child", date = "2026-05-01", marks = 20.0, maxMarks = 20.0, createdAt = ts(nowMs)),
            ProgressRecord(id = "pr4", studentId = "s1", title = "Old test", date = "2026-04-01", marks = 10.0, maxMarks = 20.0, createdAt = ts(nowMs - 600_000L)),
            ProgressRecord(id = "", studentId = "s1", title = "Missing id", date = "2026-05-01", marks = 10.0, maxMarks = 20.0, createdAt = ts(nowMs))
        )
        val alerts = NotificationLogic.evaluateParentProgressAlerts(
            records,
            setOf("s1", "s2"),
            names,
            text,
            sinceMs = nowMs - 60_000L
        )
        assertEquals(listOf("prog:pr1", "prog:pr2"), alerts.map { it.key })
        assertEquals("Progress: Aarav", alerts[0].title)
        assertEquals("Maths Test: 45/50 (90%)", alerts[0].body)
        assertEquals("Progress: Diya", alerts[1].title)
        assertEquals("Note: Class note", alerts[1].body)
    }
}
