package com.example

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.FolderOpen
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
import com.example.ui.AppIconButton
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSpacing
import com.example.ui.AppTextField

private val FILE_TYPES = arrayOf(
    "image/*",
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain"
)

@Composable
fun HomeworkScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
    val students by vm.students.collectAsState()
    val hw by vm.homework.collectAsState()
    val hasMore by vm.hasMoreHomework.collectAsState()
    val loadingMore by vm.loadingMoreHomework.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    var sel by remember { mutableStateOf<String?>(null) }
    val sid = if (teacher) sel else user.studentId
    val list = hw.filter { if (teacher) (sel == null || it.studentId == sel) else it.studentId in user.kidIds() }
    val pName = { h: Homework -> if (user.allKids) students.find { it.id == h.studentId }?.name ?: "" else "" }
    var pending by remember { mutableStateOf<Uri?>(null) }
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Homework?>(null) }
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pending = uri; title = ""; due = "" }
    }

    val loading = vm.isLoading(loaded, errors, "students", "homework")
    val err = vm.errorFor(errors, "students", "homework")

    if (loading && hw.isEmpty()) {
        LoadingView(stringResource(R.string.hw_loading))
        return
    }
    if (err != null && hw.isEmpty()) {
        ErrorView(err, onRetry = { vm.retrySync() })
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        if (err != null) item { ErrorBanner(err, onRetry = { vm.retrySync() }) }
        if (teacher) item { StudentPicker(students, sel, true) { sel = it } }
        if (!teacher && students.count { it.id in user.children() } > 1) item { ChildPicker(vm, user, students) }
        item {
            AppPrimaryButton(
                text = stringResource(if (sid != null) R.string.hw_choose_file else R.string.hw_select_to_upload),
                icon = Icons.Outlined.AttachFile,
                enabled = sid != null && !uploading,
                modifier = Modifier.fillMaxWidth(),
                onClick = { picker.launch(FILE_TYPES) }
            )
        }
        val pu = pending
        if (pu != null && sid != null) item {
            val info = remember(pu) { fileInfo(ctx, pu) }
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                FileDetails(info) { if (!uploading) pending = null }
                AppTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = stringResource(R.string.hw_title_opt),
                    enabled = !uploading,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                )
                if (teacher) {
                    AppDateField(
                        label = stringResource(R.string.hw_due_date_opt),
                        value = due,
                        onChange = { due = it },
                        allowClear = true,
                        enabled = !uploading
                    )
                }
                AppPrimaryButton(
                    text = if (uploading) stringResource(R.string.setup_please_wait) else stringResource(R.string.hw_upload),
                    loading = uploading,
                    enabled = fileProblem(ctx, info) == null && !uploading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        uploading = true
                        vm.addHomework(pu, title, sid, if (teacher) "Teacher" else "Parent", due) { ok ->
                            uploading = false
                            if (ok) pending = null
                        }
                    }
                )
            }
        }
        if (list.isEmpty()) item {
            EmptyView(
                icon = Icons.Outlined.FolderOpen,
                title = stringResource(R.string.hw_empty_title),
                subtitle = stringResource(if (sid != null) R.string.hw_empty_selected else R.string.hw_empty_none)
            )
        }
        if (teacher) {
            items(list, key = { it.id }) { h ->
                HomeworkCard(h, students.find { it.id == h.studentId }?.name ?: "", true, { vm.openHomework(h) }, { deleteTarget = h })
            }
        } else {
            val fromTeacher = list.filter { it.uploadedBy == "Teacher" }
            val mine = list.filter { it.uploadedBy != "Teacher" }
            if (fromTeacher.isNotEmpty()) item { Text(stringResource(R.string.hw_from_teacher), style = MaterialTheme.typography.titleSmall) }
            items(fromTeacher, key = { it.id }) { h -> HomeworkCard(h, pName(h), false, { vm.openHomework(h) }, { deleteTarget = h }) }
            if (mine.isNotEmpty()) item { Text(stringResource(R.string.hw_my_uploads), style = MaterialTheme.typography.titleSmall) }
            items(mine, key = { it.id }) { h -> HomeworkCard(h, pName(h), true, { vm.openHomework(h) }, { deleteTarget = h }) }
        }
        if (hasMore) {
            item(key = "load_more_homework") {
                LoadMoreButton(
                    label = stringResource(R.string.hw_load_more),
                    loading = loadingMore,
                    onClick = { vm.loadMoreHomework() }
                )
            }
        }
    }

    deleteTarget?.let { target ->
        AppConfirmDialog(
            title = stringResource(R.string.hw_delete_title),
            message = stringResource(R.string.hw_delete_body, target.title),
            confirmLabel = stringResource(R.string.common_delete),
            destructive = true,
            onConfirm = {
                vm.deleteHomework(target)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun HomeworkCard(h: Homework, studentName: String, canDelete: Boolean, onOpen: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val uploaderLabel = if (h.uploadedBy == "Teacher") stringResource(R.string.role_teacher) else stringResource(R.string.role_parent)
    AppCard(
        onClick = onOpen,
        onClickLabel = stringResource(R.string.hw_open_action, h.title),
        contentPadding = PaddingValues(start = AppSpacing.md, top = AppSpacing.md, bottom = AppSpacing.md, end = if (canDelete) AppSpacing.xs else AppSpacing.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(
                    fileIcon(h.mime, h.fileName),
                    contentDescription = fileIconDescription(ctx, h.mime, h.fileName),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(AppSpacing.xs))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                Text(h.title, style = MaterialTheme.typography.titleMedium)
                Text(h.fileName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    listOf(prettyDate(h.date), stringResource(R.string.hw_by_who, uploaderLabel), studentName)
                        .filter { it.isNotBlank() }
                        .joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (h.dueDate.isNotBlank()) {
                    val late = h.dueDate < today()
                    StatusChip(
                        stringResource(R.string.dash_due_date, prettyDate(h.dueDate)),
                        if (late) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        if (late) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            if (canDelete) {
                AppIconButton(
                    icon = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.hw_delete_desc, h.title),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = onDelete
                )
            }
        }
    }
}
