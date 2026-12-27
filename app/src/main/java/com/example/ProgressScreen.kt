package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun ProgressScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
    val students by vm.students.collectAsState()
    val records by vm.progress.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()

    var selectedStudent by remember { mutableStateOf<String?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<ProgressRecord?>(null) }

    val loading = vm.isLoading(loaded, errors, "students", "progress")
    val err = vm.errorFor(errors, "students", "progress")
    val unknownName = stringResource(R.string.common_unknown_student)
    val studentName = { sid: String -> students.find { it.id == sid }?.name ?: unknownName }

    val activeIds = remember(students, user.studentId, user.allKids, user.studentIds, teacher) {
        when {
            teacher -> students.map { it.id }.toSet()
            user.allKids -> user.children().toSet()
            user.studentId != null -> setOf(user.studentId)
            else -> emptySet()
        }
    }

    val filtered = remember(records, teacher, selectedStudent, activeIds) {
        records
            .filter { r ->
                if (teacher) {
                    selectedStudent == null || r.studentId == selectedStudent
                } else {
                    r.studentId in activeIds
                }
            }
            .sortedWith(compareByDescending<ProgressRecord> { it.date }.thenByDescending { it.createdAt?.seconds ?: 0L })
    }

    val testCount = remember(filtered) { filtered.count { it.maxMarks > 0.0 } }
    val avgPct = remember(filtered) { averageProgressPercent(filtered) }

    Box(Modifier.fillMaxSize()) {
        when {
            loading && students.isEmpty() && records.isEmpty() -> LoadingView(stringResource(R.string.progress_loading))
            err != null && students.isEmpty() && records.isEmpty() -> ErrorView(err, onRetry = { vm.retrySync() })
            else -> Column(Modifier.fillMaxSize()) {
                if (err != null) {
                    ErrorBanner(err, onRetry = { vm.retrySync() }, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp))
                }
                if (teacher && students.isNotEmpty()) {
                    Box(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) {
                        StudentPicker(students, selectedStudent, allowAll = true) { selectedStudent = it }
                    }
                } else if (!teacher && user.children().size > 1) {
                    Box(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) {
                        ChildPicker(vm, user, students, allowAll = true)
                    }
                }
                if (filtered.isEmpty()) {
                    EmptyView(
                        icon = Icons.AutoMirrored.Outlined.TrendingUp,
                        title = stringResource(R.string.progress_empty_title),
                        subtitle = when {
                            teacher && students.isEmpty() -> stringResource(R.string.progress_no_student_sub)
                            teacher -> stringResource(R.string.progress_empty_teacher)
                            else -> stringResource(R.string.progress_empty_parent)
                        },
                        actionLabel = if (teacher && students.isNotEmpty()) stringResource(R.string.progress_add) else null,
                        onAction = if (teacher && students.isNotEmpty()) ({ showAdd = true }) else null
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (testCount > 0) {
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    StatCard(
                                        stringResource(R.string.progress_tests_count),
                                        testCount.toString(),
                                        Modifier.weight(1f)
                                    )
                                    StatCard(
                                        stringResource(R.string.progress_avg_score),
                                        avgPct?.let { "$it%" } ?: "–",
                                        Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        items(filtered, key = { it.id }) { rec ->
                            val isScore = rec.maxMarks > 0.0
                            val scoreText = if (isScore) formatProgressScore(rec.marks, rec.maxMarks) else ""
                            val pct = if (isScore) ((rec.marks * 100.0) / rec.maxMarks).toInt() else null
                            val showStudent = (teacher && selectedStudent == null) || (!teacher && user.allKids)
                            Card(
                                Modifier
                                    .fillMaxWidth()
                                    .testTag("progress_card_${rec.id}")
                            ) {
                                Row(
                                    Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = if (teacher) 4.dp else 12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        if (isScore) Icons.AutoMirrored.Outlined.TrendingUp else Icons.Outlined.Notes,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 2.dp).size(22.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                rec.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            if (isScore) {
                                                val good = (pct ?: 0) >= 60
                                                StatusChip(
                                                    scoreText,
                                                    if (good) MaterialTheme.colorScheme.primaryContainer else GoldContainer,
                                                    if (good) MaterialTheme.colorScheme.onPrimaryContainer else OnGoldContainer
                                                )
                                            } else {
                                                StatusChip(
                                                    stringResource(R.string.progress_note_badge),
                                                    MaterialTheme.colorScheme.secondaryContainer,
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                )
                                            }
                                        }
                                        val meta = buildList {
                                            if (showStudent) add(studentName(rec.studentId))
                                            add(prettyDate(rec.date))
                                        }.joinToString(" • ")
                                        Text(
                                            meta,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (rec.note.isNotBlank()) {
                                            Text(rec.note, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                    if (teacher) {
                                        IconButton(
                                            onClick = { toDelete = rec },
                                            modifier = Modifier.testTag("delete_progress_${rec.id}")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                contentDescription = stringResource(R.string.progress_delete_desc, rec.title),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (teacher) item { Spacer(Modifier.height(72.dp)) }
                    }
                }
            }
        }
        if (teacher && students.isNotEmpty()) {
            FloatingActionButton(
                onClick = { showAdd = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("add_progress_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.progress_add))
            }
        }
    }

    if (showAdd) {
        AddProgressDialog(
            students = students,
            initialStudentId = selectedStudent ?: students.firstOrNull()?.id,
            onSave = { rec ->
                vm.addProgress(rec)
                showAdd = false
            },
            onDismiss = { showAdd = false }
        )
    }

    toDelete?.let { rec ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.progress_delete_title)) },
            text = { Text(stringResource(R.string.progress_delete_body, rec.title, studentName(rec.studentId))) },
            confirmButton = {
                TextButton(
                    onClick = { vm.deleteProgress(rec); toDelete = null },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_delete_progress")
                ) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { toDelete = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun AddProgressDialog(
    students: List<Student>,
    initialStudentId: String?,
    onSave: (ProgressRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var sid by remember { mutableStateOf(initialStudentId) }
    var isScore by remember { mutableStateOf(true) }
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today()) }
    var marksText by remember { mutableStateOf("") }
    var maxText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.progress_add)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudentPicker(students, sid, allowAll = false) { sid = it; err = null }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isScore,
                        onClick = { isScore = true; err = null },
                        label = { Text(stringResource(R.string.progress_type_score)) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("progress_type_score")
                    )
                    FilterChip(
                        selected = !isScore,
                        onClick = { isScore = false; err = null },
                        label = { Text(stringResource(R.string.progress_type_note)) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("progress_type_note")
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 120) { title = it; err = null } },
                    label = { Text(stringResource(R.string.progress_title_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("progress_title_input")
                )
                DateField(stringResource(R.string.att_date_label), date, { date = it })
                if (isScore) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = marksText,
                            onValueChange = { marksText = it; err = null },
                            label = { Text(stringResource(R.string.progress_marks_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("progress_marks_input")
                        )
                        OutlinedTextField(
                            value = maxText,
                            onValueChange = { maxText = it; err = null },
                            label = { Text(stringResource(R.string.progress_max_marks_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("progress_max_marks_input")
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 1000) { note = it; err = null } },
                    label = { Text(stringResource(R.string.progress_note_label)) },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("progress_note_input")
                )
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val chosen = sid
                    val cleanTitle = title.trim()
                    val cleanNote = note.trim()
                    if (chosen.isNullOrBlank()) {
                        err = ctx.getString(R.string.progress_err_student)
                        return@TextButton
                    }
                    if (cleanTitle.isBlank()) {
                        err = ctx.getString(R.string.progress_err_title)
                        return@TextButton
                    }
                    if (isScore) {
                        val m = marksText.toDoubleOrNull()
                        val mx = maxText.toDoubleOrNull()
                        if (m == null || mx == null || mx <= 0.0 || mx > 10000.0 || m < 0.0 || m > mx) {
                            err = ctx.getString(R.string.progress_err_marks)
                            return@TextButton
                        }
                        onSave(
                            ProgressRecord(
                                studentId = chosen,
                                title = cleanTitle,
                                date = date,
                                marks = m,
                                maxMarks = mx,
                                note = cleanNote
                            )
                        )
                    } else {
                        if (cleanNote.isBlank()) {
                            err = ctx.getString(R.string.progress_err_note)
                            return@TextButton
                        }
                        onSave(
                            ProgressRecord(
                                studentId = chosen,
                                title = cleanTitle,
                                date = date,
                                marks = 0.0,
                                maxMarks = 0.0,
                                note = cleanNote
                            )
                        )
                    }
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("save_progress_button")
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}
