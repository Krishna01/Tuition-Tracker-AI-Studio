package com.example

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.AppAmountField
import com.example.ui.AppCard
import com.example.ui.AppConfirmDialog
import com.example.ui.AppDateField
import com.example.ui.AppFormDialog
import com.example.ui.AppIconButton
import com.example.ui.AppPrimaryButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

@Composable
fun FeesScreen(vm: AppVM, user: User, go: (String) -> Unit) {
    if (user.isSupportingTeacher()) {
        EmptyView(
            icon = Icons.Outlined.Payments,
            title = stringResource(R.string.team_owner_only_title),
            subtitle = stringResource(R.string.team_owner_only_sub)
        )
        return
    }
    val teacher = user.isOwner()
    val upiSettings by vm.upi.collectAsState()
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    var sel by remember { mutableStateOf<String?>(null) }
    var visibleCount by remember(sel, user.studentId) { mutableIntStateOf(LIST_PAGE_SIZE.toInt()) }
    val sid = if (teacher) sel else user.studentId
    val student = students.find { it.id == sid }
    val shown = when {
        !teacher -> pays.filter { it.studentId in user.kidIds() }
        sel == null -> pays
        else -> pays.filter { it.studentId == sel }
    }
    val shownPage = shown.take(visibleCount)
    var showAdd by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Payment?>(null) }
    val ctx = LocalContext.current

    val loading = vm.isLoading(loaded, errors, "students", "payments")
    val err = vm.errorFor(errors, "students", "payments")

    if (loading && students.isEmpty() && pays.isEmpty()) {
        LoadingView(stringResource(R.string.fees_loading))
        return
    }
    if (err != null && students.isEmpty() && pays.isEmpty()) {
        ErrorView(err, onRetry = { vm.retrySync() })
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        if (err != null) item { ErrorBanner(err, onRetry = { vm.retrySync() }) }
        if (teacher) item { StudentPicker(students, sel, true) { sel = it } }
        if (!teacher && students.count { it.id in user.children() } > 1) item { ChildPicker(vm, user, students) }
        if (!teacher && !user.allKids && student == null) {
            item {
                EmptyView(
                    icon = Icons.Outlined.PersonOff,
                    title = stringResource(R.string.dash_no_student_linked),
                    subtitle = stringResource(R.string.fees_no_student_sub)
                )
            }
        }
        if (!teacher && user.allKids) {
            items(students.filter { it.id in user.children() }, key = { it.id }) { k ->
                FeeSummary(k, pays, false, onRemindSms = {}, onRemindWhatsApp = {})
            }
            item {
                Text(
                    stringResource(R.string.fees_select_child_pay),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (student != null) item {
            val dueNow = feeStat(student, pays).due
            FeeSummary(
                student,
                pays,
                teacher,
                onRemindSms = { sendReminder(ctx, student, dueNow) },
                onRemindWhatsApp = { sendWhatsAppReminder(ctx, student, dueNow) }
            )
        }
        if (!teacher && student != null) item {
            PaySection(vm, student, feeStat(student, pays).due.coerceAtLeast(0.0), upiSettings)
        }
        if (teacher) item {
            AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
                Text(stringResource(R.string.dash_fee_trend_title), style = MaterialTheme.typography.titleMedium)
                TrendChart(shown)
            }
        }
        if (teacher) item {
            AppPrimaryButton(
                text = stringResource(if (student != null) R.string.fees_record_payment else R.string.fees_select_to_record),
                onClick = { showAdd = true },
                enabled = student != null,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (shown.isNotEmpty()) {
            item { Text(stringResource(R.string.fees_history_title), style = MaterialTheme.typography.titleSmall) }
        } else if (teacher || student != null || user.allKids) {
            item {
                EmptyView(
                    icon = Icons.Outlined.Payments,
                    title = stringResource(R.string.fees_empty_title),
                    subtitle = stringResource(if (teacher) R.string.fees_empty_teacher else R.string.fees_empty_parent)
                )
            }
        }
        items(shownPage, key = { it.id }) { p ->
            AppCard(contentPadding = PaddingValues(start = AppSpacing.md, top = AppSpacing.md, bottom = AppSpacing.md, end = AppSpacing.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${inr(p.amount)} • ${p.date}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${students.find { it.id == p.studentId }?.name ?: stringResource(R.string.common_unknown_student)} • ${p.mode}" +
                                (if (p.note.isNotBlank()) " • ${p.note}" else ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AppTextButton(
                        text = stringResource(R.string.fees_receipt),
                        onClick = {
                            val st = students.find { it.id == p.studentId }
                            if (st != null) Export.receipt(ctx, st, p, feeStat(st, pays), vm.upi.value.centreName)
                        }
                    )
                    if (teacher) {
                        AppIconButton(
                            icon = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.fees_delete_payment),
                            tint = MaterialTheme.colorScheme.error,
                            onClick = { deleteTarget = p }
                        )
                    }
                }
            }
        }
        if (shown.size > visibleCount) {
            item(key = "load_more_payments") {
                LoadMoreButton(
                    label = stringResource(R.string.fees_load_more, shown.size - visibleCount),
                    loading = false,
                    onClick = { visibleCount += LIST_PAGE_SIZE.toInt() }
                )
            }
        }
    }

    if (showAdd && student != null) {
        var amount by remember { mutableStateOf("") }
        var amountError by remember { mutableStateOf<String?>(null) }
        var date by remember { mutableStateOf(today()) }
        var mode by remember { mutableStateOf("UPI") }
        var note by remember { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }
        AppFormDialog(
            title = stringResource(R.string.fees_dialog_title, student.name),
            confirmLabel = stringResource(R.string.common_save),
            busy = saving,
            onConfirm = {
                val a = amount.toDoubleOrNull()
                if (a == null || a <= 0.0) {
                    amountError = ctx.getString(R.string.fees_err_amount)
                } else {
                    amountError = null
                    saving = true
                    vm.addPayment(
                        Payment(
                            studentId = student.id,
                            date = date,
                            amount = a,
                            mode = mode.trim(),
                            note = note.trim()
                        )
                    ) { ok ->
                        saving = false
                        if (ok) showAdd = false
                    }
                }
            },
            onDismiss = { showAdd = false }
        ) {
            AppAmountField(
                value = amount,
                onValueChange = { amount = it; amountError = null },
                label = stringResource(R.string.fees_amount_inr),
                error = amountError,
                enabled = !saving,
                imeAction = ImeAction.Next
            )
            AppDateField(
                label = stringResource(R.string.att_date_label),
                value = date,
                onChange = { date = it },
                enabled = !saving
            )
            AppTextField(
                value = mode,
                onValueChange = { mode = it },
                label = stringResource(R.string.fees_mode_label),
                enabled = !saving,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
            )
            AppTextField(
                value = note,
                onValueChange = { note = it },
                label = stringResource(R.string.fees_note_label),
                enabled = !saving,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
            )
        }
    }

    deleteTarget?.let { target ->
        val sName = students.find { it.id == target.studentId }?.name
            ?: stringResource(R.string.common_unknown_student)
        AppConfirmDialog(
            title = stringResource(R.string.fees_delete_title),
            message = stringResource(R.string.fees_delete_body, inr(target.amount), sName, target.date),
            confirmLabel = stringResource(R.string.common_delete),
            destructive = true,
            onConfirm = {
                vm.deletePayment(target)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun FeeSummary(
    student: Student,
    pays: List<Payment>,
    teacher: Boolean,
    onRemindSms: () -> Unit,
    onRemindWhatsApp: () -> Unit
) {
    val f = feeStat(student, pays)
    val due = f.due.coerceAtLeast(0.0)
    val progress = if (f.expected <= 0) 1f else (f.paid / f.expected).toFloat().coerceIn(0f, 1f)
    val months = remember(student, pays) { runCatching { feeMonths(student, f.paid) }.getOrDefault(emptyList()) }
    val curFee = remember(student) { currentMonthlyFee(student) }
    val historyText = remember(student.feeHistory) { formatFeeHistorySummary(student.feeHistory) }

    AppCard {
        Text(student.name, style = MaterialTheme.typography.titleMedium)
        Text(
            if (due > 0) stringResource(R.string.dash_amount_pending, inr(due)) else stringResource(R.string.dash_all_fees_paid),
            style = MaterialTheme.typography.headlineSmall,
            color = if (due > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
        Text(
            stringResource(R.string.fees_paid_of, inr(f.paid), inr(f.expected), inr(curFee)),
            style = MaterialTheme.typography.bodyMedium
        )
        if (historyText.isNotBlank()) {
            Text(
                stringResource(R.string.fees_history_summary, historyText),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (months.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                months.takeLast(8).forEach { (label, state) ->
                    when (state) {
                        "PAID" -> StatusChip(label, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Filled.Check)
                        "PART" -> StatusChip(stringResource(R.string.fees_chip_part, label), GoldContainer, OnGoldContainer)
                        else -> StatusChip(stringResource(R.string.fees_chip_due, label), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
        }
        if (due > 0 && teacher && student.phone.isNotBlank()) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
            ) {
                OutlinedButton(
                    onClick = onRemindSms,
                    shape = AppShapes.button,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = AppSpacing.touchTarget)
                        .testTag("sms_reminder_button"),
                    contentPadding = PaddingValues(horizontal = AppSpacing.md, vertical = AppSpacing.sm)
                ) {
                    Icon(Icons.Outlined.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(AppSpacing.xs))
                    Text(stringResource(R.string.fees_send_sms), style = MaterialTheme.typography.labelLarge, maxLines = 2)
                }
                FilledTonalButton(
                    onClick = onRemindWhatsApp,
                    shape = AppShapes.button,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = AppSpacing.touchTarget)
                        .testTag("whatsapp_reminder_button"),
                    contentPadding = PaddingValues(horizontal = AppSpacing.md, vertical = AppSpacing.sm)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(AppSpacing.xs))
                    Text(stringResource(R.string.fees_send_whatsapp), style = MaterialTheme.typography.labelLarge, maxLines = 2)
                }
            }
        }
    }
}
