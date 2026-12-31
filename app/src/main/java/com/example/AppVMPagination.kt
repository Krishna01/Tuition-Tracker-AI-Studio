package com.example

import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.friendlyFirestoreMessage
import com.example.data.handleFirestoreError
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private const val TEACHER_KEY = "__TEACHER__"

/** Clamps a month query end date to the day before [cutoff] so live-window days are not re-read. */
internal fun attendanceHistoryQueryEnd(monthStart: String, monthEnd: String, cutoff: String): String? {
    if (monthStart >= cutoff) return null
    if (monthEnd < cutoff) return monthEnd
    val dayBefore = dayBeforeIso(cutoff) ?: return monthEnd
    return if (dayBefore < monthStart) null else dayBefore
}

/** Merges recent live attendance with older cached attendance; recent records win on duplicate IDs. */
internal fun mergeAttendanceRecords(recent: List<Attendance>, older: List<Attendance>): List<Attendance> =
    (recent + older).distinctBy { it.id }

internal fun shouldReuseRecentForExport(recentLoaded: Boolean, hasRecentSnapshot: Boolean): Boolean =
    recentLoaded && hasRecentSnapshot

// ---------- Rebuild merged state flows ----------

internal fun AppVM.rebuildAnnouncements() {
    announcements.value = (latestAnnouncements + olderAnnouncements)
        .distinctBy { it.id }
        .sortedByDescending { it.date }
}

internal fun AppVM.rebuildHomework() {
    val all = buildList {
        latestHomeworkByKey.values.forEach { addAll(it) }
        olderHomeworkByKey.values.forEach { addAll(it) }
    }
    homework.value = all.distinctBy { it.id }.sortedByDescending { it.date }
    hasMoreHomework.value = homeworkHasMoreByKey.values.any { it }
}

internal fun AppVM.rebuildClaims() {
    val all = buildList {
        addAll(pendingClaimsLive)
        latestClaimsByKey.values.forEach { addAll(it) }
        olderClaimsByKey.values.forEach { addAll(it) }
    }
    claims.value = all.distinctBy { it.id }.sortedByDescending { it.date }
    hasMoreClaims.value = claimHasMoreByKey.values.any { it }
}

internal fun AppVM.rebuildAttendance() {
    val all = buildList {
        recentAttendanceByKey.values.forEach { addAll(it) }
        attendanceMonthCache.values.forEach { addAll(it) }
        attendanceSummaryMonthCache.values.forEach { addAll(it) }
        attendanceDateCache.values.forEach { addAll(it) }
    }
    attendance.value = all.distinctBy { it.id }
}

internal fun AppVM.rebuildPayments() {
    val all = buildList {
        recentPaymentsByKey.values.forEach { addAll(it) }
        historicalPaymentsByKey.values.forEach { addAll(it) }
    }
    payments.value = all.distinctBy { it.id }.sortedByDescending { it.date }
}

internal fun AppVM.rebuildProgress() {
    val all = buildList {
        progressByKey.values.forEach { addAll(it) }
    }
    progress.value = all.distinctBy { it.id }.sortedByDescending { it.date }
}

// ---------- Local cache sync helpers after mutations ----------

internal fun AppVM.removeAnnouncementFromOlder(id: String) {
    olderAnnouncements = olderAnnouncements.filterNot { it.id == id }
    rebuildAnnouncements()
}

internal fun AppVM.removeHomeworkFromOlder(id: String) {
    olderHomeworkByKey.keys.toList().forEach { k ->
        olderHomeworkByKey[k] = olderHomeworkByKey[k].orEmpty().filterNot { it.id == id }
    }
    rebuildHomework()
}

internal fun AppVM.updateClaimStatusInOlder(id: String, status: String) {
    olderClaimsByKey.keys.toList().forEach { k ->
        olderClaimsByKey[k] = olderClaimsByKey[k].orEmpty().map {
            if (it.id == id) it.copy(status = status) else it
        }
    }
    rebuildClaims()
}

