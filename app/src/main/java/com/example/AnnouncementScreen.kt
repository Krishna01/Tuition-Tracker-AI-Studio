package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
fun AnnouncementScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
    val all by vm.announcements.collectAsState()
    val hasMore by vm.hasMoreAnnouncements.collectAsState()
    val loadingMore by vm.loadingMoreAnnouncements.collectAsState()
    val students by vm.students.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    val mine = students.filter { it.id in user.kidIds() }
    val list = if (teacher) all else all.filter { a -> a.audience == "ALL" || mine.any { a.visibleTo(it) } }
    var show by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Announcement?>(null) }
    val ctx = LocalContext.current

    val loading = vm.isLoading(loaded, errors, "announcements", "students")
    val err = vm.errorFor(errors, "announcements", "students")

    Box(Modifier.fillMaxSize()) {
        when {
            loading && all.isEmpty() -> LoadingView(stringResource(R.string.ann_loading))
            err != null && all.isEmpty() -> ErrorView(err, onRetry = { vm.retrySync() })
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (err != null) item { ErrorBanner(err, onRetry = { vm.retrySync() }) }
                if (list.isEmpty()) item {
                    EmptyView(
                        icon = Icons.Outlined.Campaign,
                        title = stringResource(R.string.ann_empty_title),
                        subtitle = stringResource(if (teacher) R.string.ann_empty_teacher else R.string.ann_empty_parent),
                        actionLabel = if (teacher) stringResource(R.string.ann_new) else null,
                        onAction = if (teacher) ({ show = true }) else null
                    )
                }
                items(list, key = { it.id }) { a ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(a.title, style = MaterialTheme.typography.titleMedium)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(prettyDate(a.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (teacher && a.audience != "ALL") {
                                        StatusChip(
                                            stringResource(R.string.ann_to_audience, audienceLabel(ctx, a.audience)),
                                            MaterialTheme.colorScheme.secondaryContainer,
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    if (a.validUntil.isNotBlank()) {
                                        if (a.validUntil < today()) {
                                            StatusChip(stringResource(R.string.status_ended), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else {
                                            StatusChip(stringResource(R.string.ann_until_date, prettyDate(a.validUntil)), GoldContainer, OnGoldContainer)
                                        }
                                    }
                                }
                                Text(a.body)
                            }
                            if (teacher) IconButton(onClick = { deleteTarget = a }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.ann_delete_desc, a.title))
                            }
                        }
                    }
                }
                if (hasMore) {
                    item(key = "load_more_announcements") {
                        LoadMoreButton(
                            label = stringResource(R.string.ann_load_more),
                            loading = loadingMore,
                            onClick = { vm.loadMoreAnnouncements() }
                        )
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
        if (teacher) FloatingActionButton(onClick = { show = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.ann_new))
        }
    }

    if (show) {
        var t by remember { mutableStateOf("") }
        var b by remember { mutableStateOf("") }
        var aud by remember { mutableStateOf("ALL") }
        var menu by remember { mutableStateOf(false) }
        var until by remember { mutableStateOf("") }
        val options = listOf("ALL") +
            students.map { it.grade }.filter { it.isNotBlank() }.distinct().sorted().map { "class:$it" } +
            students.map { it.batchTime }.filter { it.isNotBlank() }.distinct().sorted().map { "batch:$it" }
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text(stringResource(R.string.ann_new)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(t, { t = it }, label = { Text(stringResource(R.string.ann_title)) }, singleLine = true)
                    OutlinedTextField(b, { b = it }, label = { Text(stringResource(R.string.ann_message)) }, minLines = 3)
                    Box {
                        OutlinedButton(
                            onClick = { menu = true },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) { Text(stringResource(R.string.ann_send_to, audienceLabel(ctx, aud))) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            options.forEach { o ->
                                DropdownMenuItem(text = { Text(audienceLabel(ctx, o)) }, onClick = { aud = o; menu = false })
                            }
                        }
                    }
                    DateField(stringResource(R.string.ann_valid_until_opt), until, { until = it }, allowClear = true)
                    Text(stringResource(R.string.ann_valid_hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { if (t.isNotBlank()) { vm.addAnnouncement(t.trim(), b.trim(), aud, until); show = false } },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.ann_post)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { show = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.ann_delete_title)) },
            text = { Text(stringResource(R.string.ann_delete_body, target.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteAnnouncement(target)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteTarget = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}
