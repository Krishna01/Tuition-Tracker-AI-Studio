package com.example

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSectionTitle
import com.example.ui.AppSpacing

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
            .padding(AppSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
    ) {
        if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() })
        Text(stringResource(R.string.dash_hello, user.name), style = MaterialTheme.typography.headlineSmall)
        if (user.role == "TEACHER") {
            TeacherHome(vm, user.isOwner(), students, pays, att, presence, claims, holidays, go)
        } else {
            val memberships by vm.tuitionMemberships.collectAsState()
            val parentTuitionCount = memberships.count { it.role == "PARENT" && it.studentIds.isNotEmpty() }
            if (parentTuitionCount > 1) {
                AppCard(
                    onClick = { go("allChildren") },
                    onClickLabel = stringResource(R.string.switcher_all_children),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    contentPadding = PaddingValues(AppSpacing.md),
                    modifier = Modifier.testTag("all_children_dashboard_card")
                ) {
                    Text(
                        stringResource(R.string.all_children_view_card_title, parentTuitionCount),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        stringResource(R.string.all_children_view_card_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                }
            }
            ChildPicker(
                vm = vm,
                user = user,
                students = students,
                showAddWhenSingle = true,
                onOpenAllChildren = { go("allChildren") }
            )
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
    AppCard(
        modifier = modifier.aspectRatio(1f),
        onClick = onClick,
        onClickLabel = stringResource(R.string.dash_open_action, title),
        contentPadding = PaddingValues(AppSpacing.sm)
    ) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.height(AppSpacing.xs))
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
    isOwner: Boolean,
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
            subtitle = stringResource(
                if (isOwner) R.string.dash_welcome_subtitle else R.string.dash_welcome_supporting_sub
            ),
            actionLabel = if (isOwner) stringResource(R.string.nav_add_student) else null,
            onAction = if (isOwner) ({ go("students") }) else null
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
    val pendingClaims = if (isOwner) claims.count { it.status == "PENDING" } else 0
    val thisMonth = remember { YearMonthKey.now() }
    val breakdown = remember(students, pays, thisMonth, isOwner) {
        if (isOwner) feeBreakdownAll(students, pays, thisMonth) else null
    }
    val allTimeReceived = remember(pays, isOwner) { if (isOwner) pays.sumOf { it.amount } else 0.0 }

    if (todayHoliday != null) {
        AppCard(
            onClick = { go("holidays") },
            onClickLabel = stringResource(R.string.dash_open_action, stringResource(R.string.nav_holidays)),
            containerColor = GoldContainer,
            contentColor = OnGoldContainer,
            contentPadding = PaddingValues(AppSpacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                Icon(Icons.Outlined.BeachAccess, contentDescription = null, tint = OnGoldContainer)
                Text(
                    stringResource(R.string.att_holiday_banner, todayHoliday.title),
                    style = MaterialTheme.typography.titleSmall,
                    color = OnGoldContainer
                )
            }
        }
    }

    if (isOwner && pendingClaims > 0) {
        AppCard(
            onClick = { go("payment") },
            onClickLabel = stringResource(R.string.dash_review_claims_action),
            containerColor = GoldContainer,
            contentColor = OnGoldContainer,
            contentPadding = PaddingValues(AppSpacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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

    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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
    if (isOwner && breakdown != null) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)
        ) {
            AppCard(
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("teacher_received_card"),
                contentPadding = PaddingValues(AppSpacing.md)
            ) {
                Text(
                    stringResource(R.string.dash_received_in_month, thisMonth.shortMonthName()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(inr(breakdown.paidThisMonth), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.dash_received_all_time, inr(allTimeReceived)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppCard(
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("teacher_pending_card"),
                contentPadding = PaddingValues(AppSpacing.md)
            ) {
                Text(
                    stringResource(R.string.dash_total_pending_today),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(inr(breakdown.totalPending), style = MaterialTheme.typography.titleLarge)
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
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
    }
    MonthlySummaryCard(vm, students, pays, att, showFees = isOwner)
    if (isOwner) {
        AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
            AppSectionTitle(stringResource(R.string.dash_fee_trend_title))
            TrendChart(pays)
        }
    }

    val birthdays = birthdaysToday(students)
    val upcoming = upcomingBirthdays(students).take(3)
    val bdayBg = if (birthdays.isNotEmpty()) GoldContainer else MaterialTheme.colorScheme.surfaceContainerLow
    val bdayFg = if (birthdays.isNotEmpty()) OnGoldContainer else MaterialTheme.colorScheme.onSurface
    AppCard(
        containerColor = bdayBg,
        contentColor = bdayFg,
        contentPadding = PaddingValues(AppSpacing.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            Icon(Icons.Outlined.Cake, contentDescription = null, tint = bdayFg, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.dash_birthdays_title), style = MaterialTheme.typography.titleMedium, color = bdayFg)
        }
        if (birthdays.isEmpty()) Text(stringResource(R.string.dash_no_birthdays_today), style = MaterialTheme.typography.bodyMedium, color = bdayFg)
        birthdays.forEach { (s, age) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(s.name, 36.dp)
                Spacer(Modifier.width(AppSpacing.md))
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
                    Spacer(Modifier.width(AppSpacing.md))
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
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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
        AppCard(
            onClick = { go("chat") },
            onClickLabel = stringResource(R.string.dash_open_msg_action),
            contentPadding = PaddingValues(AppSpacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(stringResource(R.string.dash_new_msg_teacher), style = MaterialTheme.typography.titleSmall)
                    Text(chat.lastText, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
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
        AppCard(
            onClick = { go("holidays") },
            onClickLabel = stringResource(R.string.dash_open_action, stringResource(R.string.nav_holidays)),
            containerColor = GoldContainer,
            contentColor = OnGoldContainer,
            contentPadding = PaddingValues(AppSpacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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
        AppCard(
            onClick = { go("announcements") },
            onClickLabel = stringResource(R.string.dash_open_announcements_action),
            contentPadding = PaddingValues(AppSpacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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
        AppCard(
            onClick = { go("homework") },
            onClickLabel = stringResource(R.string.dash_open_homework_action),
            contentPadding = PaddingValues(AppSpacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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
        AppCard(
            onClick = { vm.selectChild(k.id) },
            onClickLabel = stringResource(R.string.dash_switch_child_action, k.name),
            contentPadding = PaddingValues(AppSpacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(k.name, 48.dp)
                Spacer(Modifier.width(AppSpacing.md))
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
        AppCard(
            onClick = { go("chat") },
            onClickLabel = stringResource(R.string.dash_open_msg_action),
            contentPadding = PaddingValues(AppSpacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(stringResource(R.string.dash_new_msg_teacher), style = MaterialTheme.typography.titleSmall)
                    Text("${kids.find { it.id == c.id }?.name ?: ""}: ${c.lastText}", style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                }
            }
        }
    }
    NewsCards(kids, anns, hw, holidays, go)
}

@Composable
private fun ParentFeeBreakdownCard(
    headerLabel: String,
    breakdown: FeeBreakdown,
    onPayNow: () -> Unit
) {
    val due = breakdown.totalPending
    val bg = if (due > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val fg = if (due > 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    AppCard(
        modifier = Modifier.testTag("parent_fee_breakdown_card"),
        containerColor = bg,
        contentColor = fg,
        contentPadding = PaddingValues(AppSpacing.md)
    ) {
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
                AppPrimaryButton(
                    text = stringResource(R.string.dash_pay_now),
                    onClick = onPayNow
                )
            }
        }
        HorizontalDivider(color = fg.copy(alpha = 0.16f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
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