internal fun AppVM.removePaymentFromHistory(id: String) {
    historicalPaymentsByKey.keys.toList().forEach { k ->
        historicalPaymentsByKey[k] = historicalPaymentsByKey[k].orEmpty().filterNot { it.id == id }
    }
    rebuildPayments()
}

internal fun AppVM.updateAttendanceInCaches(sid: String, date: String, present: Boolean?) {
    if (date >= _attendanceCutoff) return
    val ym = YearMonthKey.fromIso(date)?.toString()
    val recId = "${sid}_$date"
    val updatedRec = present?.let { Attendance(id = recId, studentId = sid, date = date, present = it) }
    if (ym != null) {
        val mKey = "${sid}_$ym"
        attendanceMonthCache[mKey]?.let { list ->
            val next = list.filterNot { it.id == recId } + listOfNotNull(updatedRec)
            attendanceMonthCache[mKey] = next
        }
        attendanceSummaryMonthCache[ym]?.let { list ->
            val next = list.filterNot { it.id == recId } + listOfNotNull(updatedRec)
            attendanceSummaryMonthCache[ym] = next
        }
    }
    attendanceDateCache[date]?.let { list ->
        val next = list.filterNot { it.id == recId } + listOfNotNull(updatedRec)
        attendanceDateCache[date] = next
    }
    exportOlderAttendanceCache?.let { list ->
        exportOlderAttendanceCache = list.filterNot { it.id == recId } + listOfNotNull(updatedRec)
    }
    rebuildAttendance()
}

// ---------- Teacher bounded / paginated listeners ----------

internal fun AppVM.attachTeacherAttendanceListener() {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    // Recent attendance window only (single-field inequality -> zero composite index)
    addReg(
        "attendance",
        tuitionCol(TuitionPaths.SUB_ATTENDANCE, tid)
            .whereGreaterThanOrEqualTo("date", _attendanceCutoff)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_ATTENDANCE))
                    markError("attendance", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    recentAttendanceByKey[TEACHER_KEY] = snap.documents.mapNotNull { d ->
                        d.toObject(Attendance::class.java)?.copy(id = d.id)
                    }
                    rebuildAttendance()
                    markLoaded("attendance")
                }
            }
    )
}

internal fun AppVM.attachTeacherPaymentsListener(onlyMissingHistory: Boolean = false) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    // Recent payments live listener + one-shot historical fetch (payments are immutable in rules)
    addReg(
        "payments",
        tuitionCol(TuitionPaths.SUB_PAYMENTS, tid)
            .whereGreaterThanOrEqualTo("date", _paymentsCutoff)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_PAYMENTS))
                    markError("payments", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    recentPaymentsByKey[TEACHER_KEY] = snap.documents.mapNotNull { d ->
                        d.toObject(Payment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
                    }
                    recentPaymentsSettledKeys += TEACHER_KEY
                    rebuildPayments()
                    if (TEACHER_KEY in historicalPaymentsLoadedKeys) markLoaded("payments")
                }
            }
    )
    if (!onlyMissingHistory || TEACHER_KEY !in historicalPaymentsLoadedKeys) {
        loadHistoricalPayments(TEACHER_KEY, studentId = null, expectedTotal = 1)
    }
}

internal fun AppVM.attachTeacherHomeworkListener() {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    // Homework latest page (single-field orderBy -> zero composite index)
    addReg(
        "homework",
        tuitionCol(TuitionPaths.SUB_HOMEWORK, tid)
            .orderBy("date", Query.Direction.DESCENDING)
            .limit(LIST_PAGE_SIZE)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_HOMEWORK))
                    markError("homework", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    latestHomeworkByKey[TEACHER_KEY] = snap.documents.mapNotNull { d ->
                        d.toObject(Homework::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
                    }
                    if (TEACHER_KEY !in homeworkCursors) {
                        homeworkCursors[TEACHER_KEY] = snap.documents.lastOrNull()
                        homeworkHasMoreByKey[TEACHER_KEY] = snap.documents.size.toLong() >= LIST_PAGE_SIZE
                    }
                    rebuildHomework()
                    markLoaded("homework")
                    notifyLiveHomework(latestHomeworkByKey[TEACHER_KEY].orEmpty())
                }
            }
    )
}

