package com.example

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun Dashboard(vm: AppVM, user: User, go: (String) -> Unit) {
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val att by vm.attendance.collectAsState()
    val presence by vm.presence.collectAsState()
    val chats by vm.chats.collectAsState()
    val claims by vm.claims.collectAsState()
    val anns by vm.announcements.collectAsState()
    val hw by vm.homework.collectAsState()
    val holidays by vm.holidays.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()

    val loading = vm.isLoading(loaded, errors, "students", "payments", "attendance")
    val err = vm.errorFor(errors, "students", "payments", "attendance")

    if (loading && students.isEmpty()) {
        LoadingView(stringResource(R.string.dash_loading))
        return
    }
    if (err != null && students.isEmpty()) {
        ErrorView(err, onRetry = { vm.retrySync() })
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() })
        Text(stringResource(R.string.dash_hello, user.name), style = MaterialTheme.typography.headlineSmall)
        if (user.role == "TEACHER") {
            TeacherHome(vm, students, pays, att, presence, claims, holidays, go)
        } else {
            ChildPicker(vm, user, students, showAddWhenSingle = true)
            ParentHome(vm, user, students, pays, att, presence, chats, anns, hw, holidays, go)
        }
    }
}

@Composable
private fun ShortcutTile(
    icon: ImageVector,
    title: String,
    detail: String,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier
            .aspectRatio(1f)
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClickLabel = stringResource(R.string.dash_open_action, title), onClick = onClick)
    ) {
        Column(
            Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)
            Text(
                detail,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TeacherHome(
    vm: AppVM,
    students: List<Student>,
    pays: List<Payment>,
    att: List<Attendance>,
    presence: List<Presence>,
    claims: List<PaymentClaim>,
    holidays: List<Holiday>,
    go: (String) -> Unit
) {
    if (students.isEmpty()) {
        EmptyView(
            icon = Icons.Outlined.School,
            title = stringResource(R.string.dash_welcome_title),
            subtitle = stringResource(R.string.dash_welcome_subtitle),
            actionLabel = stringResource(R.string.nav_add_student),
            onAction = { go("students") }
        )
        return
    }
    val active = students.filter { isActive(it) }
    val day = today()
    val todayHoliday = holidays.find { it.date == day }
    val present = active.count { s -> att.any { it.studentId == s.id && it.date == day && it.present } }
    val marked = active.count { s -> att.any { it.studentId == s.id && it.date == day } }
    val inClass = active.count { s ->
        currentPresence(presence.find { it.id == s.id }, s.batchTime)?.let { it.entryAt != null && it.exitAt == null } == true
    }
    val pendingClaims = claims.count { it.status == "PENDING" }
    val thisMonth = remember { YearMonthKey.now() }
    val breakdown = remember(students, pays, thisMonth) { feeBreakdownAll(students, pays, thisMonth) }
    val allTimeReceived = remember(pays) { pays.sumOf { it.amount } }

    if (todayHoliday != null) {
        Card(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClickLabel = stringResource(R.string.dash_open_action, stringResource(R.string.nav_holidays))) { go("holidays") },
            colors = CardDefaults.cardColors(containerColor = GoldContainer)
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.BeachAccess, contentDescription = null, tint = OnGoldContainer)
                Text(
                    stringResource(R.string.att_holiday_banner, todayHoliday.title),
                    style = MaterialTheme.typography.titleSmall,
                    color = OnGoldContainer
                )
            }
        }
    }

    if (pendingClaims > 0) {
        Card(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClickLabel = stringResource(R.string.dash_review_claims_action)) { go("payment") },
            colors = CardDefaults.cardColors(containerColor = GoldContainer)
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.CreditCard, contentDescription = null, tint = OnGoldContainer)
                Text(
                    stringResource(
                        if (pendingClaims == 1) R.string.dash_pending_claim_one else R.string.dash_pending_claim_many,
                        pendingClaims
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = OnGoldContainer
                )
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShortcutTile(
            Icons.Outlined.CalendarMonth,
            stringResource(R.string.nav_attendance),
            when {
                todayHoliday != null -> stringResource(R.string.att_holiday_tile)
                marked == 0 -> stringResource(R.string.dash_att_not_marked)
                else -> stringResource(R.string.dash_att_present_of, present, active.size)
            },
            Modifier.weight(1f)
        ) { go("attendance") }
        ShortcutTile(
            Icons.Outlined.MeetingRoom,
            stringResource(R.string.nav_presence),
            stringResource(R.string.dash_in_class_now, inClass),
            Modifier.weight(1f)
        ) { go("presence") }
        ShortcutTile(
            Icons.Outlined.School,
            stringResource(R.string.nav_students),
            stringResource(R.string.dash_students_active, active.size),
            Modifier.weight(1f)
        ) { go("students") }
    }
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(Modifier.weight(1f).fillMaxHeight().testTag("teacher_received_card")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.dash_received_in_month, thisMonth.shortMonthName()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(inr(breakdown.paidThisMonth), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.dash_received_all_time, inr(allTimeReceived)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Card(Modifier.weight(1f).fillMaxHeight().testTag("teacher_pending_card")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.dash_total_pending_today),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(inr(breakdown.totalPending), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.dash_earlier_months_amount, inr(breakdown.earlierDue)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.dash_this_month_amount, inr(breakdown.thisMonthDue)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    MonthlySummaryCard(vm, students, pays, att)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.dash_fee_trend_title), style = MaterialTheme.typography.titleMedium)
            TrendChart(pays)
        }
    }

    val birthdays = birthdaysToday(students)
    val upcoming = upcomingBirthdays(students).take(3)
    val bdayBg = if (birthdays.isNotEmpty()) GoldContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val bdayFg = if (birthdays.isNotEmpty()) OnGoldContainer else MaterialTheme.colorScheme.onSurface
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = bdayBg)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Cake, contentDescription = null, tint = bdayFg, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.dash_birthdays_title), style = MaterialTheme.typography.titleMedium, color = bdayFg)
            }
            if (birthdays.isEmpty()) Text(stringResource(R.string.dash_no_birthdays_today), color = bdayFg)
            birthdays.forEach { (s, age) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(s.name, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(s.name, style = MaterialTheme.typography.titleSmall, color = bdayFg)
                        Text(stringResource(R.string.dash_turns_today, age), style = MaterialTheme.typography.labelMedium, color = bdayFg.copy(alpha = 0.8f))
                    }
                }
            }
            if (upcoming.isNotEmpty()) {
                HorizontalDivider()
                Text(stringResource(R.string.dash_upcoming_birthdays), style = MaterialTheme.typography.labelMedium, color = bdayFg.copy(alpha = 0.8f))
                upcoming.forEach { (s, dateIso, age) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(s.name, 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleSmall, color = bdayFg)
                            Text(stringResource(R.string.dash_turns_age, age), style = MaterialTheme.typography.labelMedium, color = bdayFg.copy(alpha = 0.8f))
                        }
                        Text(prettyDayMonth(dateIso), style = MaterialTheme.typography.titleSmall, color = bdayFg)
                    }
                }
            } else {
                Text(stringResource(R.string.dash_no_upcoming_birthdays), style = MaterialTheme.typography.labelMedium, color = bdayFg.copy(alpha = 0.8f))
            }
        }
    }
}

