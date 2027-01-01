package com.example

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ui.AppAmountField
import com.example.ui.AppCard
import com.example.ui.AppConfirmDialog
import com.example.ui.AppDateField
import com.example.ui.AppIconButton
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppSectionTitle
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextField

@Composable
fun StudentList(
    vm: AppVM,
    isOwner: Boolean = true,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit
) {
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }
    val withFee = remember(students, pays, isOwner) {
        students.map { it to if (isOwner) feeStat(it, pays) else null }
    }
    val dueCount = if (isOwner) withFee.count { (s, f) -> isActive(s) && (f?.due ?: 0.0) > 0 } else 0
    val activeCount = students.count { isActive(it) }
    val list = withFee.filter { (s, f) ->
        s.name.contains(q, ignoreCase = true) && when (filter) {
            "DUE" -> isOwner && isActive(s) && (f?.due ?: 0.0) > 0
            "ACTIVE" -> isActive(s)
            "ENDED" -> !isActive(s)
            else -> true
        }
    }

    val loading = vm.isLoading(loaded, errors, "students", "payments")
    val err = vm.errorFor(errors, "students", "payments")

    Box(Modifier.fillMaxSize()) {
        when {
            loading && students.isEmpty() -> LoadingView(stringResource(R.string.students_loading))
            err != null && students.isEmpty() -> ErrorView(err, onRetry = { vm.retrySync() })
            else -> Column(Modifier.padding(AppSpacing.lg)) {
                if (err != null) {
                    ErrorBanner(err, onRetry = { vm.retrySync() }, modifier = Modifier.padding(bottom = AppSpacing.sm))
                }
                if (!isOwner) {
                    AppCard(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        contentPadding = PaddingValues(AppSpacing.md),
                        modifier = Modifier.padding(bottom = AppSpacing.sm)
                    ) {
                        Text(
                            stringResource(R.string.students_read_only_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                AppTextField(
                    value = q,
                    onValueChange = { q = it },
                    label = stringResource(R.string.students_search),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = AppSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                ) {
                    FilterChip(filter == "ALL", { filter = "ALL" }, shape = AppShapes.chip, label = { Text(stringResource(R.string.students_filter_all, students.size)) }, modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget))
                    if (isOwner) {
                        FilterChip(filter == "DUE", { filter = "DUE" }, shape = AppShapes.chip, label = { Text(stringResource(R.string.students_filter_due, dueCount)) }, modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget))
                    }
                    FilterChip(filter == "ACTIVE", { filter = "ACTIVE" }, shape = AppShapes.chip, label = { Text(stringResource(R.string.students_filter_active, activeCount)) }, modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget))
                    FilterChip(filter == "ENDED", { filter = "ENDED" }, shape = AppShapes.chip, label = { Text(stringResource(R.string.students_filter_ended, students.size - activeCount)) }, modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget))
                }
                if (students.isEmpty()) {
                    EmptyView(
                        icon = Icons.Outlined.Group,
                        title = stringResource(R.string.students_empty_title),
                        subtitle = stringResource(
                            if (isOwner) R.string.students_empty_sub else R.string.dash_welcome_supporting_sub
                        ),
                        actionLabel = if (isOwner) stringResource(R.string.nav_add_student) else null,
                        onAction = if (isOwner) onAdd else null
                    )
                } else if (list.isEmpty()) {
                    EmptyView(
                        icon = Icons.Outlined.SearchOff,
                        title = stringResource(R.string.students_no_match_title),
                        subtitle = stringResource(R.string.students_no_match_sub),
                        actionLabel = stringResource(R.string.students_clear_filters),
                        onAction = { q = ""; filter = "ALL" }
                    )
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    items(list, key = { it.first.id }) { (s, f) ->
                        val classText = s.grade.takeIf { it.isNotBlank() }?.let { stringResource(R.string.audience_class, it) }
                        AppCard(
                            onClick = { onOpen(s.id) },
                            onClickLabel = stringResource(R.string.students_edit_action, s.name),
                            contentPadding = PaddingValues(AppSpacing.md)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(s.name, 48.dp)
                                Spacer(Modifier.width(AppSpacing.md))
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, style = MaterialTheme.typography.titleMedium)
                                    val sub = listOfNotNull(
                                        classText,
                                        s.subjects.takeIf { it.isNotBlank() }
                                    ).joinToString(" • ")
                                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium)
                                    if (batchLabel(s.batchTime).isNotBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                                            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(batchLabel(s.batchTime), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                                when {
                                    !isActive(s) -> StatusChip(stringResource(R.string.status_ended), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                    isOwner && (f?.due ?: 0.0) > 0 -> StatusChip(stringResource(R.string.status_due_amount, inr(f?.due ?: 0.0)), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                                    isOwner -> StatusChip(stringResource(R.string.status_paid), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }
                    }
                    if (isOwner) item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
        if (isOwner) {
            FloatingActionButton(
                onClick = onAdd,
                modifier = Modifier.align(Alignment.BottomEnd).padding(AppSpacing.lg).testTag("add_student_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.nav_add_student))
            }
        }
    }
}

@Composable
private fun FormSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
        AppSectionTitle(title)
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentForm(vm: AppVM, id: String?, isOwner: Boolean = true, done: () -> Unit) {
    val students by vm.students.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    val ex = students.find { it.id == id }

    val ctx = LocalContext.current
    val formTitle = when {
        !isOwner -> ex?.name?.ifBlank { stringResource(R.string.nav_student_profile) } ?: stringResource(R.string.nav_student_profile)
        id == null -> stringResource(R.string.nav_add_student)
        else -> stringResource(R.string.nav_edit_student)
    }

    if (id != null && ex == null) {
        val loading = vm.isLoading(loaded, errors, "students")
        val err = vm.errorFor(errors, "students")
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(formTitle) },
                actions = {
                    AppIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = stringResource(R.string.common_cancel),
                        onClick = done,
                        tint = MaterialTheme.colorScheme.onSurface,
                        testTag = "cancel_student_button"
                    )
                }
            )
            when {
                loading -> LoadingView(stringResource(R.string.student_loading_one))
                err != null -> ErrorView(err, onRetry = { vm.retrySync() })
                else -> EmptyView(
                    icon = Icons.Outlined.PersonOff,
                    title = stringResource(R.string.student_not_found_title),
                    subtitle = stringResource(R.string.student_not_found_sub),
                    actionLabel = stringResource(R.string.student_back_to_list),
                    onAction = done
                )
            }
        }
        return
    }

    val initialName = remember(id) { ex?.name ?: "" }
    val initialDob = remember(id) { ex?.dob ?: "" }
    val initialJoin = remember(id) { ex?.joinDate ?: today() }
    val initialEnd = remember(id) { ex?.endDate ?: "" }
    val initialFee = remember(id) { ex?.monthlyFee?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "" }
    val initialGuardian = remember(id) { ex?.guardianName ?: "" }
    val initialPhone = remember(id) { ex?.phone ?: "" }
    val initialGrade = remember(id) { ex?.grade ?: "" }
    val initialSubjects = remember(id) { ex?.subjects ?: "" }
    val initialBatch = remember(id) { ex?.batchTime ?: "" }
    val initialNotes = remember(id) { ex?.notes ?: "" }

    var name by remember(id) { mutableStateOf(initialName) }
    var dob by remember(id) { mutableStateOf(initialDob) }
    var join by remember(id) { mutableStateOf(initialJoin) }
    var end by remember(id) { mutableStateOf(initialEnd) }
    var fee by remember(id) { mutableStateOf(initialFee) }
    var guardian by remember(id) { mutableStateOf(initialGuardian) }
    var phone by remember(id) { mutableStateOf(initialPhone) }
    var grade by remember(id) { mutableStateOf(initialGrade) }
    var subjects by remember(id) { mutableStateOf(initialSubjects) }
    var batch by remember(id) { mutableStateOf(initialBatch) }
    var notes by remember(id) { mutableStateOf(initialNotes) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var feeError by remember { mutableStateOf<String?>(null) }
    var endDateError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var pendingFeeChange by remember { mutableStateOf<Double?>(null) }
    var saving by remember { mutableStateOf(false) }

    val hasChanges = name != initialName ||
        dob != initialDob ||
        join != initialJoin ||
        end != initialEnd ||
        fee != initialFee ||
        guardian != initialGuardian ||
        phone != initialPhone ||
        grade != initialGrade ||
        subjects != initialSubjects ||
        batch != initialBatch ||
        notes != initialNotes

    val onCancel: () -> Unit = {
        if (isOwner && hasChanges) confirmDiscard = true else done()
    }

    val onSave: () -> Unit = {
        nameError = null
        feeError = null
        endDateError = null
        val f = fee.toDoubleOrNull()
        when {
            name.isBlank() -> nameError = ctx.getString(R.string.student_err_name)
            f == null || f < 0.0 -> feeError = ctx.getString(R.string.student_err_fee)
            end.isNotBlank() && end < join -> endDateError = ctx.getString(R.string.student_err_end_date)
            ex != null && kotlin.math.abs(f - ex.monthlyFee) > 0.001 -> {
                pendingFeeChange = f
            }
            else -> {
                saving = true
                vm.saveStudent(
                    Student(
                        id = ex?.id ?: "",
                        name = name.trim(),
                        dob = dob,
                        joinDate = join,
                        endDate = end.ifBlank { null },
                        monthlyFee = f,
                        feeHistory = ex?.feeHistory ?: emptyList(),
                        guardianName = guardian.trim(),
                        phone = phone.trim(),
                        grade = grade.trim(),
                        subjects = subjects.trim(),
                        notes = notes.trim(),
                        parentCode = ex?.parentCode ?: "",
                        batchTime = batch
                    )
                ) { ok ->
                    saving = false
                    if (ok) done()
                }
            }
        }
    }

    BackHandler(enabled = !confirmDelete && !confirmDiscard && pendingFeeChange == null) {
        onCancel()
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(formTitle) },
            actions = {
                if (isOwner) {
                    AppIconButton(
                        icon = Icons.Default.Check,
                        contentDescription = stringResource(R.string.common_save),
                        onClick = onSave,
                        enabled = !saving,
                        tint = MaterialTheme.colorScheme.onSurface,
                        testTag = "save_student_button"
                    )
                }
                AppIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = stringResource(R.string.common_cancel),
                    onClick = onCancel,
                    enabled = !saving,
                    tint = MaterialTheme.colorScheme.onSurface,
                    testTag = "cancel_student_button"
                )
                if (isOwner && ex != null) {
                    Box {
                        AppIconButton(
                            icon = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.student_more_options),
                            onClick = { menuExpanded = true },
                            tint = MaterialTheme.colorScheme.onSurface,
                            testTag = "student_more_menu"
                        )
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.student_delete),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    confirmDelete = true
                                },
                                modifier = Modifier.testTag("student_delete_menu_item")
                            )
                        }
                    }
                }
            }
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
        ) {
            if (!isOwner) {
                AppCard(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    contentPadding = PaddingValues(AppSpacing.md)
                ) {
                    Text(
                        stringResource(R.string.students_read_only_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            FormSection(stringResource(R.string.student_section_basic)) {
                AppTextField(
                    value = name,
                    onValueChange = { name = it; nameError = null },
                    label = stringResource(R.string.student_name),
                    error = nameError,
                    enabled = isOwner,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                )
                AppTextField(
                    value = grade,
                    onValueChange = { grade = it },
                    label = stringResource(R.string.student_grade),
                    enabled = isOwner,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                )
                AppTextField(
                    value = subjects,
                    onValueChange = { subjects = it },
                    label = stringResource(R.string.student_subjects),
                    enabled = isOwner,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                )
                AppDateField(
                    label = stringResource(R.string.student_dob_opt),
                    value = dob,
                    onChange = { dob = it },
                    enabled = isOwner,
                    allowClear = isOwner
                )
            }
            FormSection(stringResource(R.string.student_section_batch)) {
                if (isOwner) {
                    TimeField(stringResource(R.string.student_batch_time_opt), batch, { batch = it })
                    Text(stringResource(R.string.student_batch_hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    AppTextField(
                        value = batchLabel(batch).ifBlank { "—" },
                        onValueChange = {},
                        label = stringResource(R.string.student_batch_time_opt),
                        enabled = false,
                        singleLine = true
                    )
                }
                AppDateField(
                    label = stringResource(R.string.student_joining_date),
                    value = join,
                    onChange = { join = it; endDateError = null },
                    enabled = isOwner
                )
                AppDateField(
                    label = stringResource(R.string.student_ending_date),
                    value = end,
                    onChange = { end = it; endDateError = null },
                    enabled = isOwner,
                    allowClear = isOwner,
                    error = endDateError
                )
            }
            if (isOwner) {
                FormSection(stringResource(R.string.student_section_fees)) {
                    AppAmountField(
                        value = fee,
                        onValueChange = { fee = it; feeError = null },
                        label = stringResource(R.string.student_fee_per_month),
                        error = feeError
                    )
                    if (ex != null && ex.feeHistory.isNotEmpty()) {
                        Text(
                            "${stringResource(R.string.student_fee_history_label)}: ${formatFeeHistorySummary(ex.feeHistory)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            FormSection(stringResource(R.string.student_section_guardian)) {
                AppTextField(
                    value = guardian,
                    onValueChange = { guardian = it },
                    label = stringResource(R.string.student_guardian_name),
                    enabled = isOwner,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                )
                AppTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = stringResource(R.string.student_phone),
                    enabled = isOwner,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next)
                )
            }
            FormSection(stringResource(R.string.student_section_notes)) {
                AppTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = stringResource(R.string.student_notes),
                    enabled = isOwner,
                    singleLine = false,
                    minLines = 2
                )
            }
            if (isOwner && ex != null) {
                FormSection(stringResource(R.string.student_section_code)) {
                    if (ex.parentCode.isBlank()) {
                        Text(stringResource(R.string.student_no_code_yet), style = MaterialTheme.typography.bodyMedium)
                        AppSecondaryButton(
                            text = stringResource(R.string.student_generate_code),
                            onClick = { vm.newParentCode(ex) }
                        )
                    } else {
                        Text(codeLabel(ex.parentCode), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.student_code_hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                            AppPrimaryButton(
                                text = stringResource(R.string.student_share_code),
                                onClick = {
                                    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                                        Intent.EXTRA_TEXT,
                                        ctx.getString(R.string.student_share_code_text, ex.name, codeLabel(ex.parentCode))
                                    )
                                    ctx.startActivity(Intent.createChooser(i, ctx.getString(R.string.student_share_code_chooser)))
                                }
                            )
                            AppSecondaryButton(
                                text = stringResource(R.string.student_new_code),
                                onClick = { vm.newParentCode(ex) }
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmDiscard) {
        AppConfirmDialog(
            title = stringResource(R.string.student_discard_title),
            message = stringResource(R.string.student_discard_body),
            confirmLabel = stringResource(R.string.student_discard_confirm),
            dismissLabel = stringResource(R.string.student_keep_editing),
            onConfirm = { confirmDiscard = false; done() },
            onDismiss = { confirmDiscard = false },
            confirmTestTag = "confirm_discard_button"
        )
    }
    if (confirmDelete && ex != null) {
        AppConfirmDialog(
            title = stringResource(R.string.student_delete_title, ex.name),
            message = stringResource(R.string.student_delete_body),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = { vm.deleteStudent(ex); confirmDelete = false; done() },
            onDismiss = { confirmDelete = false },
            destructive = true
        )
    }
    pendingFeeChange?.let { newFee ->
        if (ex != null) {
            MonthPickerDialog(
                title = stringResource(R.string.student_fee_change_title),
                message = stringResource(R.string.student_fee_change_body, inr(ex.monthlyFee), inr(newFee)),
                initialMonth = YearMonthKey.now(),
                maxMonth = null,
                confirmLabel = stringResource(R.string.student_fee_change_confirm),
                onConfirm = { effMonth ->
                    val nextHistory = applyFeeChange(
                        existing = ex.feeHistory,
                        joinDate = join,
                        oldFee = ex.monthlyFee,
                        newFee = newFee,
                        effectiveFrom = effMonth.toString()
                    )
                    saving = true
                    vm.saveStudent(
                        Student(
                            id = ex.id,
                            name = name.trim(),
                            dob = dob,
                            joinDate = join,
                            endDate = end.ifBlank { null },
                            monthlyFee = newFee,
                            feeHistory = nextHistory,
                            guardianName = guardian.trim(),
                            phone = phone.trim(),
                            grade = grade.trim(),
                            subjects = subjects.trim(),
                            notes = notes.trim(),
                            parentCode = ex.parentCode,
                            batchTime = batch
                        )
                    ) { ok ->
                        saving = false
                        if (ok) done()
                    }
                    pendingFeeChange = null
                },
                onDismiss = { pendingFeeChange = null }
            )
        }
    }
}
