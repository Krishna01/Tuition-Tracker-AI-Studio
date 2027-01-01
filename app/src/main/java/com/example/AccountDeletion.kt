package com.example

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.AppIconButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

@Composable
fun DeleteAccountDialog(
    vm: AppVM,
    isTeacher: Boolean,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val memberships by vm.tuitionMemberships.collectAsState()
    val ownsAnyTuition = memberships.any { it.role == "OWNER" } || (memberships.isEmpty() && isTeacher)
    val needsPassword = remember(vm) { vm.usesPasswordAuth() }
    var eraseAll by remember { mutableStateOf(false) }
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
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                Text(
                    stringResource(
                        if (ownsAnyTuition) R.string.account_delete_teacher_body
                        else R.string.account_delete_parent_body
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (ownsAnyTuition) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSpacing.touchTarget)
                            .clickable(enabled = !busy) { eraseAll = !eraseAll },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = eraseAll,
                            onCheckedChange = { if (!busy) eraseAll = it },
                            modifier = Modifier.testTag("delete_erase_all_checkbox")
                        )
                        Spacer(Modifier.width(AppSpacing.xs))
                        Text(
                            stringResource(R.string.account_delete_teacher_erase_all),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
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
                        eraseAllTeacherData = ownsAnyTuition && eraseAll,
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