@Composable
private fun ParentHome(
    vm: AppVM,
    user: User,
    students: List<Student>,
    pays: List<Payment>,
    att: List<Attendance>,
    presence: List<Presence>,
    chats: List<Chat>,
    anns: List<Announcement>,
    hw: List<Homework>,
    holidays: List<Holiday>,
    go: (String) -> Unit
) {
    if (user.allKids) {
        AllKidsHome(vm, user, students, pays, att, presence, chats, anns, hw, holidays, go)
        return
    }
    val s = students.find { it.id == user.studentId }
    if (s == null) {
        EmptyView(
            icon = Icons.Outlined.PersonOff,
            title = stringResource(R.string.dash_no_student_linked),
            subtitle = stringResource(R.string.dash_no_student_linked_sub)
        )
        return
    }
    val breakdown = remember(s, pays) { feeBreakdown(s, pays) }
    val due = breakdown.totalPending
    val mine = nonHolidayAttendance(att.filter { it.studentId == s.id }, holidays)
    val pct = if (mine.isEmpty()) "–" else "${mine.count { it.present } * 100 / mine.size}%"
    val pr = currentPresence(presence.find { it.id == s.id }, s.batchTime)
    val status = when {
        pr?.exitAt != null -> stringResource(R.string.presence_left_at, clockText(pr.exitAt))
        pr?.entryAt != null -> stringResource(R.string.presence_in_class_since, clockText(pr.entryAt))
        else -> stringResource(R.string.presence_not_arrived)
    }
    ParentFeeBreakdownCard(
        headerLabel = stringResource(R.string.dash_total_pending),
        breakdown = breakdown,
        onPayNow = { go("fees") }
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShortcutTile(
            Icons.Outlined.CalendarMonth,
            stringResource(R.string.nav_attendance),
            if (mine.isEmpty()) stringResource(R.string.dash_no_records_yet) else stringResource(R.string.dash_att_pct_absent, pct, mine.count { !it.present }),
            Modifier.weight(1f)
        ) { go("attendance") }
        ShortcutTile(Icons.Outlined.MeetingRoom, stringResource(R.string.nav_presence), status, Modifier.weight(1f)) { go("presence") }
        ShortcutTile(Icons.Outlined.Person, stringResource(R.string.dash_profile_tile), s.name, Modifier.weight(1f)) { go("profile") }
    }
    val chat = chats.find { it.id == s.id }
    if (chat != null && chat.unreadFor("PARENT")) {
        Card(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClickLabel = stringResource(R.string.dash_open_msg_action)) { go("chat") }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(stringResource(R.string.dash_new_msg_teacher), style = MaterialTheme.typography.titleSmall)
                    Text(chat.lastText, maxLines = 2)
                }
            }
        }
    }
    NewsCards(listOf(s), anns, hw, holidays, go)
}