internal fun AppVM.attachTeacherClaimsListeners() {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    // Claims: always watch ALL pending claims live (zero composite index) + newest decided/all page
    addReg(
        "paymentClaims",
        tuitionCol(TuitionPaths.SUB_PAYMENT_CLAIMS, tid)
            .whereEqualTo("status", "PENDING")
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_PAYMENT_CLAIMS))
                    markError("paymentClaims", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    pendingClaimsLive = snap.documents.mapNotNull { d ->
                        d.toObject(PaymentClaim::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
                    }
                    rebuildClaims()
                    markLoaded("paymentClaims")
                    notifyLiveClaims(pendingClaimsLive)
                }
            }
    )
    addReg(
        "paymentClaims",
        tuitionCol(TuitionPaths.SUB_PAYMENT_CLAIMS, tid)
            .orderBy("date", Query.Direction.DESCENDING)
            .limit(LIST_PAGE_SIZE)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_PAYMENT_CLAIMS))
                    markError("paymentClaims", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    latestClaimsByKey[TEACHER_KEY] = snap.documents.mapNotNull { d ->
                        d.toObject(PaymentClaim::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
                    }
                    if (TEACHER_KEY !in claimCursors) {
                        claimCursors[TEACHER_KEY] = snap.documents.lastOrNull()
                        claimHasMoreByKey[TEACHER_KEY] = snap.documents.size.toLong() >= LIST_PAGE_SIZE
                    }
                    rebuildClaims()
                    markLoaded("paymentClaims")
                }
            }
    )
}

internal fun AppVM.attachTeacherPaginatedListeners() {
    attachTeacherAttendanceListener()
    attachTeacherPaymentsListener()
    attachTeacherHomeworkListener()
    attachTeacherClaimsListeners()
}

// ---------- Parent per-child bounded / paginated listeners ----------

internal fun AppVM.attachParentStudentDoc(sid: String, allKidsOrder: List<String>) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val total = allKidsOrder.size
    addReg(
        "students",
        tuitionCol(TuitionPaths.SUB_STUDENTS, tid).document(sid).addSnapshotListener { d, err ->
            if (token != scopeToken) return@addSnapshotListener
            if (err != null) {
                handleFirestoreError(err, OperationType.GET, TuitionPaths.docPath(tid, TuitionPaths.SUB_STUDENTS, sid))
                markError("students", err)
                return@addSnapshotListener
            }
            val item = if (d != null && d.exists()) d.toObject(Student::class.java)?.copy(id = d.id) else null
            if (item != null) studentParts[sid] = item else studentParts.remove(sid)
            students.value = allKidsOrder.mapNotNull { studentParts[it] }
            studentSettled += sid
            if (studentSettled.size >= total) {
                markLoaded("students")
                flushNotifBaselinesIfReady()
            }
        }
    )
}

internal fun AppVM.attachParentChatDoc(sid: String, allKidsOrder: List<String>) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val total = allKidsOrder.size
    val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    addReg(
        "chats",
        tuitionCol(TuitionPaths.SUB_CHATS, tid).document(sid).addSnapshotListener { d, err ->
            if (token != scopeToken) return@addSnapshotListener
            if (err != null) {
                handleFirestoreError(err, OperationType.GET, TuitionPaths.docPath(tid, TuitionPaths.SUB_CHATS, sid))
                markError("chats", err)
                return@addSnapshotListener
            }
            val item = if (d != null && d.exists()) d.toObject(Chat::class.java, behavior)?.copy(id = d.id) else null
            if (item != null) chatParts[sid] = item else chatParts.remove(sid)
            chats.value = allKidsOrder.mapNotNull { chatParts[it] }
            chatSettled += sid
            if (chatSettled.size >= total) {
                markLoaded("chats")
                notifyLiveChats(chats.value)
            }
        }
    )
}

