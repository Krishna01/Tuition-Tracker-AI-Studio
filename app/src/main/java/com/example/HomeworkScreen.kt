package com.example

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp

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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (err != null) item { ErrorBanner(err, onRetry = { vm.retrySync() }) }
        if (teacher) item { StudentPicker(students, sel, true) { sel = it } }
        if (!teacher && students.count { it.id in user.children() } > 1) item { ChildPicker(vm, user, students) }
        item {
            Button(
                onClick = { picker.launch(FILE_TYPES) },
                enabled = sid != null,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (sid != null) R.string.hw_choose_file else R.string.hw_select_to_upload))
            }
        }
        val pu = pending
        if (pu != null && sid != null) item {
            val info = remember(pu) { fileInfo(ctx, pu) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FileDetails(info) { pending = null }
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.hw_title_opt)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (teacher) DateField(stringResource(R.string.hw_due_date_opt), due, { due = it }, allowClear = true)
                Button(
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    enabled = fileProblem(ctx, info) == null,
                    onClick = { vm.addHomework(pu, title, sid, if (teacher) "Teacher" else "Parent", due); pending = null }
                ) { Text(stringResource(R.string.hw_upload)) }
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
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.hw_delete_title)) },
            text = { Text(stringResource(R.string.hw_delete_body, target.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteHomework(target)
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

@Composable
private fun HomeworkCard(h: Homework, studentName: String, canDelete: Boolean, onOpen: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val uploaderLabel = if (h.uploadedBy == "Teacher") stringResource(R.string.role_teacher) else stringResource(R.string.role_parent)
    Card(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClickLabel = stringResource(R.string.hw_open_action, h.title)) { onOpen() }
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(
                    fileIcon(h.mime, h.fileName),
                    contentDescription = fileIconDescription(ctx, h.mime, h.fileName),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
            if (canDelete) IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.hw_delete_desc, h.title))
            }
        }
    }
}
