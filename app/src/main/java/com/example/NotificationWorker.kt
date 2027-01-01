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
    const val INTERVAL_MINUTES = 60L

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
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
    }
}

internal data class TuitionCheckSummary(
    val alerts: List<AlertItem>,
    val shouldRetry: Boolean,
    val skippedUnavailableIds: List<String>,
    val transientFailedIds: List<String>
)

internal sealed class SingleTuitionOutcome {
    data class Ok(val alerts: List<AlertItem>) : SingleTuitionOutcome()
    data object SkippedUnavailable : SingleTuitionOutcome()
    data object TransientFailure : SingleTuitionOutcome()
}

/**
 * Runs notification checks independently for every candidate tuition ID.
 * A revoked, deleted, or failing tuition never prevents the remaining tuitions from being checked.
 */
internal suspend fun runTuitionChecks(
    candidateTuitionIds: Collection<String>,
    checkOne: suspend (String) -> SingleTuitionOutcome
): TuitionCheckSummary {
    val allFresh = mutableListOf<AlertItem>()
    val skipped = mutableListOf<String>()
    val transient = mutableListOf<String>()
    for (tid in candidateTuitionIds) {
        when (val outcome = checkOne(tid)) {
            is SingleTuitionOutcome.Ok -> allFresh += outcome.alerts
            SingleTuitionOutcome.SkippedUnavailable -> skipped += tid
            SingleTuitionOutcome.TransientFailure -> transient += tid
        }
    }
    return TuitionCheckSummary(
        alerts = allFresh,
        shouldRetry = transient.isNotEmpty(),
        skippedUnavailableIds = skipped,
        transientFailedIds = transient
    )
}

/**
 * Periodic background worker (every 60 min, network required) that checks Firestore
 * across each accessible non-DELETED tuition and every linked child using tuition-scoped keys.
 */
