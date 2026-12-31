package com.example

import android.app.Application

/**
 * Live-snapshot notification integration backed by [NotificationStore] so alerts shown
 * while the app is open are never repeated by the background [NotificationWorker] (and vice versa).
 */
internal fun AppVM.processLiveAlerts(section: String, items: List<AlertItem>) {
    val uid = auth.currentUser?.uid ?: return
    val scopeKey = notifScopeKey(uid)
    if (section != "students" && "students" !in loadedSections.value && user?.let { it.role == "TEACHER" || it.children().isNotEmpty() } == true) {
        return
    }
    val app = getApplication<Application>()
    val nowMs = System.currentTimeMillis()
    if (section !in notifBaselineSections) {
        notifBaselineSections += section
        NotificationStore.ensureInitialized(app, scopeKey, nowMs)
        NotificationStore.recordSeen(app, scopeKey, items.map { it.key })
        return
    }
    val fresh = NotificationStore.filterNewAndMarkSeen(app, scopeKey, items, advanceToMs = nowMs)
    if (fresh.isNotEmpty()) {
        Notifs.show(app, fresh.map { it.title to it.body }, localizedContext())
    }
}

internal fun AppVM.flushNotifBaselinesIfReady() {
    if ("students" !in loadedSections.value) return
    val loaded = loadedSections.value
    if ("chats" in loaded && "chats" !in notifBaselineSections) notifyLiveChats(chats.value)
    if ("presence" in loaded && "presence" !in notifBaselineSections) notifyLivePresence(presence.value)
    if ("homework" in loaded && "homework" !in notifBaselineSections) notifyLiveHomework(homework.value)
    if ("paymentClaims" in loaded && "paymentClaims" !in notifBaselineSections) notifyLiveClaims(claims.value)
    val childCount = user?.children()?.size ?: 0
    if (user?.role == "PARENT" && childCount > 0 && recentPaymentsSettledKeys.size >= childCount && "payments" !in notifBaselineSections) {
        notifyLivePayments(recentPaymentsByKey.values.flatten())
    }
    if ("announcements" in loaded && "announcements" !in notifBaselineSections) notifyLiveAnnouncements(announcements.value)
    if (user?.role == "PARENT" && "progress" in loaded && "progress" !in notifBaselineSections) notifyLiveProgress(progress.value)
}

internal fun AppVM.recordActiveThreadChatSeen(chats: List<Chat>, threadId: String?) {
    if (threadId == null) return
    val uid = auth.currentUser?.uid ?: return
    val chat = chats.find { it.id == threadId } ?: return
    val lastMs = chat.lastAt?.toDate()?.time ?: return
    NotificationStore.recordSeen(
        getApplication(),
        notifScopeKey(uid),
        listOf(NotificationLogic.chatKey(chat.id, lastMs))
    )
}

internal fun AppVM.notifyLiveChats(list: List<Chat>) {
    val u = user ?: return
    recordActiveThreadChatSeen(list, activeThreadId)
    val text = AndroidAlertText(localizedContext())
    val names = students.value.associate { it.id to it.name }
    val items = if (u.role == "TEACHER") {
        NotificationLogic.evaluateTeacherChatAlerts(list, names, text, activeThreadId = activeThreadId)
    } else {
        NotificationLogic.evaluateParentChatAlerts(list, u.children().toSet(), names, text, activeThreadId = activeThreadId)
    }
    processLiveAlerts("chats", items)
}

internal fun AppVM.notifyLivePresence(list: List<Presence>) {
    val u = user ?: return
    if (u.role != "PARENT") return
    val text = AndroidAlertText(localizedContext())
    val linked = students.value.filter { it.id in u.children() }.associateBy { it.id }
    val items = NotificationLogic.evaluateParentPresenceAlerts(list, linked, text)
    processLiveAlerts("presence", items)
}

internal fun AppVM.notifyLiveHomework(list: List<Homework>) {
    val u = user ?: return
    val text = AndroidAlertText(localizedContext())
    val names = students.value.associate { it.id to it.name }
    val items = if (u.role == "TEACHER") {
        NotificationLogic.evaluateTeacherHomeworkAlerts(list, names, text)
    } else {
        NotificationLogic.evaluateParentHomeworkAlerts(list, u.children().toSet(), names, text)
    }
    processLiveAlerts("homework", items)
}

internal fun AppVM.notifyLiveClaims(list: List<PaymentClaim>) {
    val u = user ?: return
    val text = AndroidAlertText(localizedContext())
    val names = students.value.associate { it.id to it.name }
    val items = if (u.role == "TEACHER") {
        NotificationLogic.evaluateTeacherClaimAlerts(list, names, text)
    } else {
        NotificationLogic.evaluateParentRejectedClaimAlerts(list, u.children().toSet(), names, text)
    }
    processLiveAlerts("paymentClaims", items)
}

internal fun AppVM.notifyLivePayments(list: List<Payment>) {
    val u = user ?: return
    if (u.role != "PARENT") return
    val text = AndroidAlertText(localizedContext())
    val names = students.value.associate { it.id to it.name }
    val items = NotificationLogic.evaluateParentPaymentAlerts(list, u.children().toSet(), names, text)
    processLiveAlerts("payments", items)
}

internal fun AppVM.notifyLiveAnnouncements(list: List<Announcement>) {
    val u = user ?: return
    if (u.role != "PARENT") return
    val text = AndroidAlertText(localizedContext())
    val linked = students.value.filter { it.id in u.children() }
    val items = NotificationLogic.evaluateParentAnnouncementAlerts(list, linked, text)
    processLiveAlerts("announcements", items)
}

internal fun AppVM.notifyLiveProgress(list: List<ProgressRecord>) {
    val u = user ?: return
    if (u.role != "PARENT") return
    val text = AndroidAlertText(localizedContext())
    val names = students.value.associate { it.id to it.name }
    val items = NotificationLogic.evaluateParentProgressAlerts(list, u.children().toSet(), names, text)
    processLiveAlerts("progress", items)
}
