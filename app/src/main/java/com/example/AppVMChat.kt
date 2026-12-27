package com.example

import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.friendlyFirestoreMessage
import com.example.data.handleFirestoreError
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

// ---------- Messages (teacher <-> parent/student, one chat per child) ----------

private fun AppVM.rebuildThread() {
    thread.value = (olderMessages + latestMessages)
        .distinctBy { it.id }
        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
}

fun AppVM.openThread(studentId: String) {
    threadReg?.remove()
    activeThreadId = studentId
    recordActiveThreadChatSeen(chats.value, studentId)
    latestMessages = emptyList()
    olderMessages = emptyList()
    oldestMessageDoc = null
    hasMoreMessages.value = false
    loadingMoreMessages.value = false
    thread.value = emptyList()
    threadLoading.value = true
    threadError.value = null

    val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    threadReg = db.collection("messages")
        .whereEqualTo("studentId", studentId)
        .orderBy("createdAt", Query.Direction.DESCENDING)
        .limit(MESSAGE_PAGE_SIZE)
        .addSnapshotListener { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.LIST, "messages")
                threadError.value = friendlyErr(err, R.string.err_load_messages)
                threadLoading.value = false
                return@addSnapshotListener
            }
            if (snap != null) {
                latestMessages = snap.documents.mapNotNull { d ->
                    d.toObject(ChatMessage::class.java, behavior)?.copy(id = d.id)
                }
                if (oldestMessageDoc == null) {
                    oldestMessageDoc = snap.documents.lastOrNull()
                    hasMoreMessages.value = snap.documents.size.toLong() >= MESSAGE_PAGE_SIZE
                }
                rebuildThread()
                threadError.value = null
                threadLoading.value = false
            }
        }
}

fun AppVM.loadOlderMessages() {
    val sid = activeThreadId ?: return
    val cursor = oldestMessageDoc ?: return
    if (loadingMoreMessages.value || !hasMoreMessages.value) return
    loadingMoreMessages.value = true
    val behavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    viewModelScope.launch {
        try {
            val snap = db.collection("messages")
                .whereEqualTo("studentId", sid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .startAfter(cursor)
                .limit(MESSAGE_PAGE_SIZE)
                .get()
                .await()
            if (activeThreadId != sid) return@launch
            val page = snap.documents.mapNotNull { d ->
                d.toObject(ChatMessage::class.java, behavior)?.copy(id = d.id)
            }
            olderMessages = olderMessages + page
            oldestMessageDoc = snap.documents.lastOrNull() ?: oldestMessageDoc
            hasMoreMessages.value = snap.documents.size.toLong() >= MESSAGE_PAGE_SIZE
            rebuildThread()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "messages")
            threadError.value = friendlyErr(e, R.string.err_load_earlier_messages)
        } finally {
            loadingMoreMessages.value = false
        }
    }
}

fun AppVM.closeThread() {
    threadReg?.remove()
    threadReg = null
    activeThreadId = null
    latestMessages = emptyList()
    olderMessages = emptyList()
    oldestMessageDoc = null
    hasMoreMessages.value = false
    loadingMoreMessages.value = false
    thread.value = emptyList()
    threadLoading.value = false
    threadError.value = null
}

fun AppVM.sendMessage(studentId: String, text: String) = io("messages", OperationType.CREATE) {
    val u = user ?: return@io
    val t = text.trim()
    if (t.isEmpty()) return@io
    val b = db.batch()
    b.set(
        db.collection("messages").document(),
        mapOf(
            "studentId" to studentId,
            "text" to t,
            "senderRole" to u.role,
            "senderName" to u.name,
            "createdAt" to FieldValue.serverTimestamp()
        )
    )
    b.set(
        db.collection("chats").document(studentId),
        mapOf(
            "lastText" to t.take(80),
            "lastAt" to FieldValue.serverTimestamp(),
            "lastSenderRole" to u.role,
            "lastSenderName" to u.name
        ),
        SetOptions.merge()
    )
    b.commit().await()
}

fun AppVM.markRead(studentId: String) = io("chats/$studentId", OperationType.UPDATE) {
    val field = if (user?.role == "TEACHER") "teacherReadAt" else "parentReadAt"
    db.collection("chats").document(studentId)
        .set(mapOf(field to FieldValue.serverTimestamp()), SetOptions.merge()).await()
}
