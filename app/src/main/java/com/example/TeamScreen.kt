package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppConfirmDialog
import com.example.ui.AppIconButton
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppSectionTitle
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

@Composable
fun TeamScreen(
    vm: AppVM,
    user: User,
    onCreateTuition: () -> Unit,
    onJoinByInvite: () -> Unit,
    onLeftTuition: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val activeTid by vm.activeTuitionId.collectAsState()
    val memberships by vm.tuitionMemberships.collectAsState()
    val meta by vm.activeTuitionMeta.collectAsState()
    val members by vm.teamMembers.collectAsState()
    val invites by vm.teamInvites.collectAsState()
    val loading by vm.teamLoading.collectAsState()
    val error by vm.teamError.collectAsState()

    val isOwner = user.isOwner()
    val tuitionName = meta?.name?.takeIf { it.isNotBlank() }
        ?: memberships.firstOrNull { it.tuitionId == activeTid }?.name
        ?: activeTid

    var inviteEmail by remember { mutableStateOf("") }
    var inviteError by remember { mutableStateOf<String?>(null) }
    var inviting by remember { mutableStateOf(false) }
    var revokeTarget by remember { mutableStateOf<TuitionInvite?>(null) }
    var removeTarget by remember { mutableStateOf<TuitionMember?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var showDeleteTuition by remember { mutableStateOf(false) }
    var actionBusy by remember { mutableStateOf(false) }
    val tuitionStatus = meta?.status?.takeIf { it.isNotBlank() }
        ?: memberships.firstOrNull { it.tuitionId == activeTid }?.status
        ?: TUITION_STATUS_ACTIVE
    val isDeleting = tuitionStatus == TUITION_STATUS_DELETING

    LaunchedEffect(activeTid, user.tuitionRole) {
        if (activeTid.isNotBlank()) vm.loadTeam()
    }

    if (!user.isStaff()) {
        EmptyView(
            icon = Icons.Outlined.Groups,
            title = stringResource(R.string.team_owner_only_title),
            subtitle = stringResource(R.string.team_owner_only_sub)
        )
        return
    }

    if (loading && members.isEmpty() && meta == null) {
        LoadingView(stringResource(R.string.team_loading))
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AppSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
    ) {
        error?.let { ErrorBanner(it, onRetry = { vm.loadTeam() }) }

        // Active tuition overview card
        AppCard(contentPadding = PaddingValues(AppSpacing.lg)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                ) {
                    Text(tuitionName, style = MaterialTheme.typography.titleLarge)
                    TuitionRoleChip(user.tuitionRole)
                }
            }
            if (isOwner && meta != null) {
                Text(
                    stringResource(R.string.team_staff_count, meta?.staffCount ?: 1L, meta?.maxStaff ?: MAX_STAFF_PER_TUITION),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.team_tuition_id_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        activeTid,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                AppTextButton(
                    text = stringResource(R.string.team_copy_id),
                    icon = Icons.Outlined.ContentCopy,
                    testTag = "team_copy_tuition_id_button",
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Tuition ID", activeTid))
                        Toast.makeText(ctx, ctx.getString(R.string.team_id_copied), Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }

        if (isOwner) {
            // Invite supporting teacher by verified email
            AppCard(contentPadding = PaddingValues(AppSpacing.lg)) {
                AppSectionTitle(stringResource(R.string.team_invite_section))
                Text(
                    stringResource(R.string.team_invite_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppTextField(
                    value = inviteEmail,
                    onValueChange = { inviteEmail = it; inviteError = null },
                    label = stringResource(R.string.team_invite_email_label),
                    error = inviteError,
                    enabled = !inviting,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done
                    ),
                    testTag = "team_invite_email_input"
                )
                AppPrimaryButton(
                    text = stringResource(R.string.team_invite_send),
                    loading = inviting,
                    enabled = !inviting && inviteEmail.isNotBlank(),
                    icon = Icons.Outlined.MailOutline,
                    testTag = "team_send_invite_button",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        inviteError = null
                        inviting = true
                        vm.inviteTeacher(inviteEmail) { err ->
                            inviting = false
                            if (err != null) inviteError = err else inviteEmail = ""
                        }
                    }
                )
            }

            // Team members list
            AppCard(contentPadding = PaddingValues(AppSpacing.lg)) {
                AppSectionTitle(stringResource(R.string.team_members_title))
                members.forEach { member ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = AppSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(member.displayName.ifBlank { member.email }, 40.dp)
                        Spacer(Modifier.width(AppSpacing.md))
                        Column(Modifier.weight(1f)) {
                            Text(
                                member.displayName.ifBlank { member.email },
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (member.email.isNotBlank()) {
                                Text(
                                    member.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TuitionRoleChip(member.role)
                        }
                        if (member.role == "TEACHER" && member.id != user.id) {
                            AppIconButton(
                                icon = Icons.Outlined.PersonRemove,
                                contentDescription = stringResource(R.string.team_remove_member),
                                tint = MaterialTheme.colorScheme.error,
                                testTag = "team_remove_member_${member.id}",
                                onClick = { removeTarget = member }
                            )
                        }
                    }
                }
            }

            // Invites list
            AppCard(contentPadding = PaddingValues(AppSpacing.lg)) {
                AppSectionTitle(stringResource(R.string.team_invites_title))
                if (invites.isEmpty()) {
                    Text(
                        stringResource(R.string.team_invites_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    invites.forEach { inv ->
                        val (labelRes, bg, fg) = when (inv.status) {
                            "PENDING" -> Triple(R.string.team_invite_status_pending, GoldContainer, OnGoldContainer)
                            "ACCEPTED" -> Triple(
                                R.string.team_invite_status_accepted,
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            else -> Triple(
                                R.string.team_invite_status_revoked,
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = AppSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                            ) {
                                Text(inv.email.ifBlank { inv.id }, style = MaterialTheme.typography.bodyMedium)
                                StatusChip(stringResource(labelRes), bg, fg)
                            }
                            if (inv.status == "PENDING") {
                                AppIconButton(
                                    icon = Icons.Outlined.Share,
                                    contentDescription = stringResource(R.string.team_invite_share),
                                    tint = MaterialTheme.colorScheme.primary,
                                    testTag = "team_share_invite_${inv.id}",
                                    onClick = {
                                        val body = ctx.getString(
                                            R.string.team_invite_share_text,
                                            tuitionName,
                                            inv.email.ifBlank { inv.id },
                                            activeTid
                                        )
                                        val intent = Intent(Intent.ACTION_SEND)
                                            .setType("text/plain")
                                            .putExtra(Intent.EXTRA_TEXT, body)
                                        ctx.startActivity(
                                            Intent.createChooser(intent, ctx.getString(R.string.team_invite_share_chooser))
                                        )
                                    }
                                )
                                AppIconButton(
                                    icon = Icons.Outlined.Block,
                                    contentDescription = stringResource(R.string.team_invite_revoke),
                                    tint = MaterialTheme.colorScheme.error,
                                    testTag = "team_revoke_invite_${inv.id}",
                                    onClick = { revokeTarget = inv }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Supporting teacher view
            AppCard(contentPadding = PaddingValues(AppSpacing.lg)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                ) {
                    Icon(
                        Icons.Outlined.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        stringResource(R.string.team_supporting_info_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(
                    stringResource(R.string.team_supporting_info_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppTextButton(
                text = stringResource(R.string.team_leave_tuition),
                icon = Icons.AutoMirrored.Outlined.Logout,
                destructive = true,
                enabled = !actionBusy,
                testTag = "team_leave_tuition_button",
                onClick = { confirmLeave = true }
            )
        }

        // Workspace actions available to all verified staff
        AppCard(contentPadding = PaddingValues(AppSpacing.lg)) {
            AppSecondaryButton(
                text = stringResource(R.string.switcher_create_tuition),
                icon = Icons.Outlined.AddBusiness,
                testTag = "team_create_tuition_button",
                modifier = Modifier.fillMaxWidth(),
                onClick = onCreateTuition
            )
            AppSecondaryButton(
                text = stringResource(R.string.switcher_join_invite),
                icon = Icons.Outlined.MailOutline,
                testTag = "team_join_invite_button",
                modifier = Modifier.fillMaxWidth(),
                onClick = onJoinByInvite
            )
        }

        if (isOwner) {
            AppCard(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                contentPadding = PaddingValues(AppSpacing.lg)
            ) {
                AppSectionTitle(
                    stringResource(
                        if (isDeleting) R.string.tuition_resume_delete_title
                        else R.string.tuition_delete_title
                    )
                )
                Text(
                    stringResource(
                        if (isDeleting) R.string.tuition_resume_delete_card_body
                        else R.string.tuition_delete_card_body
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                AppTextButton(
                    text = stringResource(
                        if (isDeleting) R.string.tuition_resume_delete_button
                        else R.string.tuition_delete_button
                    ),
                    icon = Icons.Outlined.DeleteForever,
                    destructive = true,
                    enabled = !actionBusy,
                    testTag = "team_delete_tuition_button",
                    onClick = { showDeleteTuition = true }
                )
            }
        }
    }

    revokeTarget?.let { inv ->
        val email = inv.email.ifBlank { inv.id }
        AppConfirmDialog(
            title = stringResource(R.string.team_invite_revoke_title),
            message = stringResource(R.string.team_invite_revoke_body, email),
            confirmLabel = stringResource(R.string.team_invite_revoke),
            destructive = true,
            busy = actionBusy,
            confirmTestTag = "confirm_revoke_invite_button",
            onConfirm = {
                actionBusy = true
                vm.revokeInvite(inv) {
                    actionBusy = false
                    revokeTarget = null
                }
            },
            onDismiss = { revokeTarget = null }
        )
    }

    removeTarget?.let { member ->
        val label = member.displayName.ifBlank { member.email }
        AppConfirmDialog(
            title = stringResource(R.string.team_remove_title),
            message = stringResource(R.string.team_remove_body, label),
            confirmLabel = stringResource(R.string.team_remove_member),
            destructive = true,
            busy = actionBusy,
            confirmTestTag = "confirm_remove_member_button",
            onConfirm = {
                actionBusy = true
                vm.removeSupportingTeacher(member) {
                    actionBusy = false
                    removeTarget = null
                }
            },
            onDismiss = { removeTarget = null }
        )
    }

    if (confirmLeave) {
        AppConfirmDialog(
            title = stringResource(R.string.team_leave_title),
            message = stringResource(R.string.team_leave_body),
            confirmLabel = stringResource(R.string.team_leave_tuition),
            destructive = true,
            busy = actionBusy,
            confirmTestTag = "confirm_leave_tuition_button",
            onConfirm = {
                actionBusy = true
                vm.leaveActiveTuition { err ->
                    actionBusy = false
                    confirmLeave = false
                    if (err != null) vm.message = err else onLeftTuition()
                }
            },
            onDismiss = { confirmLeave = false }
        )
    }

    if (showDeleteTuition && isOwner && activeTid.isNotBlank()) {
        DeleteTuitionDialog(
            vm = vm,
            tuitionId = activeTid,
            tuitionName = tuitionName,
            isResuming = isDeleting,
            onDismiss = { showDeleteTuition = false },
            onDeleted = onLeftTuition
        )
    }
}
