package com.example

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppDateField
import com.example.ui.AppOutlinedCard
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppSectionTitle
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton

private const val MAX_PREVIEW_ROWS_SHOWN = 150

private enum class PreviewStatusFilter { ALL, NEW, DUPLICATE, INVALID }

@Composable
fun ExportImportScreen(vm: AppVM) {
    if (vm.user?.isOwner() != true) {
        val supporting = vm.user?.isSupportingTeacher() == true
        EmptyView(
            icon = Icons.Outlined.WarningAmber,
            title = stringResource(if (supporting) R.string.team_owner_only_title else R.string.expimp_teacher_only_title),
            subtitle = stringResource(if (supporting) R.string.team_owner_only_sub else R.string.expimp_teacher_only_sub)
        )
        return
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(
                selected = tab == 0,
                onClick = { tab = 0 },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget).testTag("expimp_tab_export"),
                text = { Text(stringResource(R.string.expimp_tab_export)) }
            )
            Tab(
                selected = tab == 1,
                onClick = { tab = 1 },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget).testTag("expimp_tab_import"),
                text = { Text(stringResource(R.string.expimp_tab_import)) }
            )
        }

        if (tab == 0) {
            ExportTabContent(vm)
        } else {
            ImportTabContent(vm)
        }
    }
}