@Composable
private fun NewsCards(kids: List<Student>, anns: List<Announcement>, hw: List<Homework>, holidays: List<Holiday>, go: (String) -> Unit) {
    val ids = kids.map { it.id }
    val sevenAgo = remember { daysAgoIso(7) }
    val fourteenAgo = remember { daysAgoIso(14) }
    val todayIso = remember { today() }
    holidays.filter { it.date >= todayIso }.minByOrNull { it.date }?.let { h ->
        Card(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClickLabel = stringResource(R.string.dash_open_action, stringResource(R.string.nav_holidays))) { go("holidays") },
            colors = CardDefaults.cardColors(containerColor = GoldContainer)
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.BeachAccess, contentDescription = null, tint = OnGoldContainer)
                Text(
                    stringResource(
                        if (h.date == todayIso) R.string.att_holiday_banner else R.string.dash_next_holiday,
                        h.title,
                        prettyDate(h.date)
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = OnGoldContainer
                )
            }
        }
    }
    anns.firstOrNull { a ->
        (a.audience == "ALL" || kids.any { a.visibleTo(it) }) &&
            (if (a.validUntil.isNotBlank()) a.validUntil >= today() else a.date >= sevenAgo)
    }?.let { a ->
        Card(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClickLabel = stringResource(R.string.dash_open_announcements_action)) { go("announcements") }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(a.title, style = MaterialTheme.typography.titleSmall)
                    Text(prettyDate(a.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    hw.firstOrNull {
        it.studentId in ids && it.uploadedBy == "Teacher" &&
            (it.dueDate >= today() || it.date >= fourteenAgo)
    }?.let { h ->
        Card(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClickLabel = stringResource(R.string.dash_open_homework_action)) { go("homework") }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(fileIcon(h.mime, h.fileName), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(stringResource(R.string.dash_latest_homework, h.title), style = MaterialTheme.typography.titleSmall)
                    if (h.dueDate.isNotBlank()) Text(stringResource(R.string.dash_due_date, prettyDate(h.dueDate)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Summary of every child on one screen (parent chose "All children"). */
@Composable
private fun AllKidsHome(
    vm: AppVM,
    user: User,
    students: List<Student>,
    pays: List<Payment>,
    att: List<Attendance>,
    presence: List<Presence>,
    chats: List<Chat>,
    anns: List<Announcement>,
    hw: List<Homework>,
    holidays: List<Holiday>,
    go: (String) -> Unit
) {
    val kids = students.filter { it.id in user.children() }
    val breakdown = remember(kids, pays) { feeBreakdownAll(kids, pays) }
    ParentFeeBreakdownCard(
        headerLabel = stringResource(R.string.dash_fees_all_children),
        breakdown = breakdown,
        onPayNow = { go("fees") }
    )
    kids.forEach { k ->
        val d = feeStat(k, pays).due.coerceAtLeast(0.0)
        val mine = nonHolidayAttendance(att.filter { it.studentId == k.id }, holidays)
        val pct = if (mine.isEmpty()) "–" else "${mine.count { it.present } * 100 / mine.size}%"
        val pr = currentPresence(presence.find { it.id == k.id }, k.batchTime)
        val status = when {
            pr?.exitAt != null -> stringResource(R.string.presence_left_at, clockText(pr.exitAt))
            pr?.entryAt != null -> stringResource(R.string.presence_in_class_since, clockText(pr.entryAt))
            else -> stringResource(R.string.presence_not_arrived)
        }
        Card(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClickLabel = stringResource(R.string.dash_switch_child_action, k.name)) { vm.selectChild(k.id) }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(k.name, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(k.name, style = MaterialTheme.typography.titleMedium)
                    Text(status, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.dash_att_pct_only, pct), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (d > 0) StatusChip(stringResource(R.string.status_due_amount, inr(d)), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                else StatusChip(stringResource(R.string.status_paid), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
    chats.firstOrNull { it.unreadFor("PARENT") }?.let { c ->
        Card(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClickLabel = stringResource(R.string.dash_open_msg_action)) { go("chat") }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(stringResource(R.string.dash_new_msg_teacher), style = MaterialTheme.typography.titleSmall)
                    Text("${kids.find { it.id == c.id }?.name ?: ""}: ${c.lastText}", maxLines = 2)
                }
            }
        }
    }
    NewsCards(kids, anns, hw, holidays, go)
}

@Composable
fun StudentList(vm: AppVM, onAdd: () -> Unit, onOpen: (String) -> Unit) {
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }
    val withFee = students.map { it to feeStat(it, pays) }
    val dueCount = withFee.count { (s, f) -> isActive(s) && f.due > 0 }
    val activeCount = students.count { isActive(it) }
    val list = withFee.filter { (s, f) ->
        s.name.contains(q, ignoreCase = true) && when (filter) {
            "DUE" -> isActive(s) && f.due > 0
            "ACTIVE" -> isActive(it = s)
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
            else -> Column(Modifier.padding(16.dp)) {
                if (err != null) {
                    ErrorBanner(err, onRetry = { vm.retrySync() }, modifier = Modifier.padding(bottom = 8.dp))
                }
                OutlinedTextField(q, { q = it }, label = { Text(stringResource(R.string.students_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(filter == "ALL", { filter = "ALL" }, label = { Text(stringResource(R.string.students_filter_all, students.size)) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                    FilterChip(filter == "DUE", { filter = "DUE" }, label = { Text(stringResource(R.string.students_filter_due, dueCount)) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                    FilterChip(filter == "ACTIVE", { filter = "ACTIVE" }, label = { Text(stringResource(R.string.students_filter_active, activeCount)) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                    FilterChip(filter == "ENDED", { filter = "ENDED" }, label = { Text(stringResource(R.string.students_filter_ended, students.size - activeCount)) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                }
                if (students.isEmpty()) {
                    EmptyView(
                        icon = Icons.Outlined.Group,
                        title = stringResource(R.string.students_empty_title),
                        subtitle = stringResource(R.string.students_empty_sub),
                        actionLabel = stringResource(R.string.nav_add_student),
                        onAction = onAdd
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
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.first.id }) { (s, f) ->
                        val classText = s.grade.takeIf { it.isNotBlank() }?.let { stringResource(R.string.audience_class, it) }
                        Card(
                            Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(onClickLabel = stringResource(R.string.students_edit_action, s.name)) { onOpen(s.id) }
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(s.name, 48.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, style = MaterialTheme.typography.titleMedium)
                                    val sub = listOfNotNull(
                                        classText,
                                        s.subjects.takeIf { it.isNotBlank() }
                                    ).joinToString(" • ")
                                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium)
                                    if (batchLabel(s.batchTime).isNotBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(batchLabel(s.batchTime), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                                when {
                                    !isActive(s) -> StatusChip(stringResource(R.string.status_ended), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                    f.due > 0 -> StatusChip(stringResource(R.string.status_due_amount, inr(f.due)), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                                    else -> StatusChip(stringResource(R.string.status_paid), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add_student_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.nav_add_student))
        }
    }
}

private fun isActive(it: Student): Boolean = isActive(s = it)

@Composable
private fun ParentFeeBreakdownCard(
    headerLabel: String,
    breakdown: FeeBreakdown,
    onPayNow: () -> Unit
) {
    val due = breakdown.totalPending
    val bg = if (due > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val fg = if (due > 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    Card(
        Modifier.fillMaxWidth().testTag("parent_fee_breakdown_card"),
        colors = CardDefaults.cardColors(containerColor = bg)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(headerLabel, style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.85f))
                    Text(
                        if (due > 0) stringResource(R.string.dash_amount_pending, inr(due)) else stringResource(R.string.dash_all_fees_paid),
                        style = MaterialTheme.typography.titleLarge,
                        color = fg
                    )
                }
                if (due > 0) {
                    Button(
                        onClick = onPayNow,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(stringResource(R.string.dash_pay_now))
                    }
                }
            }
            HorizontalDivider(color = fg.copy(alpha = 0.16f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.dash_earlier_months), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
                    Text(inr(breakdown.earlierDue), style = MaterialTheme.typography.titleSmall, color = fg)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.dash_this_month), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
                    Text(inr(breakdown.thisMonthDue), style = MaterialTheme.typography.titleSmall, color = fg)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.dash_paid_this_month), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
                    Text(inr(breakdown.paidThisMonth), style = MaterialTheme.typography.titleSmall, color = fg)
                }
            }
            Text(
                stringResource(R.string.dash_oldest_first_note),
                style = MaterialTheme.typography.labelSmall,
                color = fg.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun FormSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentForm(vm: AppVM, id: String?, done: () -> Unit) {
    val students by vm.students.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    val ex = students.find { it.id == id }

    val ctx = LocalContext.current
    val formTitle = stringResource(if (id == null) R.string.nav_add_student else R.string.nav_edit_student)

    if (id != null && ex == null) {
        val loading = vm.isLoading(loaded, errors, "students")
        val err = vm.errorFor(errors, "students")
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(formTitle) },
                actions = {
                    IconButton(onClick = done, modifier = Modifier.testTag("cancel_student_button")) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_cancel))
                    }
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
    var err by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var pendingFeeChange by remember { mutableStateOf<Double?>(null) }
    val fw = Modifier.fillMaxWidth()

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
        if (hasChanges) confirmDiscard = true else done()
    }

    val onSave: () -> Unit = {
        val f = fee.toDoubleOrNull()
        when {
            name.isBlank() -> err = ctx.getString(R.string.student_err_name)
            f == null || f < 0.0 -> err = ctx.getString(R.string.student_err_fee)
            end.isNotBlank() && end < join -> err = ctx.getString(R.string.student_err_end_date)
            ex != null && kotlin.math.abs(f - ex.monthlyFee) > 0.001 -> {
                err = null
                pendingFeeChange = f
            }
            else -> {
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
                )
                done()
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
                IconButton(
                    onClick = onSave,
                    modifier = Modifier.testTag("save_student_button")
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = stringResource(R.string.common_save)
                    )
                }
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("cancel_student_button")
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.common_cancel)
                    )
                }
                if (ex != null) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("student_more_menu")
                        ) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.student_more_options)
                            )
                        }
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
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            FormSection(stringResource(R.string.student_section_basic)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.student_name)) }, modifier = fw, singleLine = true)
                OutlinedTextField(grade, { grade = it }, label = { Text(stringResource(R.string.student_grade)) }, modifier = fw, singleLine = true)
                OutlinedTextField(subjects, { subjects = it }, label = { Text(stringResource(R.string.student_subjects)) }, modifier = fw, singleLine = true)
                DateField(stringResource(R.string.student_dob_opt), dob, { dob = it }, allowClear = true)
            }
            FormSection(stringResource(R.string.student_section_batch)) {
                TimeField(stringResource(R.string.student_batch_time_opt), batch, { batch = it })
                Text(stringResource(R.string.student_batch_hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                DateField(stringResource(R.string.student_joining_date), join, { join = it })
                DateField(stringResource(R.string.student_ending_date), end, { end = it }, allowClear = true)
            }
            FormSection(stringResource(R.string.student_section_fees)) {
                OutlinedTextField(
                    fee, { fee = it }, label = { Text(stringResource(R.string.student_fee_per_month)) }, modifier = fw, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                if (ex != null && ex.feeHistory.isNotEmpty()) {
                    Text(
                        "${stringResource(R.string.student_fee_history_label)}: ${formatFeeHistorySummary(ex.feeHistory)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FormSection(stringResource(R.string.student_section_guardian)) {
                OutlinedTextField(guardian, { guardian = it }, label = { Text(stringResource(R.string.student_guardian_name)) }, modifier = fw, singleLine = true)
                OutlinedTextField(
                    phone, { phone = it }, label = { Text(stringResource(R.string.student_phone)) }, modifier = fw, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
            }
            FormSection(stringResource(R.string.student_section_notes)) {
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.student_notes)) }, modifier = fw, minLines = 2)
            }
            if (ex != null) {
                FormSection(stringResource(R.string.student_section_code)) {
                    if (ex.parentCode.isBlank()) {
                        Text(stringResource(R.string.student_no_code_yet))
                        OutlinedButton(onClick = { vm.newParentCode(ex) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                            Text(stringResource(R.string.student_generate_code))
                        }
                    } else {
                        Text(codeLabel(ex.parentCode), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.student_code_hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                                        Intent.EXTRA_TEXT,
                                        ctx.getString(R.string.student_share_code_text, ex.name, codeLabel(ex.parentCode))
                                    )
                                    ctx.startActivity(Intent.createChooser(i, ctx.getString(R.string.student_share_code_chooser)))
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) { Text(stringResource(R.string.student_share_code)) }
                            OutlinedButton(onClick = { vm.newParentCode(ex) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(stringResource(R.string.student_new_code))
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.student_discard_title)) },
            text = { Text(stringResource(R.string.student_discard_body)) },
            confirmButton = {
                TextButton(
                    onClick = { confirmDiscard = false; done() },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_discard_button")
                ) { Text(stringResource(R.string.student_discard_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDiscard = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.student_keep_editing)) }
            }
        )
    }
    if (confirmDelete && ex != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.student_delete_title, ex.name)) },
            text = { Text(stringResource(R.string.student_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = { vm.deleteStudent(ex); confirmDelete = false; done() },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDelete = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_cancel)) }
            }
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
                    )
                    pendingFeeChange = null
                    done()
                },
                onDismiss = { pendingFeeChange = null }
            )
        }
    }
}

@Composable
fun Profile(vm: AppVM, user: User) {
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val att by vm.attendance.collectAsState()
    val holidays by vm.holidays.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    var showEdit by remember { mutableStateOf(false) }

    val loading = vm.isLoading(loaded, errors, "students", "payments", "attendance")
    val err = vm.errorFor(errors, "students", "payments", "attendance")

    val ctx = LocalContext.current

    if (loading && students.isEmpty()) {
        LoadingView(stringResource(R.string.profile_loading))
        return
    }
    if (err != null && students.isEmpty()) {
        ErrorView(err, onRetry = { vm.retrySync() })
        return
    }

    if (user.allKids) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() })
            ChildPicker(vm, user, students)
            EmptyView(
                icon = Icons.Outlined.Person,
                title = stringResource(R.string.profile_choose_child_title),
                subtitle = stringResource(R.string.profile_choose_child_sub)
            )
        }
        return
    }
    val s = students.find { it.id == user.studentId }
    if (s == null) {
        EmptyView(
            icon = Icons.Outlined.PersonOff,
            title = stringResource(R.string.dash_no_student_linked),
            subtitle = stringResource(R.string.dash_no_student_linked_sub)
        )
        return
    }
    val due = feeStat(s, pays).due.coerceAtLeast(0.0)
    val mine = nonHolidayAttendance(att.filter { it.studentId == s.id }, holidays)
    val pct = if (mine.isEmpty()) "–" else "${mine.count { it.present } * 100 / mine.size}%"
    val initials = s.name.trim().split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    val classText = s.grade.takeIf { it.isNotBlank() }?.let { stringResource(R.string.audience_class, it) }
    val sub = listOfNotNull(classText, s.subjects.takeIf { it.isNotBlank() }).joinToString(" • ")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() })
        if (user.children().size > 1) ChildPicker(vm, user, students)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clearAndSetSemantics {},
                    contentAlignment = Alignment.Center
                ) {
                    Text(initials, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineSmall)
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(s.name, style = MaterialTheme.typography.headlineSmall)
                    if (sub.isNotBlank()) Text(sub)
                    if (batchLabel(s.batchTime).isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(stringResource(R.string.audience_batch, batchLabel(s.batchTime)), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickStat(stringResource(R.string.profile_fee_month), inr(currentMonthlyFee(s)), Modifier.weight(1f))
            QuickStat(stringResource(R.string.profile_pending), inr(due), Modifier.weight(1f), warn = due > 0)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickStat(stringResource(R.string.profile_attendance), pct, Modifier.weight(1f))
            QuickStat(stringResource(R.string.profile_joined), prettyDate(s.joinDate), Modifier.weight(1f))
        }
        InfoSection(
            stringResource(R.string.profile_class_details),
            listOf(
                Triple(Icons.Outlined.School, stringResource(R.string.profile_class), s.grade),
                Triple(Icons.Outlined.MenuBook, stringResource(R.string.profile_subjects), s.subjects),
                Triple(Icons.Outlined.Schedule, stringResource(R.string.profile_batch_time), batchLabel(s.batchTime)),
                Triple(Icons.Outlined.EventBusy, stringResource(R.string.profile_ends_on), s.endDate?.let { prettyDate(it) } ?: "")
            )
        )
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(36.dp), contentAlignment = Alignment.CenterStart) {
                    Icon(Icons.Outlined.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(s.guardianName.ifBlank { stringResource(R.string.student_section_guardian) }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(s.phone.ifBlank { stringResource(R.string.profile_no_phone) })
                }
                TextButton(
                    onClick = { showEdit = true },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_edit)) }
            }
        }
        InfoSection(
            stringResource(R.string.profile_more),
            listOf(
                Triple(Icons.Outlined.Cake, stringResource(R.string.profile_dob), if (s.dob.isBlank()) "" else prettyDate(s.dob)),
                Triple(Icons.Outlined.Notes, stringResource(R.string.student_notes), s.notes)
            )
        )
        Text(stringResource(R.string.profile_view_only_hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (showEdit) {
        var name by remember { mutableStateOf(s.guardianName) }
        var phone by remember { mutableStateOf(s.phone) }
        var errMsg by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showEdit = false },
            title = { Text(stringResource(R.string.profile_edit_contact_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.student_guardian_name)) }, singleLine = true)
                    OutlinedTextField(phone, { phone = it }, label = { Text(stringResource(R.string.profile_phone_number)) }, singleLine = true)
                    errMsg?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when {
                            name.isBlank() -> errMsg = ctx.getString(R.string.profile_err_name)
                            phone.count { it.isDigit() } !in 10..15 -> errMsg = ctx.getString(R.string.profile_err_phone)
                            else -> { vm.updateContact(s.id, name, phone); showEdit = false }
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEdit = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

@Composable
private fun QuickStat(label: String, value: String, modifier: Modifier, warn: Boolean = false) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun InfoSection(title: String, rows: List<Triple<ImageVector, String, String>>) {
    val shown = rows.filter { it.third.isNotBlank() }
    if (shown.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp))
            shown.forEachIndexed { i, (icon, label, value) ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(36.dp), contentAlignment = Alignment.CenterStart) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Column {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value)
                    }
                }
            }
        }
    }
}

