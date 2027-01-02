package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppIconButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

@Composable
fun DeleteTuitionDialog(
    vm: AppVM,
    tuitionId: String,
    tuitionName: String,
    isResuming: Boolean,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val needsPassword = remember(vm) { vm.usesPasswordAuth() }
    var typedName by remember(tuitionId) { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    val nameMatches = matchesTuitionNameConfirmation(typedName, tuitionName)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        shape = AppShapes.dialog,
        title = {
            Text(
                stringResource(
                    if (isResuming) R.string.tuition_resume_delete_title
                    else R.string.tuition_delete_title
                ),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
            ) {
                Text(
                    stringResource(
                        if (isResuming) R.string.tuition_resume_delete_body
                        else R.string.tuition_delete_body,
                        tuitionName
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                AppTextField(
                    value = typedName,
                    onValueChange = { typedName = it; nameError = null; errMsg = null },
                    label = stringResource(R.string.tuition_delete_type_name_label, tuitionName),
                    error = nameError,
                    enabled = !busy,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (needsPassword) ImeAction.Next else ImeAction.Done
                    ),
                    testTag = "delete_tuition_name_input"
                )
                Text(
                    stringResource(
                        if (needsPassword) R.string.account_delete_reauth_password_note
                        else R.string.account_delete_reauth_note
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (needsPassword) {
                    AppTextField(
                        value = password,
                        onValueChange = { password = it; passwordError = null; errMsg = null },
                        label = stringResource(R.string.auth_password_label),
                        error = passwordError,
                        singleLine = true,
                        enabled = !busy,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        trailingIcon = {
                            AppIconButton(
                                icon = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(
                                    if (showPassword) R.string.auth_hide_password else R.string.auth_show_password
                                ),
                                onClick = { showPassword = !showPassword }
                            )
                        },
                        testTag = "delete_tuition_password_input"
                    )
                }
                errMsg?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && nameMatches,
                shape = AppShapes.button,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSpacing.touchTarget)
                    .testTag("confirm_delete_tuition_button"),
                onClick = {
                    if (!nameMatches) {
                        nameError = ctx.getString(R.string.tuition_delete_name_mismatch)
                        return@TextButton
                    }
                    if (needsPassword && password.isEmpty()) {
                        passwordError = ctx.getString(R.string.auth_err_empty_password)
                        return@TextButton
                    }
                    nameError = null
                    passwordError = null
                    errMsg = null
                    busy = true
                    vm.deleteTuitionWithReauth(
                        uiContext = ctx,
                        tuitionId = tuitionId,
                        tuitionName = tuitionName,
                        typedName = typedName,
                        password = if (needsPassword) password else null
                    ) { error, cancelled ->
                        busy = false
                        when {
                            cancelled -> Unit
                            error != null -> errMsg = error
                            else -> {
                                onDeleted()
                                onDismiss()
                            }
                        }
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(AppSpacing.sm))
                    Text(stringResource(R.string.tuition_deleting), style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(
                        stringResource(
                            if (isResuming) R.string.tuition_resume_delete_button
                            else R.string.tuition_delete_button
                        ),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        },
        dismissButton = {
            AppTextButton(
                text = stringResource(R.string.common_cancel),
                enabled = !busy,
                onClick = onDismiss
            )
        }
    )
}

@Composable
fun DeleteAccountDialog(
    vm: AppVM,
    isTeacher: Boolean,
    onDismiss: () -> Unit,
    onOpenDeleteTuition: ((TuitionMembership) -> Unit)? = null
) {
    val ctx = LocalContext.current
    val memberships by vm.tuitionMemberships.collectAsState()
    val ownedTuitions = remember(memberships) { ownedNonDeletedTuitions(memberships) }
    val blockedByOwned = ownedTuitions.isNotEmpty()
    val needsPassword = remember(vm) { vm.usesPasswordAuth() }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        shape = AppShapes.dialog,
        title = { Text(stringResource(R.string.account_delete_title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
            ) {
                if (blockedByOwned) {
                    Text(
                        stringResource(R.string.account_delete_owner_must_delete_first),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    ownedTuitions.forEach { m ->
                        val isDeleting = m.status == TUITION_STATUS_DELETING
                        AppCard(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            contentPadding = PaddingValues(AppSpacing.md)
                        ) {
                            Text(
                                text = m.name.ifBlank { m.tuitionId },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (isDeleting) {
                                Text(
                                    stringResource(R.string.tuition_status_deleting_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            if (onOpenDeleteTuition != null) {
                                AppSecondaryButton(
                                    text = stringResource(
                                        if (isDeleting) R.string.tuition_resume_delete_button
                                        else R.string.tuition_delete_button
                                    ),
                                    icon = Icons.Outlined.DeleteForever,
                                    testTag = "account_delete_open_tuition_${m.tuitionId}",
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onOpenDeleteTuition(m) }
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        stringResource(
                            if (isTeacher && memberships.any { it.role == "TEACHER" }) {
                                R.string.account_delete_supporting_body
                            } else {
                                R.string.account_delete_parent_body
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(
                            if (needsPassword) R.string.account_delete_reauth_password_note
                            else R.string.account_delete_reauth_note
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (needsPassword) {
                        AppTextField(
                            value = password,
                            onValueChange = { password = it; passwordError = null; errMsg = null },
                            label = stringResource(R.string.auth_password_label),
                            error = passwordError,
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            trailingIcon = {
                                AppIconButton(
                                    icon = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = stringResource(
                                        if (showPassword) R.string.auth_hide_password else R.string.auth_show_password
                                    ),
                                    onClick = { showPassword = !showPassword }
                                )
                            },
                            testTag = "delete_account_password_input"
                        )
                    }
                }
                errMsg?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            if (!blockedByOwned) {
                TextButton(
                    enabled = !busy,
                    shape = AppShapes.button,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = AppSpacing.touchTarget)
                        .testTag("confirm_delete_account_button"),
                    onClick = {
                        if (needsPassword && password.isEmpty()) {
                            passwordError = ctx.getString(R.string.auth_err_empty_password)
                            return@TextButton
                        }
                        passwordError = null
                        errMsg = null
                        busy = true
                        vm.deleteAccount(
                            uiContext = ctx,
                            password = if (needsPassword) password else null
                        ) { error, cancelled ->
                            busy = false
                            when {
                                cancelled -> Unit
                                error != null -> errMsg = error
                                else -> onDismiss()
                            }
                        }
                    }
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(AppSpacing.sm))
                        Text(stringResource(R.string.account_deleting), style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(stringResource(R.string.account_delete_confirm), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        dismissButton = {
            AppTextButton(
                text = stringResource(R.string.common_cancel),
                enabled = !busy,
                onClick = onDismiss
            )
        }
    )
}
