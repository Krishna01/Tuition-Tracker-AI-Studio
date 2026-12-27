package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!message.isNullOrBlank()) {
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { displayYear -= 1 },
                        enabled = displayYear > 1990
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.month_picker_prev_year)
                        )
                    }
                    Text(
                        displayYear.toString(),
                        style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(
                        onClick = { displayYear += 1 },
                        enabled = canGoNextYear
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.month_picker_next_year)
                        )
                    }
                }
                for (row in 0 until 3) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (col in 1..4) {
                            val m = row * 4 + col
                            val ym = YearMonthKey(displayYear, m)
                            val disabled = maxMonth != null && ym.isAfter(maxMonth)
                            FilterChip(
                                selected = selected == ym,
                                onClick = { selected = ym },
                                enabled = !disabled,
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
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("month_chip_${ym}")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selected) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("month_picker_confirm")
            ) {
                Text(confirmLabel)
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

/** Teacher Monthly Summary card: collected for month, total pending today, attendance %. */
@Composable
fun MonthlySummaryCard(
    vm: AppVM,
    students: List<Student>,
    payments: List<Payment>,
    attendance: List<Attendance>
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

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    IconButton(
                        onClick = { month = month.minusMonths(1) },
                        modifier = Modifier.testTag("summary_prev_month")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.summary_prev_month)
                        )
                    }
                    TextButton(
                        onClick = { showPicker = true },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .semantics { contentDescription = pickMonthDesc }
                            .testTag("summary_month_picker")
                    ) {
                        Icon(
                            Icons.Outlined.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("${month.shortMonthName()} ${month.year}")
                    }
                    IconButton(
                        onClick = { month = month.plusMonths(1) },
                        enabled = month.isBefore(currentMonth),
                        modifier = Modifier.testTag("summary_next_month")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.summary_next_month)
                        )
                    }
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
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