internal fun AppVM.attachParentPresenceDoc(sid: String, allKidsOrder: List<String>) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val total = allKidsOrder.size
    val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    addReg(
        "presence",
        tuitionCol(TuitionPaths.SUB_PRESENCE, tid).document(sid).addSnapshotListener { d, err ->
            if (token != scopeToken) return@addSnapshotListener
            if (err != null) {
                handleFirestoreError(err, OperationType.GET, TuitionPaths.docPath(tid, TuitionPaths.SUB_PRESENCE, sid))
                markError("presence", err)
                return@addSnapshotListener
            }
            val item = if (d != null && d.exists()) d.toObject(Presence::class.java, behavior)?.copy(id = d.id) else null
            if (item != null) presenceParts[sid] = item else presenceParts.remove(sid)
            presence.value = allKidsOrder.mapNotNull { presenceParts[it] }
            presenceSettled += sid
            if (presenceSettled.size >= total) {
                markLoaded("presence")
                notifyLivePresence(presence.value)
            }
        }
    )
}

internal fun AppVM.attachParentAttendanceListener(sid: String, total: Int) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    addReg(
        "attendance",
        tuitionCol(TuitionPaths.SUB_ATTENDANCE, tid)
            .whereEqualTo("studentId", sid)
            .whereGreaterThanOrEqualTo("date", _attendanceCutoff)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_ATTENDANCE))
                    markError("attendance", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    recentAttendanceByKey[sid] = snap.documents.mapNotNull { d ->
                        d.toObject(Attendance::class.java)?.copy(id = d.id)
                    }
                    rebuildAttendance()
                    attendanceSettled += sid
                    if (attendanceSettled.size >= total) markLoaded("attendance")
                }
            }
    )
}

internal fun AppVM.attachParentPaymentsListener(sid: String, total: Int, onlyMissingHistory: Boolean = false) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    addReg(
        "payments",
        tuitionCol(TuitionPaths.SUB_PAYMENTS, tid)
            .whereEqualTo("studentId", sid)
            .whereGreaterThanOrEqualTo("date", _paymentsCutoff)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_PAYMENTS))
                    markError("payments", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    recentPaymentsByKey[sid] = snap.documents.mapNotNull { d ->
                        d.toObject(Payment::class.java, behavior)?.copy(id = d.id)
                    }
                    recentPaymentsSettledKeys += sid
                    rebuildPayments()
                    if (recentPaymentsSettledKeys.size >= total && historicalPaymentsLoadedKeys.size >= total) {
                        markLoaded("payments")
                    }
                    if (recentPaymentsSettledKeys.size >= total) {
                        notifyLivePayments(recentPaymentsByKey.values.flatten())
                    }
                }
            }
    )
    if (!onlyMissingHistory || sid !in historicalPaymentsLoadedKeys) {
        loadHistoricalPayments(sid, studentId = sid, expectedTotal = total)
    }
}

internal fun AppVM.attachParentHomeworkListener(sid: String, total: Int) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    addReg(
        "homework",
        tuitionCol(TuitionPaths.SUB_HOMEWORK, tid)
            .whereEqualTo("studentId", sid)
            .orderBy("date", Query.Direction.DESCENDING)
            .limit(LIST_PAGE_SIZE)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_HOMEWORK))
                    markError("homework", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    latestHomeworkByKey[sid] = snap.documents.mapNotNull { d ->
                        d.toObject(Homework::class.java, behavior)?.copy(id = d.id)
                    }
                    if (sid !in homeworkCursors) {
                        homeworkCursors[sid] = snap.documents.lastOrNull()
                        homeworkHasMoreByKey[sid] = snap.documents.size.toLong() >= LIST_PAGE_SIZE
                    }
                    rebuildHomework()
                    homeworkSettled += sid
                    if (homeworkSettled.size >= total) {
                        markLoaded("homework")
                        notifyLiveHomework(latestHomeworkByKey.values.flatten())
                    }
                }
            }
    )
}

