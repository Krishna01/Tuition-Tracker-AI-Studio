package com.example

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextField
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
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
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
    var lastReset by rememberSaveable { mutableIntStateOf(vm.chatReset) }
    LaunchedEffect(vm.chatReset) {
        if (vm.chatReset != lastReset) {
            openId = null
            lastReset = vm.chatReset
        }
    }

    val loading = vm.isLoading(loaded, errors, "students", "chats")
    val err = vm.errorFor(errors, "students", "chats")

    if (sid == null) {
        when {
            !picks && loading -> { LoadingView(stringResource(R.string.chat_loading_conversation)); return }
            !picks && err != null -> { ErrorView(err, onRetry = { vm.retrySync() }); return }
            !picks -> {
                EmptyView(
                    icon = Icons.Outlined.PersonOff,
                    title = stringResource(R.string.dash_no_student_linked),
                    subtitle = stringResource(R.string.chat_no_student_sub)
                )
                return
            }
            loading && students.isEmpty() -> { LoadingView(stringResource(R.string.chat_loading_messages)); return }
            err != null && students.isEmpty() -> { ErrorView(err, onRetry = { vm.retrySync() }); return }
        }
        val sorted = students.filter { it.name.contains(q, ignoreCase = true) }
            .sortedByDescending { s -> chats.find { it.id == s.id }?.lastAt?.toDate()?.time ?: 0L }
        val unreadDesc = stringResource(R.string.chat_unread_desc)
        Column(Modifier.fillMaxSize()) {
            if (err != null) {
                ErrorBanner(err, onRetry = { vm.retrySync() }, modifier = Modifier.padding(AppSpacing.lg, AppSpacing.md, AppSpacing.lg, 0.dp))
            }
            AppTextField(
                value = q,
                onValueChange = { q = it },
                label = stringResource(R.string.students_search),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.padding(AppSpacing.lg, AppSpacing.lg, AppSpacing.lg, 0.dp)
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                if (students.isEmpty()) {
                    item {
                        EmptyView(
                            icon = Icons.Outlined.Group,
                            title = stringResource(R.string.chat_empty_students_title),
                            subtitle = stringResource(R.string.chat_empty_students_sub)
                        )
                    }
                } else if (sorted.isEmpty()) {
                    item {
                        EmptyView(
                            icon = Icons.Outlined.SearchOff,
                            title = stringResource(R.string.chat_no_match_title),
                            subtitle = stringResource(R.string.chat_no_match_sub),
                            actionLabel = stringResource(R.string.chat_clear_search),
                            onAction = { q = "" }
                        )
                    }
                }
                items(sorted, key = { it.id }) { s ->
                    val c = chats.find { it.id == s.id }
                    val unread = c != null && c.unreadFor(user.role)
                    val preview = if (c == null || c.lastText.isBlank()) {
                        stringResource(R.string.chat_no_messages_yet)
                    } else if (c.lastSenderRole == user.role) {
                        stringResource(R.string.chat_you_prefix, c.lastText)
                    } else {
                        c.lastText
                    }
                    AppCard(
                        onClick = { openId = s.id },
                        onClickLabel = stringResource(R.string.chat_open_action, s.name),
                        contentPadding = PaddingValues(AppSpacing.md)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(s.name, 48.dp)
                            Spacer(Modifier.width(AppSpacing.md))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                Text(preview, maxLines = 1, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                c?.lastAt?.let { Text(formatTime(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            if (unread) {
                                Box(
                                    Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .semantics { contentDescription = unreadDesc }
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            if (!teacher && user.children().size > 1) Box(Modifier.padding(AppSpacing.lg, AppSpacing.sm)) { ChildPicker(vm, user, students) }
            Box(Modifier.weight(1f)) { ChatThread(vm, user, sid) }
        }
    }
}

@Composable
private fun ChatThread(vm: AppVM, user: User, sid: String) {
    val students by vm.students.collectAsState()
    val chats by vm.chats.collectAsState()
    val fallbackChild = stringResource(R.string.chat_my_child)
    val studentName = students.find { it.id == sid }?.name ?: fallbackChild
    val msgs by vm.thread.collectAsState()
    val threadLoading by vm.threadLoading.collectAsState()
    val threadErr by vm.threadError.collectAsState()
    val hasMore by vm.hasMoreMessages.collectAsState()
    val loadingMore by vm.loadingMoreMessages.collectAsState()
    val isUnread = chats.find { it.id == sid }?.unreadFor(user.role) == true
    val lastMsgId = msgs.lastOrNull()?.id
    var text by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Scroll to bottom only when a new latest message arrives (not when prepending earlier history)
    LaunchedEffect(lastMsgId) {
        if (lastMsgId != null && msgs.isNotEmpty()) {
            val targetIndex = (if (hasMore) 1 else 0) + msgs.size - 1
            listState.animateScrollToItem(targetIndex)
        }
    }

    // Write read receipt only when the other party actually has an unread message
    LaunchedEffect(sid, isUnread, threadLoading, threadErr) {
        if (isUnread && !threadLoading && threadErr == null) {
            vm.markRead(sid)
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (threadErr != null && msgs.isNotEmpty()) {
            ErrorBanner(threadErr.orEmpty(), onRetry = { vm.openThread(sid) }, modifier = Modifier.padding(AppSpacing.md))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                threadLoading && msgs.isEmpty() -> LoadingView(stringResource(R.string.chat_loading_conversation))
                threadErr != null && msgs.isEmpty() -> ErrorView(threadErr.orEmpty(), onRetry = { vm.openThread(sid) })
                msgs.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyView(
                        icon = Icons.AutoMirrored.Outlined.Chat,
                        title = stringResource(R.string.chat_no_messages_yet),
                        subtitle = stringResource(if (user.role == "TEACHER") R.string.chat_empty_teacher_sub else R.string.chat_empty_parent_sub)
                    )
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(AppSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                ) {
                    if (hasMore) {
                        item(key = "load_earlier_messages") {
                            LoadMoreButton(
                                label = stringResource(R.string.chat_load_earlier),
                                loading = loadingMore,
                                onClick = { vm.loadOlderMessages() }
                            )
                        }
                    }
                    items(msgs, key = { it.id }) { m ->
                        val mine = m.senderRole == user.role
                        Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                            Column(
                                Modifier.widthIn(max = 290.dp)
                                    .background(
                                        if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                        AppShapes.card
                                    ).padding(AppSpacing.md)
                            ) {
                                if (!mine) {
                                    Text(
                                        m.senderName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    m.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                                m.createdAt?.let {
                                    Text(
                                        formatTime(it),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().imePadding()) {
            if (user.role == "PARENT") {
                val day = remember { SimpleDateFormat("d MMM", Locale.getDefault()).format(Date()) }
                val leaveText = stringResource(R.string.chat_leave_template, studentName, day)
                Row(Modifier.padding(horizontal = AppSpacing.sm)) {
                    AssistChip(
                        onClick = { vm.sendMessage(sid, leaveText) },
                        shape = AppShapes.chip,
                        leadingIcon = { Icon(Icons.Outlined.BeachAccess, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text(stringResource(R.string.chat_on_leave_today)) },
                        modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                AppTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = stringResource(R.string.chat_message_label),
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(AppSpacing.sm))
                FilledIconButton(
                    onClick = { vm.sendMessage(sid, text); text = "" },
                    enabled = text.isNotBlank()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chat_send_desc))
                }
            }
        }
    }
}
