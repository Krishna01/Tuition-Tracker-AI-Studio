package com.example

import android.content.Context
import java.util.Calendar
import java.util.Locale

data class AlertItem(
    val key: String,
    val title: String,
    val body: String,
    val eventTimeMs: Long
)

/** Abstraction for localized notification strings so alert evaluators are pure and JVM-testable. */
interface AlertText {
    fun studentFallback(): String
    fun claimNewTitle(): String
    fun claimNewBody(studentName: String, amount: String): String
    fun hwParentTitle(): String
    fun hwParentBody(studentName: String, hwTitle: String): String
    fun msgParentTitle(studentName: String): String
    fun msgBodyFallback(): String
    fun annTitle(annTitle: String): String
    fun annBodyFallback(): String
    fun hwTeacherTitle(studentName: String): String
    fun hwTeacherBody(hwTitle: String): String
    fun paymentTitle(studentName: String): String
    fun paymentBody(amount: String): String
    fun claimRejectedTitle(): String
    fun claimRejectedBody(studentName: String, amount: String): String
    fun msgTeacherTitle(studentName: String): String
    fun entryTitle(studentName: String): String
    fun entryBody(time: String): String
    fun exitTitle(studentName: String): String
    fun exitBody(time: String): String
    fun progressTitle(studentName: String): String
    fun progressBody(title: String, scoreText: String): String
}

class AndroidAlertText(private val ctx: Context) : AlertText {
    override fun studentFallback(): String = ctx.getString(R.string.notif_student_fallback)
    override fun claimNewTitle(): String = ctx.getString(R.string.notif_claim_new_title)
    override fun claimNewBody(studentName: String, amount: String): String =
        ctx.getString(R.string.notif_claim_new_body, studentName, amount)
    override fun hwParentTitle(): String = ctx.getString(R.string.notif_hw_parent_title)
    override fun hwParentBody(studentName: String, hwTitle: String): String =
        ctx.getString(R.string.notif_hw_parent_body, studentName, hwTitle)
    override fun msgParentTitle(studentName: String): String =
        ctx.getString(R.string.notif_msg_parent_title, studentName)
    override fun msgBodyFallback(): String = ctx.getString(R.string.notif_msg_body_fallback)
    override fun annTitle(annTitle: String): String = ctx.getString(R.string.notif_ann_title, annTitle)
    override fun annBodyFallback(): String = ctx.getString(R.string.notif_ann_body_fallback)
    override fun hwTeacherTitle(studentName: String): String =
        ctx.getString(R.string.notif_hw_teacher_title, studentName)
    override fun hwTeacherBody(hwTitle: String): String = ctx.getString(R.string.notif_hw_teacher_body, hwTitle)
    override fun paymentTitle(studentName: String): String =
        ctx.getString(R.string.notif_payment_title, studentName)
    override fun paymentBody(amount: String): String = ctx.getString(R.string.notif_payment_body, amount)
    override fun claimRejectedTitle(): String = ctx.getString(R.string.notif_claim_rejected_title)
    override fun claimRejectedBody(studentName: String, amount: String): String =
        ctx.getString(R.string.notif_claim_rejected_body, studentName, amount)
    override fun msgTeacherTitle(studentName: String): String =
        ctx.getString(R.string.notif_msg_teacher_title, studentName)
    override fun entryTitle(studentName: String): String = ctx.getString(R.string.notif_entry_title, studentName)
    override fun entryBody(time: String): String = ctx.getString(R.string.notif_entry_body, time)
    override fun exitTitle(studentName: String): String = ctx.getString(R.string.notif_exit_title, studentName)
    override fun exitBody(time: String): String = ctx.getString(R.string.notif_exit_body, time)
    override fun progressTitle(studentName: String): String =
        ctx.getString(R.string.notif_progress_title, studentName)
    override fun progressBody(title: String, scoreText: String): String =
        if (scoreText.isNotBlank()) ctx.getString(R.string.notif_progress_score_body, title, scoreText)
        else ctx.getString(R.string.notif_progress_note_body, title)
}

object NotificationLogic {
    /** Overlap window used in timestamp queries and filtering to tolerate device clock skew. */
    const val CLOCK_SKEW_BUFFER_MS = 5 * 60_000L

    /** Lookback window for date-indexed queries where events may be backdated or decided later. */
    const val BACKDATED_LOOKBACK_DAYS = 30

    fun isAnnouncementActive(a: Announcement, todayIso: String = today()): Boolean =
        a.validUntil.isBlank() || a.validUntil >= todayIso

