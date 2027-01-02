package com.example

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppFormDialog
import com.example.ui.AppOutlinedCard
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

@Composable
internal fun TuitionRoleChip(role: String) {
    val (bg, fg) = when (role) {
        "OWNER" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "TEACHER" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    }
    StatusChip(stringResource(roleLabelRes(role)), bg, fg)
}

@Composable
fun TuitionSwitcherDialog(
    memberships: List<TuitionMembership>,
    activeTuitionId: String,
    onSelect: (String) -> Unit,
    onCreateTuition: () -> Unit,
    onJoinByInvite: () -> Unit,
    onLinkChild: (() -> Unit)? = null,
    onViewAllChildren: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = AppShapes.dialog,
        title = {
            Text(stringResource(R.string.switcher_title), style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)
            ) {
                memberships.forEach { m ->
                    val isActive = m.tuitionId == activeTuitionId
                    AppCard(
                        onClick = { onSelect(m.tuitionId) },
                        containerColor = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        contentPadding = PaddingValues(AppSpacing.md),
                        modifier = Modifier.testTag("switcher_item_${m.tuitionId}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                            ) {
                                Text(
                                    text = m.name.ifBlank { m.tuitionId },
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                                ) {
                                    TuitionRoleChip(m.role)
                                    if (m.status == TUITION_STATUS_DELETING) {
                                        StatusChip(
                                            stringResource(R.string.tuition_status_deleting_badge),
                                            MaterialTheme.colorScheme.errorContainer,
                                            MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }
                            if (isActive) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = stringResource(R.string.switcher_active_label),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = AppSpacing.xs))
                if (onViewAllChildren != null) {
                    AppSecondaryButton(
                        text = stringResource(R.string.switcher_all_children),
                        onClick = onViewAllChildren,
                        icon = Icons.Outlined.Groups,
                        testTag = "switcher_all_children_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (onLinkChild != null) {
                    AppSecondaryButton(
                        text = stringResource(R.string.switcher_link_child),
                        onClick = onLinkChild,
                        icon = Icons.Outlined.ChildCare,
                        testTag = "switcher_link_child_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                AppSecondaryButton(
                    text = stringResource(R.string.switcher_create_tuition),
                    onClick = onCreateTuition,
                    icon = Icons.Outlined.AddBusiness,
                    testTag = "switcher_create_tuition_button",
                    modifier = Modifier.fillMaxWidth()
                )
                AppSecondaryButton(
                    text = stringResource(R.string.switcher_join_invite),
                    onClick = onJoinByInvite,
                    icon = Icons.Outlined.MailOutline,
                    testTag = "switcher_join_invite_button",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            AppTextButton(
                text = stringResource(R.string.common_cancel),
                onClick = onDismiss
            )
        }
    )
}

@Composable
fun CreateTuitionDialog(
    vm: AppVM,
    onDismiss: () -> Unit,
    onCreated: () -> Unit = {}
) {
    val ctx = LocalContext.current
    var tuitionName by remember { mutableStateOf("") }
    var accepted by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AppFormDialog(
        title = stringResource(R.string.tuition_create_title),
        confirmLabel = stringResource(R.string.tuition_create_button),
        busy = busy,
        confirmEnabled = accepted && tuitionName.isNotBlank(),
        error = formError,
        confirmTestTag = "create_tuition_confirm_button",
        onConfirm = {
            nameError = null
            formError = null
            when {
                tuitionName.trim().isBlank() -> nameError = ctx.getString(R.string.tuition_err_name)
                !accepted -> formError = ctx.getString(R.string.tuition_err_responsibility)
                else -> {
                    busy = true
                    vm.createAdditionalTuition(tuitionName, accepted) { err ->
                        busy = false
                        if (err != null) {
                            formError = err
                        } else {
                            onCreated()
                            onDismiss()
                        }
                    }
                }
            }
        },
        onDismiss = onDismiss
    ) {
        Text(
            stringResource(R.string.tuition_create_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppTextField(
            value = tuitionName,
            onValueChange = { if (it.length <= 100) { tuitionName = it; nameError = null; formError = null } },
            label = stringResource(R.string.tuition_name_label),
            error = nameError,
            enabled = !busy,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            testTag = "create_tuition_name_input"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AppSpacing.touchTarget)
                .clickable(enabled = !busy) { accepted = !accepted; formError = null },
            verticalAlignment = Alignment.Top
        ) {
            Checkbox(
                checked = accepted,
                onCheckedChange = { if (!busy) { accepted = it; formError = null } },
                modifier = Modifier.testTag("create_tuition_responsibility_checkbox")
            )
            Spacer(Modifier.width(AppSpacing.xs))
            Text(
                stringResource(R.string.tuition_responsibility_checkbox),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = AppSpacing.sm)
            )
        }
    }
}

@Composable
fun JoinByInviteDialog(
    vm: AppVM,
    onDismiss: () -> Unit,
    onJoined: () -> Unit = {}
) {
    val ctx = LocalContext.current
    var tuitionId by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<InviteLookupResult.Found?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        shape = AppShapes.dialog,
        title = {
            Text(stringResource(R.string.invite_join_title), style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
            ) {
                Text(
                    stringResource(R.string.invite_join_hint, vm.currentEmail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppTextField(
                    value = tuitionId,
                    onValueChange = { tuitionId = it; err = null; found = null },
                    label = stringResource(R.string.invite_tuition_id_label),
                    error = err,
                    enabled = !busy,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    testTag = "join_invite_tuition_id_input"
                )
                AppSecondaryButton(
                    text = stringResource(R.string.invite_check_button),
                    loading = busy && found == null,
                    enabled = !busy && tuitionId.isNotBlank(),
                    testTag = "join_invite_check_button",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        err = null
                        found = null
                        busy = true
                        vm.lookupInvite(tuitionId) { res ->
                            busy = false
                            when (res) {
                                is InviteLookupResult.Found -> found = res
                                InviteLookupResult.AlreadyDeclined -> err = ctx.getString(R.string.invite_err_declined)
                                InviteLookupResult.NotFound -> err = ctx.getString(R.string.invite_err_not_found)
                                is InviteLookupResult.AlreadyHandled -> err = ctx.getString(R.string.invite_err_already_handled, res.status)
                                is InviteLookupResult.Error -> err = res.message
                            }
                        }
                    }
                )
                found?.let { item ->
                    AppOutlinedCard(contentPadding = PaddingValues(AppSpacing.md)) {
                        Text(stringResource(R.string.invite_found_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.invite_found_body, item.tuitionId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(AppSpacing.xs))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                        ) {
                            AppPrimaryButton(
                                text = stringResource(R.string.invite_accept_button),
                                loading = busy,
                                enabled = !busy,
                                testTag = "join_invite_accept_button",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    err = null
                                    busy = true
                                    vm.acceptInvite(
                                        tuitionId = item.tuitionId,
                                        invite = item.invite,
                                        displayName = vm.user?.name ?: vm.defaultDisplayName()
                                    ) { error ->
                                        busy = false
                                        if (error != null) {
                                            err = error
                                        } else {
                                            onJoined()
                                            onDismiss()
                                        }
                                    }
                                }
                            )
                            AppSecondaryButton(
                                text = stringResource(R.string.invite_decline_button),
                                enabled = !busy,
                                testTag = "join_invite_decline_button",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    vm.declineInvite(item.tuitionId)
                                    found = null
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            AppTextButton(
                text = stringResource(R.string.common_cancel),
                enabled = !busy,
                onClick = onDismiss
            )
        }
    )
}

/**
 * Shared dialog to link a child from any tuition via an 8-character parent code.
 * Always requires the 18+/guardian consent checkbox before submitting.
 */
@Composable
fun LinkChildDialog(
    vm: AppVM,
    onDismiss: () -> Unit,
    onLinked: () -> Unit = {}
) {
    val ctx = LocalContext.current
    var code by remember { mutableStateOf("") }
    var consentAccepted by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val cleanCode = normalizeParentCode(code)

    AppFormDialog(
        title = stringResource(R.string.link_child_title),
        confirmLabel = stringResource(R.string.link_child_button),
        busy = busy,
        confirmEnabled = consentAccepted && cleanCode.length == 8,
        error = err,
        confirmTestTag = "link_child_confirm_button",
        onConfirm = {
            err = null
            when {
                cleanCode.length != 8 -> err = ctx.getString(R.string.err_enter_code_8)
                !consentAccepted -> err = ctx.getString(R.string.parent_consent_err_required)
                else -> {
                    busy = true
                    vm.linkChildByCode(
                        rawCode = code,
                        adultConfirmed = consentAccepted,
                        consentAccepted = consentAccepted
                    ) { error ->
                        busy = false
                        if (error != null) {
                            err = error
                        } else {
                            onLinked()
                            onDismiss()
                        }
                    }
                }
            }
        },
        onDismiss = onDismiss
    ) {
        Text(
            stringResource(R.string.link_child_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppTextField(
            value = code,
            onValueChange = { code = it; err = null },
            label = stringResource(R.string.child_parent_code),
            enabled = !busy,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            testTag = "link_child_code_input"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AppSpacing.touchTarget)
                .clickable(enabled = !busy) { consentAccepted = !consentAccepted; err = null },
            verticalAlignment = Alignment.Top
        ) {
            Checkbox(
                checked = consentAccepted,
                onCheckedChange = { if (!busy) { consentAccepted = it; err = null } },
                modifier = Modifier.testTag("link_child_consent_checkbox")
            )
            Spacer(Modifier.width(AppSpacing.xs))
            Text(
                stringResource(R.string.parent_consent_checkbox),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = AppSpacing.sm)
            )
        }
        Text(
            stringResource(R.string.parent_consent_per_tuition_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
