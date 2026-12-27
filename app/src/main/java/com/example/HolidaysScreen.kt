package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp

@Composable
fun HolidaysScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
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
                    ErrorBanner(err, onRetry = { vm.retrySync() }, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp))
                }
                if (ordered.isEmpty()) {
                    EmptyView(
                        icon = Icons.Outlined.BeachAccess,
                        title = stringResource(R.string.holidays_empty_title),
                        subtitle = stringResource(if (teacher) R.string.holidays_empty_teacher else R.string.holidays_empty_parent),
                        actionLabel = if (teacher) stringResource(R.string.holidays_add) else null,
                        onAction = if (teacher) ({ showAdd = true }) else null
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            Card(
                                Modifier
                                    .fillMaxWidth()
                                    .testTag("holiday_card_${h.date}"),
                                colors = if (isToday) CardDefaults.cardColors(containerColor = GoldContainer.copy(alpha = 0.45f))
                                else CardDefaults.cardColors()
                            ) {
                                Row(
                                    Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = if (teacher) 4.dp else 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Outlined.BeachAccess,
                                        contentDescription = null,
                                        tint = if (isToday) OnGoldContainer else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(h.title, style = MaterialTheme.typography.titleMedium)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                prettyDate(h.date),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            StatusChip(badgeText, badgeBg, badgeFg)
                                        }
                                    }
                                    if (teacher) {
                                        IconButton(
                                            onClick = { toDelete = h },
                                            modifier = Modifier.testTag("delete_holiday_${h.date}")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                contentDescription = stringResource(R.string.holidays_delete_desc, h.title),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (teacher) item { Spacer(Modifier.height(72.dp)) }
                    }
                }
            }
        }
        if (teacher) {
            FloatingActionButton(
                onClick = { showAdd = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("add_holiday_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.holidays_add))
            }
        }
    }

    if (showAdd) {
        AddHolidayDialog(
            onSave = { date, title ->
                vm.addHoliday(date, title)
                showAdd = false
            },
            onDismiss = { showAdd = false }
        )
    }

    toDelete?.let { h ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.holidays_delete_title)) },
            text = { Text(stringResource(R.string.holidays_delete_body, h.title, prettyDate(h.date))) },
            confirmButton = {
                TextButton(
                    onClick = { vm.deleteHoliday(h); toDelete = null },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_delete_holiday")
                ) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { toDelete = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun AddHolidayDialog(onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var date by remember { mutableStateOf(today()) }
    var title by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.holidays_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(stringResource(R.string.att_date_label), date, { date = it })
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 120) { title = it; err = null } },
                    label = { Text(stringResource(R.string.holidays_title_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("holiday_title_input")
                )
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = title.trim()
                    if (clean.isBlank()) {
                        err = ctx.getString(R.string.holidays_err_title)
                    } else {
                        onSave(date, clean)
                    }
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("save_holiday_button")
            ) {
                Text(stringResource(R.string.common_save))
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
