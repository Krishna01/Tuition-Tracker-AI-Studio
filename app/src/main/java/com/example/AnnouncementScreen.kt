package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppConfirmDialog
import com.example.ui.AppDateField
import com.example.ui.AppFormDialog
import com.example.ui.AppIconButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppSpacing
import com.example.ui.AppTextField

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
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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
                    AppCard(
                        contentPadding = PaddingValues(
                            start = AppSpacing.md,
                            top = AppSpacing.md,
                            bottom = AppSpacing.md,
                            end = if (teacher) AppSpacing.xs else AppSpacing.md
                        )
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                                Text(a.title, style = MaterialTheme.typography.titleMedium)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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
                                Text(a.body, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (teacher) {
                                AppIconButton(
                                    icon = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.ann_delete_desc, a.title),
                                    tint = MaterialTheme.colorScheme.error,
                                    onClick = { deleteTarget = a }
                                )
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
        if (teacher) {
            FloatingActionButton(
                onClick = { show = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(AppSpacing.lg)
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.ann_new))
            }
        }
    }

    if (show) {
        var t by remember { mutableStateOf("") }
        var titleError by remember { mutableStateOf<String?>(null) }
        var b by remember { mutableStateOf("") }
        var aud by remember { mutableStateOf("ALL") }
        var menu by remember { mutableStateOf(false) }
        var until by remember { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }
        val options = listOf("ALL") +
            students.map { it.grade }.filter { it.isNotBlank() }.distinct().sorted().map { "class:$it" } +
            students.map { it.batchTime }.filter { it.isNotBlank() }.distinct().sorted().map { "batch:$it" }
        AppFormDialog(
            title = stringResource(R.string.ann_new),
            confirmLabel = stringResource(R.string.ann_post),
            busy = saving,
            onConfirm = {
                val clean = t.trim()
                if (clean.isBlank()) {
                    titleError = ctx.getString(R.string.ann_err_title)
                } else {
                    titleError = null
                    saving = true
                    vm.addAnnouncement(clean, b.trim(), aud, until) { ok ->
                        saving = false
                        if (ok) show = false
                    }
                }
            },
            onDismiss = { show = false }
        ) {
            AppTextField(
                value = t,
                onValueChange = { t = it; titleError = null },
                label = stringResource(R.string.ann_title),
                error = titleError,
                enabled = !saving,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
            )
            AppTextField(
                value = b,
                onValueChange = { b = it },
                label = stringResource(R.string.ann_message),
                enabled = !saving,
                singleLine = false,
                minLines = 3
            )
            Box {
                AppSecondaryButton(
                    text = stringResource(R.string.ann_send_to, audienceLabel(ctx, aud)),
                    enabled = !saving,
                    onClick = { menu = true },
                    modifier = Modifier.fillMaxWidth()
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    options.forEach { o ->
                        DropdownMenuItem(text = { Text(audienceLabel(ctx, o)) }, onClick = { aud = o; menu = false })
                    }
                }
            }
            AppDateField(
                label = stringResource(R.string.ann_valid_until_opt),
                value = until,
                onChange = { until = it },
                allowClear = true,
                enabled = !saving
            )
            Text(
                stringResource(R.string.ann_valid_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    deleteTarget?.let { target ->
        AppConfirmDialog(
            title = stringResource(R.string.ann_delete_title),
            message = stringResource(R.string.ann_delete_body, target.title),
            confirmLabel = stringResource(R.string.common_delete),
            destructive = true,
            onConfirm = {
                vm.deleteAnnouncement(target)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
}