    /** Converts a millis timestamp into an ISO date shifted back 1 day to cover timezone/midnight edges. */
    fun dateCutoffFromMs(ms: Long): String {
        val c = Calendar.getInstance()
        c.timeInMillis = ms.coerceAtLeast(86_400_000L)
        c.add(Calendar.DAY_OF_YEAR, -1)
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun shouldIncludeTimestamp(eventMs: Long, sinceMs: Long?): Boolean {
        if (sinceMs == null) return true
        return eventMs > 0L && eventMs >= sinceMs
    }

    private fun studentName(names: Map<String, String>, id: String, text: AlertText): String =
        names[id]?.takeIf { it.isNotBlank() } ?: text.studentFallback()

    // ---------- Alert key builders (shared between live listeners & WorkManager) ----------

    fun claimNewKey(claimId: String): String = "claim_new:$claimId"
    fun claimRejectedKey(claimId: String): String = "claim_rej:$claimId"
    fun homeworkKey(homeworkId: String): String = "hw:$homeworkId"
    fun paymentKey(paymentId: String): String = "pay:$paymentId"
    fun announcementKey(announcementId: String): String = "ann:$announcementId"
    fun chatKey(studentId: String, lastAtMs: Long): String = "chat:$studentId:$lastAtMs"
    fun entryKey(studentId: String, entryAtMs: Long): String = "entry:$studentId:$entryAtMs"
    fun exitKey(studentId: String, exitAtMs: Long): String = "exit:$studentId:$exitAtMs"
    fun progressKey(progressId: String): String = "prog:$progressId"

    // ---------- Teacher alerts ----------

    fun evaluateTeacherClaimAlerts(
        claims: List<PaymentClaim>,
        studentNames: Map<String, String>,
        text: AlertText,
        sinceMs: Long? = null
    ): List<AlertItem> = claims.mapNotNull { c ->
        if (c.id.isBlank() || c.status != "PENDING") return@mapNotNull null
        val ts = c.createdAt?.toDate()?.time ?: 0L
        if (!shouldIncludeTimestamp(ts, sinceMs)) return@mapNotNull null
        AlertItem(
            key = claimNewKey(c.id),
            title = text.claimNewTitle(),
            body = text.claimNewBody(studentName(studentNames, c.studentId, text), inr(c.amount)),
            eventTimeMs = ts
        )
    }

    fun evaluateTeacherHomeworkAlerts(
        homework: List<Homework>,
        studentNames: Map<String, String>,
        text: AlertText,
        sinceMs: Long? = null
    ): List<AlertItem> = homework.mapNotNull { h ->
        if (h.id.isBlank() || h.uploadedBy != "Parent") return@mapNotNull null
        val ts = h.createdAt?.toDate()?.time ?: 0L
        if (!shouldIncludeTimestamp(ts, sinceMs)) return@mapNotNull null
        AlertItem(
            key = homeworkKey(h.id),
            title = text.hwParentTitle(),
            body = text.hwParentBody(studentName(studentNames, h.studentId, text), h.title),
            eventTimeMs = ts
        )
    }

    fun evaluateTeacherChatAlerts(
        chats: List<Chat>,
        studentNames: Map<String, String>,
        text: AlertText,
        sinceMs: Long? = null,
        activeThreadId: String? = null
    ): List<AlertItem> = chats.mapNotNull { c ->
        if (c.id.isBlank() || c.lastSenderRole != "PARENT") return@mapNotNull null
        val lastMs = c.lastAt?.toDate()?.time ?: return@mapNotNull null
        if (!shouldIncludeTimestamp(lastMs, sinceMs)) return@mapNotNull null
        if (activeThreadId == c.id) return@mapNotNull null
        val readMs = c.teacherReadAt?.toDate()?.time ?: 0L
        if (readMs >= lastMs) return@mapNotNull null
        AlertItem(
            key = chatKey(c.id, lastMs),
            title = text.msgParentTitle(studentName(studentNames, c.id, text)),
            body = c.lastText.ifBlank { text.msgBodyFallback() },
            eventTimeMs = lastMs
        )
    }

    // ---------- Parent alerts (for every linked child) ----------

    fun evaluateParentAnnouncementAlerts(
        announcements: List<Announcement>,
        linkedStudents: List<Student>,
        text: AlertText,
        todayIso: String = today(),
        sinceMs: Long? = null
    ): List<AlertItem> = announcements.mapNotNull { a ->
        if (a.id.isBlank()) return@mapNotNull null
        if (!isAnnouncementActive(a, todayIso)) return@mapNotNull null
        val visible = a.audience == "ALL" || linkedStudents.any { a.visibleTo(it) }
        if (!visible) return@mapNotNull null
        val ts = a.createdAt?.toDate()?.time ?: 0L
        if (!shouldIncludeTimestamp(ts, sinceMs)) return@mapNotNull null
        AlertItem(
            key = announcementKey(a.id),
            title = text.annTitle(a.title),
            body = a.body.ifBlank { text.annBodyFallback() },
            eventTimeMs = ts
        )
    }

    fun evaluateParentHomeworkAlerts(
        homework: List<Homework>,
        linkedIds: Set<String>,
        studentNames: Map<String, String>,
        text: AlertText,
        sinceMs: Long? = null
    ): List<AlertItem> = homework.mapNotNull { h ->
        if (h.id.isBlank() || h.studentId !in linkedIds || h.uploadedBy != "Teacher") return@mapNotNull null
        val ts = h.createdAt?.toDate()?.time ?: 0L
        if (!shouldIncludeTimestamp(ts, sinceMs)) return@mapNotNull null
        AlertItem(
            key = homeworkKey(h.id),
            title = text.hwTeacherTitle(studentName(studentNames, h.studentId, text)),
            body = text.hwTeacherBody(h.title),
            eventTimeMs = ts
        )
    }

    fun evaluateParentPaymentAlerts(
        payments: List<Payment>,
        linkedIds: Set<String>,
        studentNames: Map<String, String>,
        text: AlertText,
        sinceMs: Long? = null
    ): List<AlertItem> = payments.mapNotNull { p ->
        if (p.id.isBlank() || p.studentId !in linkedIds) return@mapNotNull null
        val ts = p.createdAt?.toDate()?.time ?: 0L
        if (ts <= 0L || !shouldIncludeTimestamp(ts, sinceMs)) return@mapNotNull null
        AlertItem(
            key = paymentKey(p.id),
            title = text.paymentTitle(studentName(studentNames, p.studentId, text)),
            body = text.paymentBody(inr(p.amount)),
            eventTimeMs = ts
        )
    }

    fun evaluateParentRejectedClaimAlerts(
        claims: List<PaymentClaim>,
        linkedIds: Set<String>,
        studentNames: Map<String, String>,
        text: AlertText,
        sinceMs: Long? = null
    ): List<AlertItem> = claims.mapNotNull { c ->
        if (c.id.isBlank() || c.studentId !in linkedIds || c.status != "REJECTED") return@mapNotNull null
        val ts = c.decidedAt?.toDate()?.time ?: 0L
        if (!shouldIncludeTimestamp(ts, sinceMs)) return@mapNotNull null
        AlertItem(
            key = claimRejectedKey(c.id),
            title = text.claimRejectedTitle(),
            body = text.claimRejectedBody(studentName(studentNames, c.studentId, text), inr(c.amount)),
            eventTimeMs = ts
        )
    }

    fun evaluateParentChatAlerts(
        chats: List<Chat>,
        linkedIds: Set<String>,
        studentNames: Map<String, String>,
        text: AlertText,
        sinceMs: Long? = null,
        activeThreadId: String? = null
    ): List<AlertItem> = chats.mapNotNull { c ->
        if (c.id.isBlank() || c.id !in linkedIds || c.lastSenderRole != "TEACHER") return@mapNotNull null
        val lastMs = c.lastAt?.toDate()?.time ?: return@mapNotNull null
        if (!shouldIncludeTimestamp(lastMs, sinceMs)) return@mapNotNull null
        if (activeThreadId == c.id) return@mapNotNull null
        val readMs = c.parentReadAt?.toDate()?.time ?: 0L
        if (readMs >= lastMs) return@mapNotNull null
        AlertItem(
            key = chatKey(c.id, lastMs),
            title = text.msgTeacherTitle(studentName(studentNames, c.id, text)),
            body = c.lastText.ifBlank { text.msgBodyFallback() },
            eventTimeMs = lastMs
        )
    }

    fun evaluateParentPresenceAlerts(
        presenceList: List<Presence>,
        linkedStudentsById: Map<String, Student>,
        text: AlertText,
        sinceMs: Long? = null
    ): List<AlertItem> {
        val out = mutableListOf<AlertItem>()
        for (p in presenceList) {
            val student = linkedStudentsById[p.id] ?: continue
            val active = currentPresence(p, student.batchTime) ?: continue
            val name = student.name.ifBlank { text.studentFallback() }
            val entryTs = active.entryAt
            if (entryTs != null) {
                val entryMs = entryTs.toDate().time
                if (shouldIncludeTimestamp(entryMs, sinceMs)) {
                    out += AlertItem(
                        key = entryKey(p.id, entryMs),
                        title = text.entryTitle(name),
                        body = text.entryBody(clockText(entryTs)),
                        eventTimeMs = entryMs
                    )
                }
            }
            val exitTs = active.exitAt
            if (exitTs != null) {
                val exitMs = exitTs.toDate().time
                if (shouldIncludeTimestamp(exitMs, sinceMs)) {
                    out += AlertItem(
                        key = exitKey(p.id, exitMs),
                        title = text.exitTitle(name),
                        body = text.exitBody(clockText(exitTs)),
                        eventTimeMs = exitMs
                    )
                }
            }
        }
        return out
    }

    fun evaluateParentProgressAlerts(
        records: List<ProgressRecord>,
        linkedIds: Set<String>,
        studentNames: Map<String, String>,
        text: AlertText,
        sinceMs: Long? = null
    ): List<AlertItem> = records.mapNotNull { r ->
        if (r.id.isBlank() || r.studentId !in linkedIds) return@mapNotNull null
        val ts = r.createdAt?.toDate()?.time ?: 0L
        if (!shouldIncludeTimestamp(ts, sinceMs)) return@mapNotNull null
        val score = formatProgressScore(r.marks, r.maxMarks)
        AlertItem(
            key = progressKey(r.id),
            title = text.progressTitle(studentName(studentNames, r.studentId, text)),
            body = text.progressBody(r.title, score),
            eventTimeMs = ts
        )
    }
}
