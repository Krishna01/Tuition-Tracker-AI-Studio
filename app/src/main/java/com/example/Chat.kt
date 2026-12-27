package com.example

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatTime(t: Timestamp): String =
    SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(t.toDate())

fun Chat.unreadFor(role: String): Boolean {
    val last = lastAt?.toDate()?.time ?: return false
    if (lastSenderRole == role) return false
    val seen = (if (role == "TEACHER") teacherReadAt else parentReadAt)?.toDate()?.time ?: 0L
    return last > seen
}

@Composable
fun ChatScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
    val picks = teacher || user.allKids
    val students by vm.students.collectAsState()
    val chats by vm.chats.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    val sid = if (picks) openId else user.studentId

    DisposableEffect(sid) {
        if (sid != null) vm.openThread(sid)
        onDispose { vm.closeThread() }
    }
    BackHandler(picks && openId != null) { openId = null }
    val openName = if (picks) students.find { it.id == openId }?.name else null
    LaunchedEffect(openName) { vm.chatTitle = openName }
    DisposableEffect(Unit) { onDispose { vm.chatTitle = null } }
    var lastReset by rememberSaveable { mutableStateOf(vm.chatReset) }
    LaunchedEffect(vm.chatReset) {
        if (vm.chatReset != lastReset) {
            openId = null
            lastReset = vm.chatReset
        }
    }

    if (sid == null) {
        if (!picks) {
            Text("No student linked to this account.", Modifier.padding(16.dp))
            return
        }
        val sorted = students.filter { it.name.contains(q, ignoreCase = true) }
            .sortedByDescending { s -> chats.find { it.id == s.id }?.lastAt?.toDate()?.time ?: 0L }
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                q, { q = it }, label = { Text("Search students") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 0.dp)
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (students.isEmpty()) item { Text("No students yet.") }
                items(sorted, key = { it.id }) { s ->
                    val c = chats.find { it.id == s.id }
                    val unread = c != null && c.unreadFor(user.role)
                    val preview = if (c == null || c.lastText.isBlank()) "No messages yet"
                    else (if (c.lastSenderRole == user.role) "You: " else "") + c.lastText
                    Card(Modifier.fillMaxWidth().clickable { openId = s.id }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(s.name, 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                Text(preview, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                                c?.lastAt?.let { Text(formatTime(it), style = MaterialTheme.typography.labelSmall) }
                            }
                            if (unread) Box(Modifier.size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        }
                    }
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            if (!teacher && user.children().size > 1) Box(Modifier.padding(16.dp, 8.dp)) { ChildPicker(vm, user, students) }
            Box(Modifier.weight(1f)) { ChatThread(vm, user, sid) }
        }
    }
}

@Composable
private fun ChatThread(vm: AppVM, user: User, sid: String) {
    val students by vm.students.collectAsState()
    val studentName = students.find { it.id == sid }?.name ?: "My child"
    val msgs by vm.thread.collectAsState()
    var text by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(msgs.size) {
        if (msgs.isNotEmpty()) listState.animateScrollToItem(msgs.size - 1)
        vm.markRead(sid)
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (msgs.isEmpty()) item {
                Text(if (user.role == "TEACHER") "No messages yet." else "No messages yet. Say hello to your teacher.")
            }
            items(msgs, key = { it.id }) { m ->
                val mine = m.senderRole == user.role
                Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(
                        Modifier.widthIn(max = 290.dp)
                            .background(
                                if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                RoundedCornerShape(16.dp)
                            ).padding(10.dp)
                    ) {
                        if (!mine) Text(m.senderName, style = MaterialTheme.typography.labelMedium)
                        Text(m.text)
                        m.createdAt?.let { Text(formatTime(it), style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().imePadding()) {
            if (user.role == "PARENT") {
                Row(Modifier.padding(horizontal = 8.dp)) {
                    AssistChip(
                        onClick = {
                            val day = SimpleDateFormat("d MMM", Locale.getDefault()).format(Date())
                            vm.sendMessage(sid, "$studentName will be on leave today ($day).")
                        },
                        label = { Text("🏖 On leave today") }
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, label = { Text("Message") }, modifier = Modifier.weight(1f), maxLines = 4)
                Spacer(Modifier.width(8.dp))
                Button(onClick = { vm.sendMessage(sid, text); text = "" }, enabled = text.isNotBlank()) { Text("Send") }
            }
        }
    }
}