internal fun AppVM.attachParentClaimsListener(sid: String, total: Int) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    addReg(
        "paymentClaims",
        tuitionCol(TuitionPaths.SUB_PAYMENT_CLAIMS, tid)
            .whereEqualTo("studentId", sid)
            .orderBy("date", Query.Direction.DESCENDING)
            .limit(LIST_PAGE_SIZE)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_PAYMENT_CLAIMS))
                    markError("paymentClaims", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    latestClaimsByKey[sid] = snap.documents.mapNotNull { d ->
                        d.toObject(PaymentClaim::class.java, behavior)?.copy(id = d.id)
                    }
                    if (sid !in claimCursors) {
                        claimCursors[sid] = snap.documents.lastOrNull()
                        claimHasMoreByKey[sid] = snap.documents.size.toLong() >= LIST_PAGE_SIZE
                    }
                    rebuildClaims()
                    claimsSettled += sid
                    if (claimsSettled.size >= total) {
                        markLoaded("paymentClaims")
                        notifyLiveClaims(latestClaimsByKey.values.flatten())
                    }
                }
            }
    )
}

internal fun AppVM.attachParentProgressListener(sid: String, total: Int) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    // Single-field query -> zero composite index needed.
    addReg(
        "progress",
        tuitionCol(TuitionPaths.SUB_PROGRESS, tid)
            .whereEqualTo("studentId", sid)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_PROGRESS))
                    markError("progress", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    progressByKey[sid] = snap.documents.mapNotNull { d ->
                        d.toObject(ProgressRecord::class.java, behavior)?.copy(id = d.id)
                    }
                    rebuildProgress()
                    progressSettled += sid
                    if (progressSettled.size >= total) {
                        markLoaded("progress")
                        notifyLiveProgress(progress.value)
                    }
                }
            }
    )
}

internal fun AppVM.attachSingleChildListeners(sid: String, allKidsOrder: List<String>) {
    val total = allKidsOrder.size
    attachParentStudentDoc(sid, allKidsOrder)
    attachParentChatDoc(sid, allKidsOrder)
    attachParentPresenceDoc(sid, allKidsOrder)
    attachParentAttendanceListener(sid, total)
    attachParentPaymentsListener(sid, total)
    attachParentHomeworkListener(sid, total)
    attachParentClaimsListener(sid, total)
    attachParentProgressListener(sid, total)
}

internal fun AppVM.retryParentSection(section: String, allKidsOrder: List<String>) {
    val total = allKidsOrder.size
    when (section) {
        "students" -> {
            studentSettled.clear()
            allKidsOrder.forEach { attachParentStudentDoc(it, allKidsOrder) }
        }
        "chats" -> {
            chatSettled.clear()
            allKidsOrder.forEach { attachParentChatDoc(it, allKidsOrder) }
        }
        "presence" -> {
            presenceSettled.clear()
            allKidsOrder.forEach { attachParentPresenceDoc(it, allKidsOrder) }
        }
        "attendance" -> {
            attendanceSettled.clear()
            allKidsOrder.forEach { attachParentAttendanceListener(it, total) }
        }
        "payments" -> {
            recentPaymentsSettledKeys.clear()
            allKidsOrder.forEach { attachParentPaymentsListener(it, total, onlyMissingHistory = true) }
        }
        "homework" -> {
            homeworkSettled.clear()
            allKidsOrder.forEach { attachParentHomeworkListener(it, total) }
        }
        "paymentClaims" -> {
            claimsSettled.clear()
            allKidsOrder.forEach { attachParentClaimsListener(it, total) }
        }
        "progress" -> {
            progressSettled.clear()
            allKidsOrder.forEach { attachParentProgressListener(it, total) }
        }
    }
}