@Composable
fun ChildPicker(vm: AppVM, user: User, students: List<Student>, allowAll: Boolean = true, showAddWhenSingle: Boolean = false) {
    var isOpen by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val kids = students.filter { it.id in user.children() }
    if (kids.size <= 1 && !showAddWhenSingle) return
    if (kids.size <= 1) {
        TextButton(onClick = { showAdd = true }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
            Text(stringResource(R.string.child_add_another))
        }
    } else {
        val allLabel = stringResource(R.string.child_all)
        val selectLabel = stringResource(R.string.child_select)
        val label = if (user.allKids) allLabel else kids.find { it.id == user.studentId }?.name ?: selectLabel
        Box {
            OutlinedButton(
                onClick = { isOpen = true },
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            ) { Text(stringResource(R.string.child_label, label)) }
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                if (allowAll) DropdownMenuItem(text = { Text(allLabel) }, onClick = { vm.selectChild(null); isOpen = false })
                kids.forEach { k -> DropdownMenuItem(text = { Text(k.name) }, onClick = { vm.selectChild(k.id); isOpen = false }) }
                HorizontalDivider()
                DropdownMenuItem(text = { Text(stringResource(R.string.child_add_menu)) }, onClick = { isOpen = false; showAdd = true })
            }
        }
    }
    if (showAdd) {
        var code by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(stringResource(R.string.child_add_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.child_add_desc))
                    OutlinedTextField(code, { code = it; err = null }, label = { Text(stringResource(R.string.child_parent_code)) }, singleLine = true)
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        vm.addChild(code) { e -> busy = false; if (e == null) showAdd = false else err = e }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_add)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAdd = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

