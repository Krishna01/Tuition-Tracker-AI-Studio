package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.auth.GoogleSignInButton

@Composable
fun AuthScreen(vm: AppVM) {
    var msg by remember { mutableStateOf<String?>(null) }
    var isInfoMsg by remember { mutableStateOf(false) }
    var isRegister by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    var showLang by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val currentLang = remember(ctx) { LocaleHelper.currentLanguage(ctx) }
    val fw = Modifier.fillMaxWidth().widthIn(max = 460.dp)

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppLogo(80.dp)
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.auth_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        GoogleSignInButton(
            onAuthSuccess = {
                msg = null
                vm.onSignedInWithGoogle()
            },
            onAuthError = { err ->
                isInfoMsg = false
                msg = err
            },
            modifier = fw
        )
        Row(
            modifier = fw.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HorizontalDivider(Modifier.weight(1f))
            Text(
                stringResource(R.string.auth_or),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !isRegister,
                onClick = {
                    isRegister = false
                    confirmPassword = ""
                    msg = null
                },
                enabled = !busy,
                label = { Text(stringResource(R.string.auth_tab_sign_in)) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("auth_mode_sign_in_chip")
            )
            FilterChip(
                selected = isRegister,
                onClick = {
                    isRegister = true
                    msg = null
                },
                enabled = !busy,
                label = { Text(stringResource(R.string.auth_tab_register)) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("auth_mode_register_chip")
            )
        }
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; msg = null },
            label = { Text(stringResource(R.string.auth_email_label)) },
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            ),
            modifier = fw.testTag("auth_email_input")
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; msg = null },
            label = { Text(stringResource(R.string.auth_password_label)) },
            singleLine = true,
            enabled = !busy,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = if (isRegister) ImeAction.Next else ImeAction.Done
            ),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(
                            if (showPassword) R.string.auth_hide_password else R.string.auth_show_password
                        )
                    )
                }
            },
            modifier = fw.testTag("auth_password_input")
        )
        if (isRegister) {
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it; msg = null },
                label = { Text(stringResource(R.string.auth_confirm_password_label)) },
                singleLine = true,
                enabled = !busy,
                visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                trailingIcon = {
                    IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                        Icon(
                            imageVector = if (showConfirmPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (showConfirmPassword) R.string.auth_hide_password else R.string.auth_show_password
                            )
                        )
                    }
                },
                modifier = fw.testTag("auth_confirm_password_input")
            )
        }
        msg?.let {
            Text(
                it,
                color = if (isInfoMsg) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = fw
            )
        }
        Button(
            onClick = {
                msg = null
                isInfoMsg = false
                busy = true
                if (isRegister) {
                    vm.registerWithEmail(email, password, confirmPassword) { err ->
                        busy = false
                        if (err != null) msg = err
                    }
                } else {
                    vm.signInWithEmail(email, password) { err ->
                        busy = false
                        if (err != null) msg = err
                    }
                }
            },
            enabled = !busy,
            modifier = fw
                .defaultMinSize(minHeight = 48.dp)
                .testTag("email_auth_submit_button")
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.setup_please_wait))
            } else {
                Text(
                    stringResource(
                        if (isRegister) R.string.auth_register_email else R.string.auth_sign_in_email
                    )
                )
            }
        }
        if (!isRegister) {
            TextButton(
                onClick = { showReset = true },
                enabled = !busy,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("auth_forgot_password_button")
            ) {
                Text(stringResource(R.string.auth_forgot_password))
            }
        }
        LanguageChipButton(
            onClick = { showLang = true },
            currentLabel = currentLang.nativeName
        )
    }

    if (showReset) {
        PasswordResetDialog(
            initialEmail = email,
            vm = vm,
            onDismiss = { showReset = false },
            onSent = { sentMsg ->
                showReset = false
                isInfoMsg = true
                msg = sentMsg
            }
        )
    }

    if (showLang) {
        LanguagePickerDialog(
            currentTag = currentLang.tag,
            onSelect = { tag ->
                showLang = false
                if (tag != currentLang.tag) LocaleHelper.applyLanguage(ctx, tag)
            },
            onDismiss = { showLang = false }
        )
    }
}