// ---------- Announcements paginated listener + loader ----------

internal fun AppVM.attachAnnouncementsListener() {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    addReg(
        "announcements",
        tuitionCol(TuitionPaths.SUB_ANNOUNCEMENTS, tid)
            .orderBy("date", Query.Direction.DESCENDING)
            .limit(LIST_PAGE_SIZE)
            .addSnapshotListener { snap, err ->
                if (token != scopeToken) return@addSnapshotListener
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_ANNOUNCEMENTS))
                    markError("announcements", err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    latestAnnouncements = snap.documents.mapNotNull { d ->
                        d.toObject(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
                    }
                    if (oldestAnnouncementDoc == null) {
                        oldestAnnouncementDoc = snap.documents.lastOrNull()
                        hasMoreAnnouncements.value = snap.documents.size.toLong() >= LIST_PAGE_SIZE
                    }
                    rebuildAnnouncements()
                    markLoaded("announcements")
                    notifyLiveAnnouncements(latestAnnouncements)
                }
            }
    )
}

fun AppVM.loadMoreAnnouncements() {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val cursor = oldestAnnouncementDoc ?: return
    if (loadingMoreAnnouncements.value || !hasMoreAnnouncements.value) return
    loadingMoreAnnouncements.value = true
    viewModelScope.launch {
        try {
            val snap = tuitionCol(TuitionPaths.SUB_ANNOUNCEMENTS, tid)
                .orderBy("date", Query.Direction.DESCENDING)
                .startAfter(cursor)
                .limit(LIST_PAGE_SIZE)
                .get()
                .await()
            if (token != scopeToken) return@launch
            val page = snap.documents.mapNotNull { d ->
                d.toObject(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
            }
            olderAnnouncements = olderAnnouncements + page
            oldestAnnouncementDoc = snap.documents.lastOrNull() ?: oldestAnnouncementDoc
            hasMoreAnnouncements.value = snap.documents.size.toLong() >= LIST_PAGE_SIZE
            rebuildAnnouncements()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_ANNOUNCEMENTS))
            message = friendlyErr(e, R.string.err_load_older_announcements)
        } finally {
            if (token == scopeToken) loadingMoreAnnouncements.value = false
        }
    }
}

// ---------- Homework pagination loader ----------

fun AppVM.loadMoreHomework() {
    val u = user ?: return
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    if (loadingMoreHomework.value || !hasMoreHomework.value) return
    loadingMoreHomework.value = true
    viewModelScope.launch {
        try {
            val keys = if (u.role == "TEACHER") listOf(TEACHER_KEY) else u.children()
            val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            for (key in keys) {
                if (token != scopeToken) return@launch
                if (homeworkHasMoreByKey[key] != true) continue
                val cursor = homeworkCursors[key] ?: continue
                var q: Query = tuitionCol(TuitionPaths.SUB_HOMEWORK, tid)
                if (key != TEACHER_KEY) q = q.whereEqualTo("studentId", key)
                val snap = q.orderBy("date", Query.Direction.DESCENDING)
                    .startAfter(cursor)
                    .limit(LIST_PAGE_SIZE)
                    .get()
                    .await()
                if (token != scopeToken) return@launch
                val page = snap.documents.mapNotNull { d -> d.toObject(Homework::class.java, behavior)?.copy(id = d.id) }
                olderHomeworkByKey[key] = olderHomeworkByKey[key].orEmpty() + page
                homeworkCursors[key] = snap.documents.lastOrNull() ?: cursor
                homeworkHasMoreByKey[key] = snap.documents.size.toLong() >= LIST_PAGE_SIZE
            }
            rebuildHomework()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_HOMEWORK))
            message = friendlyErr(e, R.string.err_load_older_homework)
        } finally {
            if (token == scopeToken) loadingMoreHomework.value = false
        }
    }
}