// ======================= ATTENDANCE =======================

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
        if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() }, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp))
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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { DateField(stringResource(R.string.att_date_label), date, { date = it }) }
        if (holiday != null) {
            item {
                Card(
                    Modifier.fillMaxWidth().testTag("attendance_holiday_banner"),
                    colors = CardDefaults.cardColors(containerColor = GoldContainer)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(stringResource(R.string.att_present), present.toString(), Modifier.weight(1f))
                StatCard(stringResource(R.string.att_absent), absent.toString(), Modifier.weight(1f))
                StatCard(stringResource(R.string.att_not_marked), (list.size - present - absent).toString(), Modifier.weight(1f))
            }
        }
        if (batches.size > 1) item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(batch == null, { batch = null }, label = { Text(stringResource(R.string.att_all_batches)) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                batches.forEach { b ->
                    FilterChip(batch == b, { batch = b }, label = { Text(batchLabel(b)) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                }
            }
        }
        val unmarkedIds = list.filter { s -> att.none { it.studentId == s.id && it.date == date } }.map { it.id }
        item {
            Button(
                onClick = { vm.markAllPresent(unmarkedIds, date) },
                enabled = !isHoliday && !loadingHist && histErr == null && unmarkedIds.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            ) {
                Text(stringResource(R.string.att_mark_all_present))
            }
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
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleMedium)
                        if (batchLabel(s.batchTime).isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(batchLabel(s.batchTime), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    FilterChip(
                        selected = rec?.present == true,
                        onClick = { vm.setAttendance(s.id, date, if (rec?.present == true) null else true) },
                        enabled = !isHoliday,
                        label = { Text(stringResource(R.string.att_present)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = rec?.present == false,
                        onClick = { vm.setAttendance(s.id, date, if (rec?.present == false) null else false) },
                        enabled = !isHoliday,
                        label = { Text(stringResource(R.string.att_absent)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (teacher) item { StudentPicker(students, sid, false) { sel = it } }
        if (loadingHist) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (histErr != null) {
            item { ErrorBanner(histErr.orEmpty(), onRetry = { vm.loadAttendanceMonth(sid, month) }) }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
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
                    Spacer(Modifier.width(16.dp))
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
                TextButton(
                    onClick = { month = month.minusMonths(1) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.att_previous))
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { month = month.plusMonths(1) },
                    enabled = month.isBefore(currentMonth),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.att_next))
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
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = GoldContainer.copy(alpha = 0.5f))
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
