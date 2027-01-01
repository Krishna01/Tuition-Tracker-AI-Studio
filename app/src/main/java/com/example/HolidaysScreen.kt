package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppConfirmDialog
import com.example.ui.AppDateField
import com.example.ui.AppFormDialog
import com.example.ui.AppIconButton
import com.example.ui.AppSpacing
import com.example.ui.AppTextField

@Composable
fun HolidaysScreen(vm: AppVM, user: User) {
    val canEdit = user.isOwner()
    val supporting = user.isSupportingTeacher()
    val holidays by vm.holidays.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Holiday?>(null) }

    val loading = vm.isLoading(loaded, errors, "holidays")
    val err = vm.errorFor(errors, "holidays")
    val todayIso = remember { today() }

    val ordered = remember(holidays, todayIso) {
        val upcoming = holidays.filter { it.date >= todayIso }.sortedBy { it.date }
        val past = holidays.filter { it.date < todayIso }.sortedByDescending { it.date }
        upcoming + past
    }

    Box(Modifier.fillMaxSize()) {
        when {
            loading && holidays.isEmpty() -> LoadingView(stringResource(R.string.holidays_loading))
            err != null && holidays.isEmpty() -> ErrorView(err, onRetry = { vm.retrySync() })
            else -> Column(Modifier.fillMaxSize()) {
                if (err != null) {
                    ErrorBanner(err, onRetry = { vm.retrySync() }, modifier = Modifier.padding(AppSpacing.lg, AppSpacing.md, AppSpacing.lg, 0.dp))
                }
                if (ordered.isEmpty()) {
                    EmptyView(
                        icon = Icons.Outlined.BeachAccess,
                        title = stringResource(R.string.holidays_empty_title),
                        subtitle = stringResource(
                            when {
                                canEdit -> R.string.holidays_empty_teacher
                                supporting -> R.string.holidays_empty_supporting
                                else -> R.string.holidays_empty_parent
                            }
                        ),
                        actionLabel = if (canEdit) stringResource(R.string.holidays_add) else null,
                        onAction = if (canEdit) ({ showAdd = true }) else null
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(AppSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                    ) {
                        items(ordered, key = { it.id }) { h ->
                            val isToday = h.date == todayIso
                            val isUpcoming = h.date > todayIso
                            val badgeText = when {
                                isToday -> stringResource(R.string.holidays_today)
                                isUpcoming -> stringResource(R.string.holidays_upcoming)
                                else -> stringResource(R.string.holidays_past)
                            }
                            val badgeBg = when {
                                isToday -> GoldContainer
                                isUpcoming -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                            val badgeFg = when {
                                isToday -> OnGoldContainer
                                isUpcoming -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            AppCard(
                                modifier = Modifier.testTag("holiday_card_${h.date}"),
                                containerColor = if (isToday) GoldContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                contentPadding = PaddingValues(
                                    start = AppSpacing.md,
                                    top = AppSpacing.md,
                                    bottom = AppSpacing.md,
                                    end = if (canEdit) AppSpacing.xs else AppSpacing.md
                                )
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Outlined.BeachAccess,
                                        contentDescription = null,
                                        tint = if (isToday) OnGoldContainer else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(Modifier.width(AppSpacing.md))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                                        Text(h.title, style = MaterialTheme.typography.titleMedium)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                                        ) {
                                            Text(
                                                prettyDate(h.date),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            StatusChip(badgeText, badgeBg, badgeFg)
                                        }
                                    }
                                    if (canEdit) {
                                        AppIconButton(
                                            icon = Icons.Outlined.Delete,
                                            contentDescription = stringResource(R.string.holidays_delete_desc, h.title),
                                            tint = MaterialTheme.colorScheme.error,
                                            testTag = "delete_holiday_${h.date}",
                                            onClick = { toDelete = h }
                                        )
                                    }
                                }
                            }
                        }
                        if (canEdit) item { Spacer(Modifier.height(72.dp)) }
                    }
                }
            }
        }
        if (canEdit) {
            FloatingActionButton(
                onClick = { showAdd = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(AppSpacing.lg)
                    .testTag("add_holiday_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.holidays_add))
            }
        }
    }

    if (showAdd) {
        AddHolidayDialog(
            onSave = { date, title, onDone ->
                vm.addHoliday(date, title) { ok ->
                    onDone(ok)
                    if (ok) showAdd = false
                }
            },
            onDismiss = { showAdd = false }
        )
    }

    toDelete?.let { h ->
        AppConfirmDialog(
            title = stringResource(R.string.holidays_delete_title),
            message = stringResource(R.string.holidays_delete_body, h.title, prettyDate(h.date)),
            confirmLabel = stringResource(R.string.common_delete),
            destructive = true,
            confirmTestTag = "confirm_delete_holiday",
            onConfirm = { vm.deleteHoliday(h); toDelete = null },
            onDismiss = { toDelete = null }
        )
    }
}

@Composable
private fun AddHolidayDialog(
    onSave: (String, String, (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var date by remember { mutableStateOf(today()) }
    var title by remember { mutableStateOf("") }
    var titleError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    AppFormDialog(
        title = stringResource(R.string.holidays_add),
        confirmLabel = stringResource(R.string.common_save),
        busy = saving,
        confirmTestTag = "save_holiday_button",
        onConfirm = {
            val clean = title.trim()
            if (clean.isBlank()) {
                titleError = ctx.getString(R.string.holidays_err_title)
            } else {
                titleError = null
                saving = true
                onSave(date, clean) { saving = false }
            }
        },
        onDismiss = onDismiss
    ) {
        AppDateField(stringResource(R.string.att_date_label), date, { date = it }, enabled = !saving)
        AppTextField(
            value = title,
            onValueChange = { if (it.length <= 120) { title = it; titleError = null } },
            label = stringResource(R.string.holidays_title_label),
            error = titleError,
            enabled = !saving,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            testTag = "holiday_title_input"
        )
    }
}
