package com.example

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.concurrent.TimeUnit

object NotificationScheduler {
    const val WORK_NAME = "tuition_bg_notifications"
    const val INTERVAL_MINUTES = 15L

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<NotificationWorker>(
            INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, INTERVAL_MINUTES, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
    }
}

/**
 * Periodic background worker (every 15 min, network required) that checks Firestore
 * for new teacher or parent events using existing indexes and security rules.
 */
@Keep
class NotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = Firebase.auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            NotificationScheduler.cancel(applicationContext)
            return Result.success()
        }

        val db = FirebaseFirestore.getInstance(
            applicationContext.getString(R.string.firestore_database_id)
        )
        val resCtx = LocaleHelper.wrapContext(applicationContext)
        val text = AndroidAlertText(resCtx)
        val nowMs = System.currentTimeMillis()

        return try {
            val profileSnap = db.collection("users").document(uid).get().await()
            if (!profileSnap.exists()) return Result.success()
            val user = (profileSnap.toObject(User::class.java) ?: return Result.success()).copy(id = uid)

            // On first run before any baseline exists, seed watermark without flooding history.
            if (!NotificationStore.isInitialized(applicationContext, uid)) {
                NotificationStore.ensureInitialized(applicationContext, uid, nowMs)
                return Result.success()
            }

            val sinceMs = NotificationStore.querySinceMs(applicationContext, uid)
            val sinceTs = Timestamp(Date(sinceMs))

            val candidates = when (user.role) {
                "TEACHER" -> checkTeacherUpdates(db, sinceTs, sinceMs, text)
                "PARENT" -> checkParentUpdates(db, user.children(), sinceTs, sinceMs, text)
                else -> emptyList()
            }

            val fresh = NotificationStore.filterNewAndMarkSeen(
                ctx = applicationContext,
                uid = uid,
                items = candidates,
                advanceToMs = nowMs
            )
            if (fresh.isNotEmpty()) {
                Notifs.show(applicationContext, fresh.map { it.title to it.body }, resCtx)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            handleFirestoreError(e, OperationType.LIST, "background_notifications")
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                e.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
            ) {
                Result.success()
            } else {
                Result.retry()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Background notification check failed; will retry", e)
            Result.retry()
        }
    }

    private suspend fun checkTeacherUpdates(
        db: FirebaseFirestore,
        sinceTs: Timestamp,
        sinceMs: Long,
        text: AlertText
    ): List<AlertItem> {
        val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

        val claims = db.collection("paymentClaims")
            .whereGreaterThan("createdAt", sinceTs)
            .get()
            .await()
            .documents
            .mapNotNull { d -> d.toObject(PaymentClaim::class.java, behavior)?.copy(id = d.id) }
            .filter { it.status == "PENDING" }

        val homework = db.collection("homework")
            .whereGreaterThan("createdAt", sinceTs)
            .get()
            .await()
            .documents
            .mapNotNull { d -> d.toObject(Homework::class.java, behavior)?.copy(id = d.id) }
            .filter { it.uploadedBy == "Parent" }

        val chats = db.collection("chats")
            .whereGreaterThan("lastAt", sinceTs)
            .get()
            .await()
            .documents
            .mapNotNull { d -> d.toObject(Chat::class.java, behavior)?.copy(id = d.id) }
            .filter { c ->
                val lastMs = c.lastAt?.toDate()?.time ?: 0L
                val readMs = c.teacherReadAt?.toDate()?.time ?: 0L
                c.lastSenderRole == "PARENT" && lastMs > readMs
            }

        val neededIds = buildSet {
            claims.forEach { if (it.studentId.isNotBlank()) add(it.studentId) }
            homework.forEach { if (it.studentId.isNotBlank()) add(it.studentId) }
            chats.forEach { if (it.id.isNotBlank()) add(it.id) }
        }
        val names = fetchStudents(db, neededIds).mapValues { it.value.name }

        return buildList {
            addAll(NotificationLogic.evaluateTeacherClaimAlerts(claims, names, text, sinceMs))
            addAll(NotificationLogic.evaluateTeacherHomeworkAlerts(homework, names, text, sinceMs))
            addAll(NotificationLogic.evaluateTeacherChatAlerts(chats, names, text, sinceMs))
        }
    }

    private suspend fun checkParentUpdates(
        db: FirebaseFirestore,
        rawChildIds: List<String>,
        sinceTs: Timestamp,
        sinceMs: Long,
        text: AlertText
    ): List<AlertItem> {
        val childIds = rawChildIds.filter { it.isNotBlank() }.distinct()
        if (childIds.isEmpty()) return emptyList()
        val linkedSet = childIds.toSet()
        val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        val todayIso = today()

        // Single-field timestamp query -> zero composite index needed.
        val announcements = db.collection("announcements")
            .whereGreaterThan("createdAt", sinceTs)
            .get()
            .await()
            .documents
            .mapNotNull { d -> d.toObject(Announcement::class.java, behavior)?.copy(id = d.id) }
            .filter { NotificationLogic.isAnnouncementActive(it, todayIso) }

        val hwCutoffDate = NotificationLogic.dateCutoffFromMs(sinceMs)
        val backdatedCutoffDate = minOf(
            hwCutoffDate,
            daysAgoIso(NotificationLogic.BACKDATED_LOOKBACK_DAYS)
        )

        val homework = mutableListOf<Homework>()
        val payments = mutableListOf<Payment>()
        val rejectedClaims = mutableListOf<PaymentClaim>()
        val chats = mutableListOf<Chat>()
        val presences = mutableListOf<Presence>()
        val progressRecords = mutableListOf<ProgressRecord>()

        for (sid in childIds) {
            // Exact match to existing composite index: homework (studentId ASC, date DESC)
            db.collection("homework")
                .whereEqualTo("studentId", sid)
                .whereGreaterThanOrEqualTo("date", hwCutoffDate)
                .orderBy("date", Query.Direction.DESCENDING)
                .get()
                .await()
                .documents
                .mapNotNullTo(homework) { d ->
                    d.toObject(Homework::class.java, behavior)?.copy(id = d.id)
                        ?.takeIf { it.uploadedBy == "Teacher" && NotificationLogic.shouldIncludeTimestamp(it.createdAt?.toDate()?.time ?: 0L, sinceMs) }
                }

            // Exact match to existing composite index: payments (studentId ASC, date ASC)
            db.collection("payments")
                .whereEqualTo("studentId", sid)
                .whereGreaterThanOrEqualTo("date", backdatedCutoffDate)
                .orderBy("date", Query.Direction.ASCENDING)
                .get()
                .await()
                .documents
                .mapNotNullTo(payments) { d ->
                    d.toObject(Payment::class.java, behavior)?.copy(id = d.id)
                        ?.takeIf { NotificationLogic.shouldIncludeTimestamp(it.createdAt?.toDate()?.time ?: 0L, sinceMs) }
                }

            // Exact match to existing composite index: paymentClaims (studentId ASC, date DESC)
            db.collection("paymentClaims")
                .whereEqualTo("studentId", sid)
                .whereGreaterThanOrEqualTo("date", backdatedCutoffDate)
                .orderBy("date", Query.Direction.DESCENDING)
                .get()
                .await()
                .documents
                .mapNotNullTo(rejectedClaims) { d ->
                    d.toObject(PaymentClaim::class.java, behavior)?.copy(id = d.id)
                        ?.takeIf { it.status == "REJECTED" && NotificationLogic.shouldIncludeTimestamp(it.decidedAt?.toDate()?.time ?: 0L, sinceMs) }
                }

            // Direct document reads (zero index needed)
            val chatSnap = db.collection("chats").document(sid).get().await()
            if (chatSnap.exists()) {
                chatSnap.toObject(Chat::class.java, behavior)?.copy(id = chatSnap.id)?.let { c ->
                    val lastMs = c.lastAt?.toDate()?.time ?: 0L
                    val readMs = c.parentReadAt?.toDate()?.time ?: 0L
                    if (c.lastSenderRole == "TEACHER" &&
                        NotificationLogic.shouldIncludeTimestamp(lastMs, sinceMs) &&
                        lastMs > readMs
                    ) {
                        chats += c
                    }
                }
            }

            val presSnap = db.collection("presence").document(sid).get().await()
            if (presSnap.exists()) {
                presSnap.toObject(Presence::class.java, behavior)?.copy(id = presSnap.id)?.let { p ->
                    val entryMs = p.entryAt?.toDate()?.time ?: 0L
                    val exitMs = p.exitAt?.toDate()?.time ?: 0L
                    if (NotificationLogic.shouldIncludeTimestamp(entryMs, sinceMs) ||
                        NotificationLogic.shouldIncludeTimestamp(exitMs, sinceMs)
                    ) {
                        presences += p
                    }
                }
            }

            // Exact match to composite index: progress (studentId ASC, createdAt ASC)
            // Filters by createdAt (not test date) so backdated scores/notes still notify.
            db.collection("progress")
                .whereEqualTo("studentId", sid)
                .whereGreaterThan("createdAt", sinceTs)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .await()
                .documents
                .mapNotNullTo(progressRecords) { d ->
                    d.toObject(ProgressRecord::class.java, behavior)?.copy(id = d.id)
                        ?.takeIf { NotificationLogic.shouldIncludeTimestamp(it.createdAt?.toDate()?.time ?: 0L, sinceMs) }
                }
        }

        // Only read student docs when needed for audience matching, batchTime reset, or display name.
        val needsAllStudents = announcements.any { it.audience != "ALL" }
        val neededIds = if (needsAllStudents) {
            linkedSet
        } else {
            buildSet {
                homework.forEach { add(it.studentId) }
                payments.forEach { add(it.studentId) }
                rejectedClaims.forEach { add(it.studentId) }
                chats.forEach { add(it.id) }
                presences.forEach { add(it.id) }
                progressRecords.forEach { add(it.studentId) }
            }
        }
        val studentsById = fetchStudents(db, neededIds)
        val names = studentsById.mapValues { it.value.name }
        val linkedStudents = studentsById.values.toList()

        return buildList {
            addAll(NotificationLogic.evaluateParentAnnouncementAlerts(announcements, linkedStudents, text, todayIso, sinceMs))
            addAll(NotificationLogic.evaluateParentHomeworkAlerts(homework, linkedSet, names, text, sinceMs))
            addAll(NotificationLogic.evaluateParentPaymentAlerts(payments, linkedSet, names, text, sinceMs))
            addAll(NotificationLogic.evaluateParentRejectedClaimAlerts(rejectedClaims, linkedSet, names, text, sinceMs))
            addAll(NotificationLogic.evaluateParentChatAlerts(chats, linkedSet, names, text, sinceMs))
            addAll(NotificationLogic.evaluateParentPresenceAlerts(presences, studentsById, text, sinceMs))
            addAll(NotificationLogic.evaluateParentProgressAlerts(progressRecords, linkedSet, names, text, sinceMs))
        }
    }

    private suspend fun fetchStudents(db: FirebaseFirestore, ids: Set<String>): Map<String, Student> {
        if (ids.isEmpty()) return emptyMap()
        val out = mutableMapOf<String, Student>()
        for (id in ids) {
            val snap = db.collection("students").document(id).get().await()
            if (snap.exists()) {
                snap.toObject(Student::class.java)?.copy(id = snap.id)?.let { out[id] = it }
            }
        }
        return out
    }

    companion object {
        private const val TAG = "NotificationWorker"
    }
}
