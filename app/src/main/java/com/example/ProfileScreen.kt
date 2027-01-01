package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppFormDialog
import com.example.ui.AppSecondaryButton
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

@Composable
fun Profile(vm: AppVM, user: User) {
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val att by vm.attendance.collectAsState()
    val holidays by vm.holidays.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    val consentAt by vm.activeConsentAt.collectAsState()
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
        Column(Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
    ) {
        if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() })
        if (user.children().size > 1) ChildPicker(vm, user, students)
        consentAt?.let { ts ->
            val formatted = remember(ts) {
                java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault())
                    .format(ts.toDate())
            }
            Text(
                stringResource(R.string.parent_consent_saved_label, formatted),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppCard(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clearAndSetSemantics {},
                    contentAlignment = Alignment.Center
                ) {
                    Text(initials, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineSmall)
                }
                Spacer(Modifier.width(AppSpacing.lg))
                Column {
                    Text(s.name, style = MaterialTheme.typography.headlineSmall)
                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium)
                    if (batchLabel(s.batchTime).isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(stringResource(R.string.audience_batch, batchLabel(s.batchTime)), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            QuickStat(stringResource(R.string.profile_fee_month), inr(currentMonthlyFee(s)), Modifier.weight(1f))
            QuickStat(stringResource(R.string.profile_pending), inr(due), Modifier.weight(1f), warn = due > 0)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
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
        AppCard(contentPadding = PaddingValues(start = AppSpacing.lg, top = AppSpacing.xs, bottom = AppSpacing.xs, end = AppSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(36.dp), contentAlignment = Alignment.CenterStart) {
                    Icon(Icons.Outlined.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(s.guardianName.ifBlank { stringResource(R.string.student_section_guardian) }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(s.phone.ifBlank { stringResource(R.string.profile_no_phone) }, style = MaterialTheme.typography.bodyMedium)
                }
                AppTextButton(
                    text = stringResource(R.string.common_edit),
                    onClick = { showEdit = true }
                )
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
        var nameError by remember { mutableStateOf<String?>(null) }
        var phoneError by remember { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }
        AppFormDialog(
            title = stringResource(R.string.profile_edit_contact_title),
            confirmLabel = stringResource(R.string.common_save),
            busy = saving,
            onConfirm = {
                var valid = true
                if (name.isBlank()) {
                    nameError = ctx.getString(R.string.profile_err_name)
                    valid = false
                }
                if (phone.count { it.isDigit() } !in 10..15) {
                    phoneError = ctx.getString(R.string.profile_err_phone)
                    valid = false
                }
                if (valid) {
                    saving = true
                    vm.updateContact(s.id, name, phone) { ok ->
                        saving = false
                        if (ok) showEdit = false
                    }
                }
            },
            onDismiss = { showEdit = false }
        ) {
            AppTextField(
                value = name,
                onValueChange = { name = it; nameError = null },
                label = stringResource(R.string.student_guardian_name),
                error = nameError,
                enabled = !saving,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
            )
            AppTextField(
                value = phone,
                onValueChange = { phone = it; phoneError = null },
                label = stringResource(R.string.profile_phone_number),
                error = phoneError,
                enabled = !saving,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Done
                )
            )
        }
    }
}

@Composable
private fun QuickStat(label: String, value: String, modifier: Modifier, warn: Boolean = false) {
    AppCard(
        modifier = modifier,
        containerColor = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (warn) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        contentPadding = PaddingValues(AppSpacing.md)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun InfoSection(title: String, rows: List<Triple<ImageVector, String, String>>) {
    val shown = rows.filter { it.third.isNotBlank() }
    if (shown.isEmpty()) return
    AppCard(contentPadding = PaddingValues(vertical = AppSpacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = AppSpacing.lg, top = AppSpacing.sm, bottom = AppSpacing.xs))
        shown.forEachIndexed { i, (icon, label, value) ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = AppSpacing.lg))
            Row(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(36.dp), contentAlignment = Alignment.CenterStart) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Column {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun ChildPicker(
    vm: AppVM,
    user: User,
    students: List<Student>,
    allowAll: Boolean = true,
    showAddWhenSingle: Boolean = false,
    onOpenAllChildren: (() -> Unit)? = null
) {
    var isOpen by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val memberships by vm.tuitionMemberships.collectAsState()
    val parentTuitionCount = memberships.count { it.role == "PARENT" && it.studentIds.isNotEmpty() }
    val kids = students.filter { it.id in user.children() }
    if (kids.size <= 1 && !showAddWhenSingle) return
    if (kids.size <= 1) {
        AppTextButton(
            text = stringResource(R.string.child_add_another),
            onClick = { showAdd = true },
            modifier = Modifier.testTag("child_picker_add_button")
        )
    } else {
        val allLabel = stringResource(R.string.child_all)
        val selectLabel = stringResource(R.string.child_select)
        val label = if (user.allKids) allLabel else kids.find { it.id == user.studentId }?.name ?: selectLabel
        Box {
            AppSecondaryButton(
                text = stringResource(R.string.child_label, label),
                onClick = { isOpen = true },
                modifier = Modifier.fillMaxWidth()
            )
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                if (allowAll) DropdownMenuItem(text = { Text(allLabel) }, onClick = { vm.selectChild(null); isOpen = false })
                kids.forEach { k -> DropdownMenuItem(text = { Text(k.name) }, onClick = { vm.selectChild(k.id); isOpen = false }) }
                if (parentTuitionCount > 1 && onOpenAllChildren != null) {
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.switcher_all_children)) },
                        onClick = { isOpen = false; onOpenAllChildren() }
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text(stringResource(R.string.child_add_menu)) }, onClick = { isOpen = false; showAdd = true })
            }
        }
    }
    if (showAdd) {
        LinkChildDialog(
            vm = vm,
            onDismiss = { showAdd = false }
        )
    }
}