// ---------- Payment claims pagination loader ----------

fun AppVM.loadMoreClaims() {
    val u = user ?: return
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    if (loadingMoreClaims.value || !hasMoreClaims.value) return
    loadingMoreClaims.value = true
    viewModelScope.launch {
        try {
            val keys = if (u.role == "TEACHER") listOf(TEACHER_KEY) else u.children()
            val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            for (key in keys) {
                if (token != scopeToken) return@launch
                if (claimHasMoreByKey[key] != true) continue
                val cursor = claimCursors[key] ?: continue
                var q: Query = tuitionCol(TuitionPaths.SUB_PAYMENT_CLAIMS, tid)
                if (key != TEACHER_KEY) q = q.whereEqualTo("studentId", key)
                val snap = q.orderBy("date", Query.Direction.DESCENDING)
                    .startAfter(cursor)
                    .limit(LIST_PAGE_SIZE)
                    .get()
                    .await()
                if (token != scopeToken) return@launch
                val page = snap.documents.mapNotNull { d -> d.toObject(PaymentClaim::class.java, behavior)?.copy(id = d.id) }
                olderClaimsByKey[key] = olderClaimsByKey[key].orEmpty() + page
                claimCursors[key] = snap.documents.lastOrNull() ?: cursor
                claimHasMoreByKey[key] = snap.documents.size.toLong() >= LIST_PAGE_SIZE
            }
            rebuildClaims()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_PAYMENT_CLAIMS))
            message = friendlyErr(e, R.string.err_load_older_claims)
        } finally {
            if (token == scopeToken) loadingMoreClaims.value = false
        }
    }
}

// ---------- One-shot historical payments (keeps fee totals 100% accurate without permanent listener) ----------

private fun AppVM.loadHistoricalPayments(key: String, studentId: String?, expectedTotal: Int) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    viewModelScope.launch {
        try {
            var q: Query = tuitionCol(TuitionPaths.SUB_PAYMENTS, tid)
            if (studentId != null) q = q.whereEqualTo("studentId", studentId)
            val snap = q.whereLessThan("date", _paymentsCutoff).get().await()
            if (token != scopeToken) return@launch
            historicalPaymentsByKey[key] = snap.documents.mapNotNull { d ->
                d.toObject(Payment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
            }
            historicalPaymentsLoadedKeys += key
            rebuildPayments()
            if (recentPaymentsSettledKeys.size >= expectedTotal && historicalPaymentsLoadedKeys.size >= expectedTotal) {
                markLoaded("payments")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_PAYMENTS))
            markError("payments", e)
        }
    }
}

// ---------- On-demand cached attendance fetchers ----------

fun AppVM.loadAttendanceMonth(studentId: String, month: YearMonthKey) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val start = month.isoDay(1)
    val end = month.isoDay(month.lengthOfMonth())
    val queryEnd = attendanceHistoryQueryEnd(start, end, _attendanceCutoff) ?: return
    val cacheKey = "${studentId}_$month"
    if (cacheKey in attendanceMonthCache) return
    loadingAttendanceHistory.value = true
    attendanceHistoryError.value = null
    viewModelScope.launch {
        try {
            val snap = tuitionCol(TuitionPaths.SUB_ATTENDANCE, tid)
                .whereEqualTo("studentId", studentId)
                .whereGreaterThanOrEqualTo("date", start)
                .whereLessThanOrEqualTo("date", queryEnd)
                .get()
                .await()
            if (token != scopeToken) return@launch
            attendanceMonthCache[cacheKey] = snap.documents.mapNotNull { d ->
                d.toObject(Attendance::class.java)?.copy(id = d.id)
            }
            rebuildAttendance()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_ATTENDANCE))
            attendanceHistoryError.value = friendlyErr(e, R.string.err_load_attendance_month, month.fullMonthName())
        } finally {
            if (token == scopeToken) loadingAttendanceHistory.value = false
        }
    }
}