@Keep
class NotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        AppCheckInit.install(applicationContext)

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
            val profileSnap = TuitionPaths.userDoc(db, uid).get().await()
            if (!profileSnap.exists()) return Result.success()
            val profile = (profileSnap.toObject(UserProfile::class.java) ?: return Result.success()).copy(id = uid)

            val candidateTuitionIds = buildSet {
                profile.tuitionIds.filter { it.isNotBlank() }.forEach { add(it) }
                profile.childLinks.map { it.tuitionId }.filter { it.isNotBlank() }.forEach { add(it) }
            }
            if (candidateTuitionIds.isEmpty()) return Result.success()

            val summary = runTuitionChecks(candidateTuitionIds) { tid ->
                try {
                    SingleTuitionOutcome.Ok(checkTuition(db, uid, tid, nowMs, text))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: FirebaseFirestoreException) {
                    handleFirestoreError(e, OperationType.LIST, TuitionPaths.tuitionPath(tid))
                    if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        e.code == FirebaseFirestoreException.Code.UNAUTHENTICATED ||
                        e.code == FirebaseFirestoreException.Code.NOT_FOUND
                    ) {
                        SingleTuitionOutcome.SkippedUnavailable
                    } else {
                        SingleTuitionOutcome.TransientFailure
                    }
                }
            }

            if (summary.alerts.isNotEmpty()) {
                Notifs.show(applicationContext, summary.alerts.map { it.title to it.body }, resCtx)
            }
            if (summary.shouldRetry) Result.retry() else Result.success()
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

    private suspend fun checkTuition(
        db: FirebaseFirestore,
        uid: String,
        tid: String,
        nowMs: Long,
        text: AlertText
    ): List<AlertItem> {
        val tSnap = TuitionPaths.tuitionDoc(db, tid).get().await()
        if (!tSnap.exists()) return emptyList()
        if (tSnap.getString("status") == TUITION_STATUS_DELETED) return emptyList()

        val memberSnap = TuitionPaths.memberDoc(db, tid, uid).get().await()
        val memberRole = if (memberSnap.exists()) memberSnap.getString("role").orEmpty() else ""

        val scopeKey = NotificationStore.scopeKey(uid, tid)
        // On first run before any baseline exists for this tuition, seed watermark without flooding history.
        if (!NotificationStore.isInitialized(applicationContext, scopeKey)) {
            NotificationStore.ensureInitialized(applicationContext, scopeKey, nowMs)
            return emptyList()
        }

        val sinceMs = NotificationStore.querySinceMs(applicationContext, scopeKey)
        val sinceTs = Timestamp(Date(sinceMs))

        val candidates = when (memberRole) {
            "OWNER" -> checkTeacherUpdates(db, tid, isOwner = true, sinceTs = sinceTs, sinceMs = sinceMs, text = text)
            "TEACHER" -> checkTeacherUpdates(db, tid, isOwner = false, sinceTs = sinceTs, sinceMs = sinceMs, text = text)
            else -> {
                val parentSnap = TuitionPaths.parentAccessDoc(db, tid, uid).get().await()
                val pa = if (parentSnap.exists()) parentSnap.toObject(ParentAccess::class.java) else null
                val childIds = pa?.studentIds.orEmpty()
                if (childIds.isEmpty()) emptyList()
                else checkParentUpdates(db, tid, childIds, sinceTs, sinceMs, text)
            }
        }

        return NotificationStore.filterNewAndMarkSeen(
            ctx = applicationContext,
            uid = scopeKey,
            items = candidates,
            advanceToMs = nowMs
        )
    }

    private suspend fun checkTeacherUpdates(
        db: FirebaseFirestore,
        tid: String,
        isOwner: Boolean,
        sinceTs: Timestamp,
        sinceMs: Long,
        text: AlertText
    ): List<AlertItem> {
        val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

        // Only owners have read permission for paymentClaims in firestore.rules.
        val claims = if (isOwner) {
            TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_PAYMENT_CLAIMS)
                .whereGreaterThan("createdAt", sinceTs)
                .get()
                .await()
                .documents
                .mapNotNull { d -> d.toObject(PaymentClaim::class.java, behavior)?.copy(id = d.id) }
                .filter { it.status == "PENDING" }
        } else {
            emptyList()
        }

        val homework = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_HOMEWORK)
            .whereGreaterThan("createdAt", sinceTs)
            .get()
            .await()
            .documents
            .mapNotNull { d -> d.toObject(Homework::class.java, behavior)?.copy(id = d.id) }
            .filter { it.uploadedBy == "Parent" }

        val chats = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_CHATS)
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
        val names = fetchStudents(db, tid, neededIds).mapValues { it.value.name }

        return buildList {
            if (isOwner) {
                addAll(NotificationLogic.evaluateTeacherClaimAlerts(claims, names, text, sinceMs))
            }
            addAll(NotificationLogic.evaluateTeacherHomeworkAlerts(homework, names, text, sinceMs))
            addAll(NotificationLogic.evaluateTeacherChatAlerts(chats, names, text, sinceMs))
        }
    }

    private suspend fun checkParentUpdates(
        db: FirebaseFirestore,
        tid: String,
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
        val announcements = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_ANNOUNCEMENTS)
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
            try {
                // Exact match to existing composite index: homework (studentId ASC, date DESC)
                TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_HOMEWORK)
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
                TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_PAYMENTS)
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
                TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_PAYMENT_CLAIMS)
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
                val chatSnap = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_CHATS).document(sid).get().await()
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

                val presSnap = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_PRESENCE).document(sid).get().await()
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
                TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_PROGRESS)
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                // One revoked/deleted child must not prevent checks for other linked children.
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    e.code != FirebaseFirestoreException.Code.NOT_FOUND
                ) {
                    throw e
                }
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
        val studentsById = fetchStudents(db, tid, neededIds)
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

    private suspend fun fetchStudents(db: FirebaseFirestore, tid: String, ids: Set<String>): Map<String, Student> {
        if (ids.isEmpty()) return emptyMap()
        val out = mutableMapOf<String, Student>()
        val col = TuitionPaths.tuitionCollection(db, tid, TuitionPaths.SUB_STUDENTS)
        for (id in ids) {
            val snap = col.document(id).get().await()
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
