package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppIconButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton

/** Reusable month picker dialog (year arrows + 12-month grid). */
@Composable
fun MonthPickerDialog(
    title: String,
    message: String? = null,
    initialMonth: YearMonthKey = YearMonthKey.now(),
    maxMonth: YearMonthKey? = null,
    confirmLabel: String = stringResource(R.string.common_ok),
    onConfirm: (YearMonthKey) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(initialMonth) { mutableStateOf(initialMonth) }
    var displayYear by remember(initialMonth) { mutableIntStateOf(initialMonth.year) }
    val canGoNextYear = maxMonth == null || displayYear < maxMonth.year

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = AppShapes.dialog,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                if (!message.isNullOrBlank()) {
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AppIconButton(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.month_picker_prev_year),
                        onClick = { displayYear -= 1 },
                        enabled = displayYear > 1990
                    )
                    Text(
                        displayYear.toString(),
                        style = MaterialTheme.typography.titleMedium
                    )
                    AppIconButton(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.month_picker_next_year),
                        onClick = { displayYear += 1 },
                        enabled = canGoNextYear
                    )
                }
                for (row in 0 until 3) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                    ) {
                        for (col in 1..4) {
                            val m = row * 4 + col
                            val ym = YearMonthKey(displayYear, m)
                            val disabled = maxMonth != null && ym.isAfter(maxMonth)
                            FilterChip(
                                selected = selected == ym,
                                onClick = { selected = ym },
                                enabled = !disabled,
                                shape = AppShapes.chip,
                                label = {
                                    Text(
                                        ym.shortMonthName(),
                                        maxLines = 1,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = AppSpacing.touchTarget)
                                    .testTag("month_chip_${ym}")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            AppTextButton(
                text = confirmLabel,
                onClick = { onConfirm(selected) },
                testTag = "month_picker_confirm"
            )
        },
        dismissButton = {
            AppTextButton(
                text = stringResource(R.string.common_cancel),
                onClick = onDismiss
            )
        }
    )
}

/** Teacher Monthly Summary card: collected for month, total pending today, attendance %. */
@Composable
fun MonthlySummaryCard(
    vm: AppVM,
    students: List<Student>,
    payments: List<Payment>,
    attendance: List<Attendance>,
    showFees: Boolean = true
) {
    val currentMonth = remember { YearMonthKey.now() }
    var month by remember { mutableStateOf(currentMonth) }
    var showPicker by remember { mutableStateOf(false) }
    val holidays by vm.holidays.collectAsState()
    val loadingAtt by vm.loadingSummaryAttendance.collectAsState()
    val attErr by vm.summaryAttendanceError.collectAsState()

    LaunchedEffect(month) { vm.loadAttendanceForAllStudentsMonth(month) }

    val summary = remember(month, students, payments, attendance, holidays) {
        monthlySummary(month, students, payments, attendance, holidays = holidays)
    }
    val pickMonthDesc = stringResource(R.string.summary_pick_month_desc)

    AppCard(contentPadding = PaddingValues(AppSpacing.lg)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                stringResource(R.string.summary_title),
                style = MaterialTheme.typography.titleMedium
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.summary_prev_month),
                    onClick = { month = month.minusMonths(1) },
                    testTag = "summary_prev_month"
                )
                AppTextButton(
                    text = "${month.shortMonthName()} ${month.year}",
                    onClick = { showPicker = true },
                    icon = Icons.Outlined.CalendarMonth,
                    testTag = "summary_month_picker",
                    modifier = Modifier.semantics { contentDescription = pickMonthDesc }
                )
                AppIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.summary_next_month),
                    onClick = { month = month.plusMonths(1) },
                    enabled = month.isBefore(currentMonth),
                    testTag = "summary_next_month"
                )
            }
        }

        if (loadingAtt) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (attErr != null) {
            ErrorBanner(attErr.orEmpty(), onRetry = { vm.loadAttendanceForAllStudentsMonth(month) })
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            if (showFees) {
                SummaryMetricTile(
                    icon = Icons.Outlined.Payments,
                    label = stringResource(R.string.summary_collected),
                    value = inr(summary.collected),
                    subtitle = "${month.shortMonthName()} ${month.year}",
                    highlight = false,
                    modifier = Modifier.weight(1f)
                )
                SummaryMetricTile(
                    icon = Icons.Outlined.PendingActions,
                    label = stringResource(R.string.summary_pending_today),
                    value = inr(summary.pendingToday),
                    subtitle = null,
                    highlight = summary.pendingToday > 0,
                    modifier = Modifier.weight(1f)
                )
            }
            SummaryMetricTile(
                icon = Icons.Outlined.CheckCircle,
                label = stringResource(R.string.summary_attendance),
                value = summary.attendancePct?.let { "$it%" } ?: "–",
                subtitle = if (summary.attendanceTotal == 0) {
                    stringResource(R.string.summary_no_attendance)
                } else {
                    stringResource(R.string.summary_attendance_ratio, summary.presentCount, summary.attendanceTotal)
                },
                highlight = false,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showPicker) {
        MonthPickerDialog(
            title = stringResource(R.string.month_picker_title),
            initialMonth = month,
            maxMonth = currentMonth,
            onConfirm = { picked ->
                month = picked
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun SummaryMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    subtitle: String?,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (highlight) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val fg = if (highlight) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
    val subFg = fg.copy(alpha = 0.78f)
    Surface(
        modifier = modifier,
        color = bg,
        shape = AppShapes.button
    ) {
        Column(
            Modifier.padding(AppSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (highlight) fg else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = subFg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