fun AppVM.loadAttendanceDate(date: String) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    if (date >= _attendanceCutoff || date in attendanceDateCache) return
    loadingAttendanceHistory.value = true
    attendanceHistoryError.value = null
    viewModelScope.launch {
        try {
            val snap = tuitionCol(TuitionPaths.SUB_ATTENDANCE, tid)
                .whereEqualTo("date", date)
                .get()
                .await()
            if (token != scopeToken) return@launch
            attendanceDateCache[date] = snap.documents.mapNotNull { d ->
                d.toObject(Attendance::class.java)?.copy(id = d.id)
            }
            rebuildAttendance()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_ATTENDANCE))
            attendanceHistoryError.value = friendlyErr(e, R.string.err_load_attendance_date, date)
        } finally {
            if (token == scopeToken) loadingAttendanceHistory.value = false
        }
    }
}

fun AppVM.loadAttendanceForAllStudentsMonth(month: YearMonthKey) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    val start = month.isoDay(1)
    val end = month.isoDay(month.lengthOfMonth())
    val queryEnd = attendanceHistoryQueryEnd(start, end, _attendanceCutoff) ?: return
    val cacheKey = month.toString()
    if (cacheKey in attendanceSummaryMonthCache) return
    loadingSummaryAttendance.value = true
    summaryAttendanceError.value = null
    viewModelScope.launch {
        try {
            val snap = tuitionCol(TuitionPaths.SUB_ATTENDANCE, tid)
                .whereGreaterThanOrEqualTo("date", start)
                .whereLessThanOrEqualTo("date", queryEnd)
                .get()
                .await()
            if (token != scopeToken) return@launch
            attendanceSummaryMonthCache[cacheKey] = snap.documents.mapNotNull { d ->
                d.toObject(Attendance::class.java)?.copy(id = d.id)
            }
            rebuildAttendance()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_ATTENDANCE))
            summaryAttendanceError.value = friendlyErr(e, R.string.err_load_attendance_month, month.fullMonthName())
        } finally {
            if (token == scopeToken) loadingSummaryAttendance.value = false
        }
    }
}

fun AppVM.loadAllAttendanceForExport(onResult: (List<Attendance>) -> Unit) {
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken
    if (loadingExportAttendance.value) return
    loadingExportAttendance.value = true
    viewModelScope.launch {
        try {
            val reuseRecent = shouldReuseRecentForExport(
                recentLoaded = "attendance" in loadedSections.value,
                hasRecentSnapshot = TEACHER_KEY in recentAttendanceByKey
            )
            val all = if (reuseRecent) {
                val older = exportOlderAttendanceCache ?: tuitionCol(TuitionPaths.SUB_ATTENDANCE, tid)
                    .whereLessThan("date", _attendanceCutoff)
                    .get()
                    .await()
                    .documents
                    .mapNotNull { d -> d.toObject(Attendance::class.java)?.copy(id = d.id) }
                    .also { if (token == scopeToken) exportOlderAttendanceCache = it }
                mergeAttendanceRecords(recentAttendanceByKey[TEACHER_KEY].orEmpty(), older)
            } else {
                val snap = tuitionCol(TuitionPaths.SUB_ATTENDANCE, tid).get().await()
                if (token != scopeToken) return@launch
                val fetched = snap.documents.mapNotNull { d ->
                    d.toObject(Attendance::class.java)?.copy(id = d.id)
                }
                exportOlderAttendanceCache = fetched.filter { it.date < _attendanceCutoff }
                fetched
            }
            if (token != scopeToken) return@launch
            onResult(all)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != scopeToken) return@launch
            handleFirestoreError(e, OperationType.LIST, TuitionPaths.subPath(tid, TuitionPaths.SUB_ATTENDANCE))
            message = friendlyErr(e, R.string.err_load_export_attendance)
        } finally {
            if (token == scopeToken) loadingExportAttendance.value = false
        }
    }
}
