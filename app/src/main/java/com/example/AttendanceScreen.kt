package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppDateField
import com.example.ui.AppPrimaryButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton

@Composable
fun AttendanceScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
    val students by vm.students.collectAsState()
    val att by vm.attendance.collectAsState()
    val holidays by vm.holidays.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    var tab by remember { mutableIntStateOf(0) }

    val loading = vm.isLoading(loaded, errors, "students", "attendance")
    val err = vm.errorFor(errors, "students", "attendance")

    if (loading && students.isEmpty() && att.isEmpty()) {
        LoadingView(stringResource(R.string.att_loading))
        return
    }
    if (err != null && students.isEmpty() && att.isEmpty()) {
        ErrorView(err, onRetry = { vm.retrySync() })
        return
    }

    Column(Modifier.fillMaxSize()) {
        if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() }, modifier = Modifier.padding(AppSpacing.lg, AppSpacing.md, AppSpacing.lg, 0.dp))
        if (teacher) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.att_tab_mark)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.att_tab_history)) })
            }
        }
        if (teacher && tab == 0) MarkDay(vm, students, att, holidays) else AttendanceHistory(vm, students, att, holidays, user)
    }
}

@Composable
private fun MarkDay(vm: AppVM, students: List<Student>, att: List<Attendance>, holidays: List<Holiday>) {
    var date by remember { mutableStateOf(today()) }
    var batch by remember { mutableStateOf<String?>(null) }
    val loadingHist by vm.loadingAttendanceHistory.collectAsState()
    val histErr by vm.attendanceHistoryError.collectAsState()
    LaunchedEffect(date) { vm.loadAttendanceDate(date) }
    val holiday = holidays.find { it.date == date }
    val isHoliday = holiday != null
    val onDay = students.filter { isActive(it, date) }
    val batches = onDay.map { it.batchTime }.filter { it.isNotBlank() }.distinct().sorted()
    val list = onDay.filter { batch == null || it.batchTime == batch }
    val present = list.count { s -> att.any { it.studentId == s.id && it.date == date && it.present } }
    val absent = list.count { s -> att.any { it.studentId == s.id && it.date == date && !it.present } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        item { AppDateField(stringResource(R.string.att_date_label), date, { date = it }) }
        if (holiday != null) {
            item {
                AppCard(
                    modifier = Modifier.testTag("attendance_holiday_banner"),
                    containerColor = GoldContainer,
                    contentColor = OnGoldContainer,
                    contentPadding = PaddingValues(AppSpacing.md)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                        Icon(Icons.Outlined.BeachAccess, contentDescription = null, tint = OnGoldContainer)
                        Column {
                            Text(
                                stringResource(R.string.att_holiday_banner, holiday.title),
                                style = MaterialTheme.typography.titleSmall,
                                color = OnGoldContainer
                            )
                            Text(
                                stringResource(R.string.att_holiday_disabled_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = OnGoldContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }
        if (loadingHist) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (histErr != null) {
            item { ErrorBanner(histErr.orEmpty(), onRetry = { vm.loadAttendanceDate(date) }) }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                StatCard(stringResource(R.string.att_present), present.toString(), Modifier.weight(1f))
                StatCard(stringResource(R.string.att_absent), absent.toString(), Modifier.weight(1f))
                StatCard(stringResource(R.string.att_not_marked), (list.size - present - absent).toString(), Modifier.weight(1f))
            }
        }
        if (batches.size > 1) item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                FilterChip(
                    batch == null,
                    { batch = null },
                    shape = AppShapes.chip,
                    label = { Text(stringResource(R.string.att_all_batches)) },
                    modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
                )
                batches.forEach { b ->
                    FilterChip(
                        batch == b,
                        { batch = b },
                        shape = AppShapes.chip,
                        label = { Text(batchLabel(b)) },
                        modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
                    )
                }
            }
        }
        val unmarkedIds = list.filter { s -> att.none { it.studentId == s.id && it.date == date } }.map { it.id }
        item {
            AppPrimaryButton(
                text = stringResource(R.string.att_mark_all_present),
                onClick = { vm.markAllPresent(unmarkedIds, date) },
                enabled = !isHoliday && !loadingHist && histErr == null && unmarkedIds.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (list.isEmpty()) item {
            EmptyView(
                icon = Icons.Outlined.CalendarMonth,
                title = stringResource(R.string.att_no_active_title),
                subtitle = stringResource(R.string.att_no_active_sub)
            )
        }
        items(list, key = { it.id }) { s ->
            val rec = att.find { it.studentId == s.id && it.date == date }
            AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleMedium)
                        if (batchLabel(s.batchTime).isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(batchLabel(s.batchTime), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    FilterChip(
                        selected = rec?.present == true,
                        onClick = { vm.setAttendance(s.id, date, if (rec?.present == true) null else true) },
                        enabled = !isHoliday,
                        shape = AppShapes.chip,
                        label = { Text(stringResource(R.string.att_present)) },
                        modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
                    )
                    Spacer(Modifier.width(AppSpacing.sm))
                    FilterChip(
                        selected = rec?.present == false,
                        onClick = { vm.setAttendance(s.id, date, if (rec?.present == false) null else false) },
                        enabled = !isHoliday,
                        shape = AppShapes.chip,
                        label = { Text(stringResource(R.string.att_absent)) },
                        modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
                    )
                }
            }
        }
    }
}

@Composable
private fun AttendanceHistory(vm: AppVM, students: List<Student>, att: List<Attendance>, holidays: List<Holiday>, user: User) {
    val teacher = user.role == "TEACHER" || user.allKids
    var sel by remember { mutableStateOf<String?>(null) }
    val currentMonth = remember { YearMonthKey.now() }
    var month by remember { mutableStateOf(currentMonth) }
    val loadingHist by vm.loadingAttendanceHistory.collectAsState()
    val histErr by vm.attendanceHistoryError.collectAsState()
    val sid = if (teacher) (sel ?: students.firstOrNull()?.id) else user.studentId
    if (sid == null) {
        EmptyView(
            icon = Icons.Outlined.CalendarMonth,
            title = stringResource(R.string.att_no_student_title),
            subtitle = stringResource(R.string.att_no_student_sub)
        )
        return
    }
    LaunchedEffect(sid, month) { vm.loadAttendanceMonth(sid, month) }
    val holidayByDate = remember(holidays) { holidays.associateBy { it.date } }
    val monthHolidays = remember(holidays, month) {
        holidays.filter { it.date.startsWith("${month}-") }.sortedBy { it.date }
    }
    val recs = att.filter { it.studentId == sid }
    val byDate = recs.associateBy { it.date }
    val monthRecs = nonHolidayAttendance(recs.filter { it.date.startsWith(month.toString()) }, holidays)
    val present = monthRecs.count { it.present }
    val total = monthRecs.size
    val pct = if (total == 0) 0f else present.toFloat() / total
    val recentRecs = nonHolidayAttendance(recs.filter { it.date >= vm.attendanceWindowCutoff }, holidays)
    val recentSummary = if (recentRecs.isEmpty()) "–" else "${recentRecs.count { it.present } * 100 / recentRecs.size}%"
    val offset = month.firstDayOfWeekOffset()
    val days = month.lengthOfMonth()
    val weeks = (offset + days + 6) / 7
    val success = SuccessColor
    val onSuccess = OnSuccessColor
    val presentLabel = stringResource(R.string.att_present)
    val absentLabel = stringResource(R.string.att_absent)
    val notMarkedLabel = stringResource(R.string.att_not_marked)
    val holidayLabel = stringResource(R.string.att_holiday_legend)
    val weekdays = listOf(
        stringResource(R.string.att_weekday_sun),
        stringResource(R.string.att_weekday_mon),
        stringResource(R.string.att_weekday_tue),
        stringResource(R.string.att_weekday_wed),
        stringResource(R.string.att_weekday_thu),
        stringResource(R.string.att_weekday_fri),
        stringResource(R.string.att_weekday_sat)
    )
    val ringDesc = stringResource(R.string.att_ring_desc, (pct * 100).toInt())

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        if (teacher) item { StudentPicker(students, sid, false) { sel = it } }
        if (loadingHist) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (histErr != null) {
            item { ErrorBanner(histErr.orEmpty(), onRetry = { vm.loadAttendanceMonth(sid, month) }) }
        }
        item {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { pct },
                            modifier = Modifier.size(72.dp).semantics { contentDescription = ringDesc },
                            strokeWidth = 8.dp,
                            color = success,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        Text("${(pct * 100).toInt()}%", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.width(AppSpacing.lg))
                    Column {
                        Text("${month.fullMonthName()} ${month.year}", style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.att_month_summary, present, total - present, total))
                        Text(stringResource(R.string.att_last_60_days, recentSummary), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppTextButton(
                    text = stringResource(R.string.att_previous),
                    onClick = { month = month.minusMonths(1) },
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { month = month.plusMonths(1) },
                    enabled = month.isBefore(currentMonth),
                    shape = AppShapes.button,
                    modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
                ) {
                    Text(stringResource(R.string.att_next), style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth()) {
                weekdays.forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items((0 until weeks).toList()) { w ->
            Row(Modifier.fillMaxWidth()) {
                for (c in 0..6) {
                    val day = w * 7 + c - offset + 1
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (day in 1..days) {
                            val ds = month.isoDay(day)
                            val h = holidayByDate[ds]
                            val r = byDate[ds]
                            val stateLabel = when {
                                h != null -> holidayLabel
                                r?.present == true -> presentLabel
                                r != null -> absentLabel
                                else -> notMarkedLabel
                            }
                            val bg = when {
                                h != null -> GoldContainer
                                r?.present == true -> success
                                r != null -> MaterialTheme.colorScheme.error
                                else -> Color.Transparent
                            }
                            val fg = when {
                                h != null -> OnGoldContainer
                                r?.present == true -> onSuccess
                                r != null -> MaterialTheme.colorScheme.onError
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            val cellDesc = if (h != null) {
                                stringResource(R.string.att_day_cell_holiday_desc, month.fullMonthName(), day, h.title)
                            } else {
                                stringResource(R.string.att_day_cell_desc, month.fullMonthName(), day, stateLabel)
                            }
                            var m = Modifier.fillMaxSize().clip(CircleShape).background(bg)
                            if (ds == today()) m = m.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            Box(
                                m.semantics { contentDescription = cellDesc },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("$day", color = fg, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(success, presentLabel)
                LegendDot(MaterialTheme.colorScheme.error, absentLabel)
                LegendDot(GoldContainer, holidayLabel)
                LegendDot(MaterialTheme.colorScheme.outlineVariant, notMarkedLabel)
            }
        }
        if (monthHolidays.isNotEmpty()) {
            items(monthHolidays, key = { "hol_${it.id}" }) { h ->
                AppCard(
                    containerColor = GoldContainer.copy(alpha = 0.5f),
                    contentColor = OnGoldContainer,
                    contentPadding = PaddingValues(AppSpacing.md)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                        Icon(Icons.Outlined.BeachAccess, contentDescription = null, tint = OnGoldContainer, modifier = Modifier.size(18.dp))
                        Text(
                            "${prettyDayMonth(h.date)} • ${h.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnGoldContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