@Composable
private fun ExportTabContent(vm: AppVM) {
    val students by vm.students.collectAsState()
    val exporting by vm.exportImport.exporting.collectAsState()
    val progress by vm.exportImport.exportProgress.collectAsState()
    val status by vm.exportImport.exportStatus.collectAsState()
    val exportError by vm.exportImport.exportError.collectAsState()

    var selected by remember { mutableStateOf(ExportDataset.DEFAULT_SELECTED) }
    var studentId by rememberSaveable { mutableStateOf<String?>(null) }
    var fromDate by rememberSaveable { mutableStateOf("") }
    var toDate by rememberSaveable { mutableStateOf("") }

    val filter = ExportFilter(studentId = studentId, fromDate = fromDate, toDate = toDate)
    val dateError = if (!filter.isDateRangeValid()) stringResource(R.string.expimp_err_date_range) else null
    val allSelected = ExportDataset.isAllSelected(selected)
    val messagesTicked = ExportDataset.MESSAGES in selected

    val exportButtonLabel = when {
        exporting -> stringResource(R.string.expimp_exporting)
        selected.size <= 1 -> stringResource(R.string.expimp_export_csv)
        else -> stringResource(R.string.expimp_export_zip, selected.size)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AppSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
    ) {
        Text(
            text = stringResource(R.string.expimp_export_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        AppSectionTitle(title = stringResource(R.string.expimp_select_data))

        AppOutlinedCard(contentPadding = PaddingValues(vertical = AppSpacing.xs)) {
            DatasetCheckboxRow(
                label = stringResource(R.string.expimp_select_all),
                checked = allSelected,
                enabled = !exporting,
                bold = true,
                testTag = "expimp_select_all",
                onToggle = { selected = ExportDataset.toggleSelectAll(selected) }
            )
            HorizontalDivider(Modifier.padding(horizontal = AppSpacing.lg))
            ExportDataset.entries.forEach { ds ->
                val checked = ds in selected
                DatasetCheckboxRow(
                    label = stringResource(datasetTitleRes(ds)),
                    subtitle = if (ds == ExportDataset.HOLIDAYS) stringResource(R.string.expimp_holidays_no_filter_hint) else null,
                    checked = checked,
                    enabled = !exporting,
                    testTag = "expimp_ds_${ds.name.lowercase()}",
                    onToggle = {
                        selected = if (checked) selected - ds else selected + ds
                    }
                )
            }
        }

        if (messagesTicked) {
            AppCard(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                contentPadding = PaddingValues(AppSpacing.md)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                ) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null)
                    Text(
                        text = stringResource(R.string.expimp_messages_warning),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        AppSectionTitle(title = stringResource(R.string.expimp_filters))

        StudentPicker(
            students = students,
            selected = studentId,
            allowAll = true,
            onSelect = { if (!exporting) studentId = it }
        )

        Text(
            text = stringResource(R.string.expimp_date_filter_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            Column(Modifier.weight(1f)) {
                AppDateField(
                    label = stringResource(R.string.expimp_from_date),
                    value = fromDate,
                    onChange = { fromDate = it },
                    allowClear = true,
                    enabled = !exporting,
                    testTag = "expimp_from_date"
                )
            }
            Column(Modifier.weight(1f)) {
                AppDateField(
                    label = stringResource(R.string.expimp_to_date),
                    value = toDate,
                    onChange = { toDate = it },
                    allowClear = true,
                    enabled = !exporting,
                    error = dateError,
                    testTag = "expimp_to_date"
                )
            }
        }

        if (exportError != null) {
            Text(
                text = exportError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (exporting) {
            AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
                Text(
                    text = status ?: stringResource(R.string.expimp_exporting),
                    style = MaterialTheme.typography.bodyMedium
                )
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                AppSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = { vm.cancelExport() },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "expimp_cancel_export"
                )
            }
        } else {
            AppPrimaryButton(
                text = exportButtonLabel,
                icon = Icons.Outlined.FileUpload,
                enabled = selected.isNotEmpty() && dateError == null,
                modifier = Modifier.fillMaxWidth(),
                testTag = "expimp_export_button",
                onClick = { vm.startExport(selected, filter) }
            )
        }

        Text(
            text = stringResource(R.string.export_receipt_hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DatasetCheckboxRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    subtitle: String? = null,
    bold: Boolean = false,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppSpacing.touchTarget)
            .let { if (testTag != null) it.testTag(testTag) else it }
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { if (enabled) onToggle() }, enabled = enabled)
        Spacer(Modifier.width(AppSpacing.xs))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ImportTabContent(vm: AppVM) {
    val kind by vm.exportImport.importKind.collectAsState()
    val fileName by vm.exportImport.importFileName.collectAsState()
    val loadingPreview by vm.exportImport.loadingPreview.collectAsState()
    val importing by vm.exportImport.importing.collectAsState()
    val importError by vm.exportImport.importError.collectAsState()
    val studentPreview by vm.exportImport.studentPreview.collectAsState()
    val paymentPreview by vm.exportImport.paymentPreview.collectAsState()
    val attendancePreview by vm.exportImport.attendancePreview.collectAsState()
    val summary by vm.exportImport.importSummary.collectAsState()

    var statusFilter by remember { mutableStateOf(PreviewStatusFilter.ALL) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            statusFilter = PreviewStatusFilter.ALL
            vm.loadImportPreview(kind, uri)
        }
    }

    val busy = loadingPreview || importing

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AppSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
    ) {
        Text(
            text = stringResource(R.string.expimp_import_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            FilterChip(
                selected = kind == ImportKind.STUDENTS,
                enabled = !busy,
                shape = AppShapes.chip,
                onClick = {
                    statusFilter = PreviewStatusFilter.ALL
                    vm.selectImportKind(ImportKind.STUDENTS)
                },
                label = { Text(stringResource(R.string.expimp_ds_students)) },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget).testTag("expimp_import_kind_students")
            )
            FilterChip(
                selected = kind == ImportKind.PAYMENTS,
                enabled = !busy,
                shape = AppShapes.chip,
                onClick = {
                    statusFilter = PreviewStatusFilter.ALL
                    vm.selectImportKind(ImportKind.PAYMENTS)
                },
                label = { Text(stringResource(R.string.expimp_ds_payments)) },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget).testTag("expimp_import_kind_payments")
            )
            FilterChip(
                selected = kind == ImportKind.ATTENDANCE,
                enabled = !busy,
                shape = AppShapes.chip,
                onClick = {
                    statusFilter = PreviewStatusFilter.ALL
                    vm.selectImportKind(ImportKind.ATTENDANCE)
                },
                label = { Text(stringResource(R.string.expimp_ds_attendance)) },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget).testTag("expimp_import_kind_attendance")
            )
        }

        AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
            Text(
                text = stringResource(
                    when (kind) {
                        ImportKind.STUDENTS -> R.string.expimp_import_students_hint
                        ImportKind.PAYMENTS -> R.string.expimp_import_payments_hint
                        ImportKind.ATTENDANCE -> R.string.expimp_import_attendance_hint
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppSecondaryButton(
                text = stringResource(R.string.expimp_download_template),
                icon = Icons.Outlined.Download,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                testTag = "expimp_download_template",
                onClick = { vm.downloadImportTemplate(kind) }
            )
            AppPrimaryButton(
                text = stringResource(R.string.expimp_choose_csv),
                loading = loadingPreview,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                testTag = "expimp_choose_csv",
                onClick = {
                    picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel"))
                }
            )
        }

        if (importError != null) {
            AppCard(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                contentPadding = PaddingValues(AppSpacing.md)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                ) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null)
                    Text(importError.orEmpty(), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        summary?.let { s ->
            ImportSummaryCard(s, onDismiss = { vm.exportImport.importSummary.value = null })
        }

        when (kind) {
            ImportKind.STUDENTS -> studentPreview?.let { p ->
                StudentPreviewSection(
                    fileName = fileName,
                    preview = p,
                    filter = statusFilter,
                    importing = importing,
                    onFilterChange = { statusFilter = it },
                    onCommit = { vm.commitImport() },
                    onClear = { vm.exportImport.clearPreview() }
                )
            }
            ImportKind.PAYMENTS -> paymentPreview?.let { p ->
                PaymentPreviewSection(
                    fileName = fileName,
                    preview = p,
                    filter = statusFilter,
                    importing = importing,
                    onFilterChange = { statusFilter = it },
                    onToggleDuplicate = { vm.togglePaymentDuplicate(it) },
                    onCommit = { vm.commitImport() },
                    onClear = { vm.exportImport.clearPreview() }
                )
            }
            ImportKind.ATTENDANCE -> attendancePreview?.let { p ->
                AttendancePreviewSection(
                    fileName = fileName,
                    preview = p,
                    filter = statusFilter,
                    importing = importing,
                    onFilterChange = { statusFilter = it },
                    onCommit = { vm.commitImport() },
                    onClear = { vm.exportImport.clearPreview() }
                )
            }
        }
    }
}

@Composable
private fun ImportSummaryCard(summary: ImportSummary, onDismiss: () -> Unit) {
    AppCard(
        containerColor = if (summary.failed > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (summary.failed > 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        contentPadding = PaddingValues(AppSpacing.md)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            Icon(
                if (summary.failed > 0) Icons.Outlined.WarningAmber else Icons.Outlined.CheckCircle,
                contentDescription = null
            )
            Text(stringResource(R.string.expimp_summary_title), style = MaterialTheme.typography.titleSmall)
        }
        Text(
            text = stringResource(
                R.string.expimp_summary_counts,
                summary.added,
                summary.skippedDuplicates,
                summary.invalid,
                summary.failed
            ),
            style = MaterialTheme.typography.bodyMedium
        )
        summary.lastError?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
        AppTextButton(text = stringResource(R.string.common_ok), onClick = onDismiss)
    }
}

@Composable
private fun StudentPreviewSection(
    fileName: String?,
    preview: StudentImportPreview,
    filter: PreviewStatusFilter,
    importing: Boolean,
    onFilterChange: (PreviewStatusFilter) -> Unit,
    onCommit: () -> Unit,
    onClear: () -> Unit
) {
    if (preview.fileIssue != null) {
        FileIssueCard(preview.fileIssue, preview.missingColumns, onClear)
        return
    }

    val filtered = remember(preview.rows, filter) {
        preview.rows.filter { matchesFilter(it.status, filter) }
    }

    PreviewHeaderCounts(
        fileName = fileName,
        newCount = preview.newCount,
        duplicateCount = preview.duplicateCount,
        invalidCount = preview.invalidCount,
        filter = filter,
        onFilterChange = onFilterChange
    )

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        AppPrimaryButton(
            text = stringResource(R.string.expimp_import_count, preview.newCount),
            loading = importing,
            enabled = preview.newCount > 0 && !importing,
            modifier = Modifier.weight(1f),
            testTag = "expimp_commit_import",
            onClick = onCommit
        )
        AppSecondaryButton(
            text = stringResource(R.string.common_clear),
            enabled = !importing,
            testTag = "expimp_clear_preview",
            onClick = onClear
        )
    }

    if (filtered.isEmpty()) {
        Text(stringResource(R.string.expimp_no_rows_match), style = MaterialTheme.typography.bodySmall)
    } else {
        filtered.take(MAX_PREVIEW_ROWS_SHOWN).forEach { row ->
            AppOutlinedCard(contentPadding = PaddingValues(AppSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.expimp_line_label, row.lineNumber),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusBadge(row.status)
                }
                val title = listOf(row.rawName, row.rawPhone).filter { it.isNotBlank() }.joinToString(" • ")
                    .ifBlank { stringResource(R.string.expimp_blank_row) }
                Text(title, style = MaterialTheme.typography.bodyMedium)
                row.issue?.let {
                    Text(
                        text = stringResource(issueRes(it)),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (row.status == ImportRowStatus.INVALID) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (filtered.size > MAX_PREVIEW_ROWS_SHOWN) {
            Text(
                text = stringResource(R.string.expimp_more_rows_hidden, filtered.size - MAX_PREVIEW_ROWS_SHOWN),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PaymentPreviewSection(
    fileName: String?,
    preview: PaymentImportPreview,
    filter: PreviewStatusFilter,
    importing: Boolean,
    onFilterChange: (PreviewStatusFilter) -> Unit,
    onToggleDuplicate: (Int) -> Unit,
    onCommit: () -> Unit,
    onClear: () -> Unit
) {
    if (preview.fileIssue != null) {
        FileIssueCard(preview.fileIssue, preview.missingColumns, onClear)
        return
    }

    val filtered = remember(preview.rows, filter) {
        preview.rows.filter { matchesFilter(it.status, filter) }
    }
    val importCount = preview.newCount + preview.includedDuplicateCount

    PreviewHeaderCounts(
        fileName = fileName,
        newCount = preview.newCount,
        duplicateCount = preview.duplicateCount,
        invalidCount = preview.invalidCount,
        filter = filter,
        onFilterChange = onFilterChange
    )

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        AppPrimaryButton(
            text = stringResource(R.string.expimp_import_count, importCount),
            loading = importing,
            enabled = importCount > 0 && !importing,
            modifier = Modifier.weight(1f),
            testTag = "expimp_commit_import",
            onClick = onCommit
        )
        AppSecondaryButton(
            text = stringResource(R.string.common_clear),
            enabled = !importing,
            testTag = "expimp_clear_preview",
            onClick = onClear
        )
    }

    if (filtered.isEmpty()) {
        Text(stringResource(R.string.expimp_no_rows_match), style = MaterialTheme.typography.bodySmall)
    } else {
        filtered.take(MAX_PREVIEW_ROWS_SHOWN).forEach { row ->
            AppOutlinedCard(contentPadding = PaddingValues(AppSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.expimp_line_label, row.lineNumber),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusBadge(row.status)
                }
                val summaryLine = listOf(row.studentName, row.rawDate, row.rawAmount, row.rawMode)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                    .ifBlank { stringResource(R.string.expimp_blank_row) }
                Text(summaryLine, style = MaterialTheme.typography.bodyMedium)
                row.issue?.let {
                    Text(
                        text = stringResource(issueRes(it)),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (row.status == ImportRowStatus.INVALID) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (row.status == ImportRowStatus.DUPLICATE && row.payment != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSpacing.touchTarget)
                            .clickable(enabled = !importing) { onToggleDuplicate(row.lineNumber) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = row.includeDuplicate,
                            enabled = !importing,
                            onCheckedChange = { if (!importing) onToggleDuplicate(row.lineNumber) }
                        )
                        Spacer(Modifier.width(AppSpacing.xs))
                        Text(
                            text = stringResource(R.string.expimp_include_duplicate),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        if (filtered.size > MAX_PREVIEW_ROWS_SHOWN) {
            Text(
                text = stringResource(R.string.expimp_more_rows_hidden, filtered.size - MAX_PREVIEW_ROWS_SHOWN),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AttendancePreviewSection(
    fileName: String?,
    preview: AttendanceImportPreview,
    filter: PreviewStatusFilter,
    importing: Boolean,
    onFilterChange: (PreviewStatusFilter) -> Unit,
    onCommit: () -> Unit,
    onClear: () -> Unit
) {
    if (preview.fileIssue != null) {
        FileIssueCard(preview.fileIssue, preview.missingColumns, onClear)
        return
    }

    val filtered = remember(preview.rows, filter) {
        preview.rows.filter { matchesFilter(it.status, filter) }
    }

    PreviewHeaderCounts(
        fileName = fileName,
        newCount = preview.newCount,
        duplicateCount = preview.duplicateCount,
        invalidCount = preview.invalidCount,
        filter = filter,
        onFilterChange = onFilterChange
    )

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        AppPrimaryButton(
            text = stringResource(R.string.expimp_import_count, preview.newCount),
            loading = importing,
            enabled = preview.newCount > 0 && !importing,
            modifier = Modifier.weight(1f),
            testTag = "expimp_commit_import",
            onClick = onCommit
        )
        AppSecondaryButton(
            text = stringResource(R.string.common_clear),
            enabled = !importing,
            testTag = "expimp_clear_preview",
            onClick = onClear
        )
    }

    if (filtered.isEmpty()) {
        Text(stringResource(R.string.expimp_no_rows_match), style = MaterialTheme.typography.bodySmall)
    } else {
        filtered.take(MAX_PREVIEW_ROWS_SHOWN).forEach { row ->
            AppOutlinedCard(contentPadding = PaddingValues(AppSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.expimp_line_label, row.lineNumber),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusBadge(row.status)
                }
                val summaryLine = listOf(row.rawDate, row.studentName, row.rawStatus)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                    .ifBlank { stringResource(R.string.expimp_blank_row) }
                Text(summaryLine, style = MaterialTheme.typography.bodyMedium)
                row.issue?.let {
                    Text(
                        text = stringResource(issueRes(it)),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (row.status == ImportRowStatus.INVALID) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (filtered.size > MAX_PREVIEW_ROWS_SHOWN) {
            Text(
                text = stringResource(R.string.expimp_more_rows_hidden, filtered.size - MAX_PREVIEW_ROWS_SHOWN),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PreviewHeaderCounts(
    fileName: String?,
    newCount: Int,
    duplicateCount: Int,
    invalidCount: Int,
    filter: PreviewStatusFilter,
    onFilterChange: (PreviewStatusFilter) -> Unit
) {
    val total = newCount + duplicateCount + invalidCount
    AppSectionTitle(title = fileName ?: stringResource(R.string.expimp_preview_title))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
    ) {
        FilterChip(
            selected = filter == PreviewStatusFilter.ALL,
            shape = AppShapes.chip,
            onClick = { onFilterChange(PreviewStatusFilter.ALL) },
            label = { Text(stringResource(R.string.expimp_filter_all, total)) },
            modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
        )
        FilterChip(
            selected = filter == PreviewStatusFilter.NEW,
            shape = AppShapes.chip,
            onClick = { onFilterChange(PreviewStatusFilter.NEW) },
            label = { Text(stringResource(R.string.expimp_filter_new, newCount)) },
            modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
        )
        FilterChip(
            selected = filter == PreviewStatusFilter.DUPLICATE,
            shape = AppShapes.chip,
            onClick = { onFilterChange(PreviewStatusFilter.DUPLICATE) },
            label = { Text(stringResource(R.string.expimp_filter_dup, duplicateCount)) },
            modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
        )
        FilterChip(
            selected = filter == PreviewStatusFilter.INVALID,
            shape = AppShapes.chip,
            onClick = { onFilterChange(PreviewStatusFilter.INVALID) },
            label = { Text(stringResource(R.string.expimp_filter_invalid, invalidCount)) },
            modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
        )
    }
    Spacer(Modifier.height(0.dp))
}

@Composable
private fun FileIssueCard(issue: ImportIssue, missingColumns: List<String>, onClear: () -> Unit) {
    AppCard(
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        contentPadding = PaddingValues(AppSpacing.md)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(issueRes(issue)), style = MaterialTheme.typography.bodyMedium)
        }
        if (missingColumns.isNotEmpty()) {
            Text(
                text = missingColumns.joinToString(", "),
                style = MaterialTheme.typography.bodySmall
            )
        }
        AppTextButton(text = stringResource(R.string.common_clear), onClick = onClear)
    }
}

@Composable
private fun StatusBadge(status: ImportRowStatus) {
    val cs = MaterialTheme.colorScheme
    when (status) {
        ImportRowStatus.NEW -> StatusChip(stringResource(R.string.expimp_status_new), cs.secondaryContainer, cs.onSecondaryContainer)
        ImportRowStatus.DUPLICATE -> StatusChip(stringResource(R.string.expimp_status_dup), cs.surfaceVariant, cs.onSurfaceVariant)
        ImportRowStatus.INVALID -> StatusChip(stringResource(R.string.expimp_status_invalid), cs.errorContainer, cs.onErrorContainer)
    }
}

private fun matchesFilter(status: ImportRowStatus, filter: PreviewStatusFilter): Boolean = when (filter) {
    PreviewStatusFilter.ALL -> true
    PreviewStatusFilter.NEW -> status == ImportRowStatus.NEW
    PreviewStatusFilter.DUPLICATE -> status == ImportRowStatus.DUPLICATE
    PreviewStatusFilter.INVALID -> status == ImportRowStatus.INVALID
}

private fun datasetTitleRes(ds: ExportDataset): Int = when (ds) {
    ExportDataset.STUDENTS -> R.string.expimp_ds_students
    ExportDataset.PAYMENTS -> R.string.expimp_ds_payments
    ExportDataset.ATTENDANCE -> R.string.expimp_ds_attendance
    ExportDataset.HOLIDAYS -> R.string.expimp_ds_holidays
    ExportDataset.PROGRESS -> R.string.expimp_ds_progress
    ExportDataset.MESSAGES -> R.string.expimp_ds_messages
}

private fun issueRes(issue: ImportIssue): Int = when (issue) {
    ImportIssue.MISSING_HEADERS -> R.string.expimp_issue_missing_headers
    ImportIssue.UNCLOSED_QUOTE -> R.string.expimp_issue_unclosed_quote
    ImportIssue.EMPTY_FILE -> R.string.expimp_issue_empty_file
    ImportIssue.MISSING_NAME -> R.string.expimp_issue_missing_name
    ImportIssue.NAME_TOO_LONG -> R.string.expimp_issue_name_too_long
    ImportIssue.INVALID_JOIN_DATE -> R.string.expimp_issue_invalid_join_date
    ImportIssue.INVALID_DOB -> R.string.expimp_issue_invalid_dob
    ImportIssue.INVALID_END_DATE -> R.string.expimp_issue_invalid_end_date
    ImportIssue.END_BEFORE_JOIN -> R.string.expimp_issue_end_before_join
    ImportIssue.INVALID_FEE -> R.string.expimp_issue_invalid_fee
    ImportIssue.PHONE_TOO_LONG -> R.string.expimp_issue_phone_too_long
    ImportIssue.GUARDIAN_TOO_LONG -> R.string.expimp_issue_guardian_too_long
    ImportIssue.GRADE_TOO_LONG -> R.string.expimp_issue_grade_too_long
    ImportIssue.SUBJECTS_TOO_LONG -> R.string.expimp_issue_subjects_too_long
    ImportIssue.NOTES_TOO_LONG -> R.string.expimp_issue_notes_too_long
    ImportIssue.INVALID_FEE_HISTORY -> R.string.expimp_issue_invalid_fee_history
    ImportIssue.DUPLICATE_EXISTING_STUDENT -> R.string.expimp_issue_dup_existing_student
    ImportIssue.DUPLICATE_IN_FILE_STUDENT -> R.string.expimp_issue_dup_in_file_student
    ImportIssue.MISSING_STUDENT -> R.string.expimp_issue_missing_student
    ImportIssue.STUDENT_NOT_FOUND -> R.string.expimp_issue_student_not_found
    ImportIssue.AMBIGUOUS_STUDENT -> R.string.expimp_issue_ambiguous_student
    ImportIssue.INVALID_PAYMENT_DATE -> R.string.expimp_issue_invalid_payment_date
    ImportIssue.INVALID_AMOUNT -> R.string.expimp_issue_invalid_amount
    ImportIssue.MISSING_MODE -> R.string.expimp_issue_missing_mode
    ImportIssue.MODE_TOO_LONG -> R.string.expimp_issue_mode_too_long
    ImportIssue.NOTE_TOO_LONG -> R.string.expimp_issue_note_too_long
    ImportIssue.DUPLICATE_EXISTING_PAYMENT -> R.string.expimp_issue_dup_existing_payment
    ImportIssue.DUPLICATE_IN_FILE_PAYMENT -> R.string.expimp_issue_dup_in_file_payment
    ImportIssue.INVALID_ATTENDANCE_DATE -> R.string.expimp_issue_invalid_att_date
    ImportIssue.INVALID_STATUS -> R.string.expimp_issue_invalid_status
    ImportIssue.DUPLICATE_EXISTING_ATTENDANCE -> R.string.expimp_issue_dup_existing_att
    ImportIssue.DUPLICATE_IN_FILE_ATTENDANCE -> R.string.expimp_issue_dup_in_file_att
}