@Composable
private fun PasswordResetDialog(
    initialEmail: String,
    vm: AppVM,
    onDismiss: () -> Unit,
    onSent: (String) -> Unit
) {
    var resetEmail by remember { mutableStateOf(initialEmail) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.auth_reset_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.auth_reset_body),
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = resetEmail,
                    onValueChange = { resetEmail = it; err = null },
                    label = { Text(stringResource(R.string.auth_email_label)) },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_reset_email_input")
                )
                err?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    err = null
                    busy = true
                    vm.sendPasswordReset(resetEmail) { ok, message ->
                        busy = false
                        if (ok) onSent(message) else err = message
                    }
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("auth_reset_send_button")
            ) {
                Text(stringResource(if (busy) R.string.setup_please_wait else R.string.auth_reset_send))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !busy,
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

/** Blocks app access until an email/password account verifies its email address. */
@Composable
fun VerifyEmailScreen(vm: AppVM) {
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var isInfo by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var resending by remember { mutableStateOf(false) }
    var showLang by remember { mutableStateOf(false) }
    var showDeleteAccount by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val currentLang = remember(ctx) { LocaleHelper.currentLanguage(ctx) }
    val fw = Modifier.fillMaxWidth().widthIn(max = 460.dp)
    val busy = checking || resending

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Filled.MarkEmailUnread,
            contentDescription = stringResource(R.string.auth_verify_title),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp)
        )
        Text(
            stringResource(R.string.auth_verify_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(R.string.auth_verify_body, vm.currentEmail),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = fw
        )
        Text(
            stringResource(R.string.auth_verify_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = fw
        )
        statusMsg?.let {
            Text(
                it,
                color = if (isInfo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = fw
            )
        }
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = {
                statusMsg = null
                checking = true
                vm.refreshEmailVerification { verified, msg ->
                    checking = false
                    if (!verified && msg != null) {
                        isInfo = false
                        statusMsg = msg
                    }
                }
            },
            enabled = !busy,
            modifier = fw
                .defaultMinSize(minHeight = 48.dp)
                .testTag("verify_email_check_button")
        ) {
            if (checking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(stringResource(R.string.auth_verify_check))
        }
        OutlinedButton(
            onClick = {
                statusMsg = null
                resending = true
                vm.resendVerificationEmail { ok, msg ->
                    resending = false
                    isInfo = ok
                    statusMsg = msg
                }
            },
            enabled = !busy,
            modifier = fw
                .defaultMinSize(minHeight = 48.dp)
                .testTag("verify_email_resend_button")
        ) {
            if (resending) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(stringResource(R.string.auth_verify_resend))
        }
        TextButton(
            onClick = { vm.logout() },
            enabled = !busy,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("verify_email_sign_out_button")
        ) {
            Text(stringResource(R.string.setup_different_account))
        }
        TextButton(
            onClick = { showDeleteAccount = true },
            enabled = !busy,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("verify_email_delete_button")
        ) {
            Text(stringResource(R.string.account_delete_menu))
        }
        LanguageChipButton(
            onClick = { showLang = true },
            currentLabel = currentLang.nativeName
        )
    }

    if (showLang) {
        LanguagePickerDialog(
            currentTag = currentLang.tag,
            onSelect = { tag ->
                showLang = false
                if (tag != currentLang.tag) LocaleHelper.applyLanguage(ctx, tag)
            },
            onDismiss = { showLang = false }
        )
    }

    if (showDeleteAccount) {
        DeleteAccountDialog(
            vm = vm,
            isTeacher = false,
            onDismiss = { showDeleteAccount = false }
        )
    }
}

/** Shown once right after first verified sign-in: choose Teacher or Student / Parent. */
@Composable
fun SetupScreen(vm: AppVM) {
    var role by remember { mutableStateOf("TEACHER") }
    var name by remember { mutableStateOf(vm.defaultDisplayName()) }
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showLang by remember { mutableStateOf(false) }
    var showDeleteAccount by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val currentLang = remember(ctx) { LocaleHelper.currentLanguage(ctx) }
    val fw = Modifier.fillMaxWidth()

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        LanguageChipButton(
            onClick = { showLang = true },
            currentLabel = currentLang.nativeName,
            modifier = Modifier.align(Alignment.End)
        )
        AppLogo(64.dp)
        Text(stringResource(R.string.setup_almost_done), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.setup_who_are_you), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = role == "TEACHER",
                onClick = { role = "TEACHER"; code = ""; msg = null },
                label = { Text(stringResource(R.string.role_teacher)) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("role_teacher_chip")
            )
            FilterChip(
                selected = role == "PARENT",
                onClick = { role = "PARENT"; code = ""; msg = null },
                label = { Text(stringResource(R.string.role_parent)) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("role_parent_chip")
            )
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.setup_your_name)) },
            singleLine = true,
            modifier = fw.testTag("setup_name_input")
        )
        if (role == "PARENT") {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text(stringResource(R.string.setup_parent_code)) },
                singleLine = true,
                modifier = fw.testTag("setup_parent_code_input")
            )
            Text(
                stringResource(R.string.setup_parent_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        } else {
            Text(
                stringResource(R.string.setup_teacher_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        Button(
            modifier = fw.defaultMinSize(minHeight = 48.dp).testTag("setup_continue_button"),
            enabled = !busy,
            onClick = {
                msg = null
                busy = true
                val cb: (String?) -> Unit = { err -> busy = false; msg = err }
                if (role == "TEACHER") vm.completeTeacher(name, cb) else vm.completeParent(name, code, cb)
            }
        ) {
            Text(stringResource(if (busy) R.string.setup_please_wait else R.string.setup_continue))
        }
        TextButton(
            onClick = { vm.logout() },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) { Text(stringResource(R.string.setup_different_account)) }
        TextButton(
            onClick = { showDeleteAccount = true },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) { Text(stringResource(R.string.account_delete_menu)) }
    }

    if (showLang) {
        LanguagePickerDialog(
            currentTag = currentLang.tag,
            onSelect = { tag ->
                showLang = false
                if (tag != currentLang.tag) LocaleHelper.applyLanguage(ctx, tag)
            },
            onDismiss = { showLang = false }
        )
    }

    if (showDeleteAccount) {
        DeleteAccountDialog(
            vm = vm,
            isTeacher = false,
            onDismiss = { showDeleteAccount = false }
        )
    }
}
