package com.example

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.auth.EmailAuthValidationError
import com.example.auth.validateEmailRegister
import com.example.auth.validateEmailSignIn
import com.example.ui.AppFormDialog
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

@Composable
fun AuthScreen(vm: AppVM) {
    var stack by remember { mutableStateOf(listOf(AuthStep.START)) }
    val currentStep = stack.last()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var googleError by remember { mutableStateOf<String?>(null) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var confirmPasswordError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    var showLang by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val currentLang = remember(ctx) { LocaleHelper.currentLanguage(ctx) }

    fun clearFormErrors() {
        emailError = null
        passwordError = null
        confirmPasswordError = null
        formError = null
    }

    fun navigateTo(target: AuthStep) {
        clearFormErrors()
        infoMsg = null
        password = ""
        confirmPassword = ""
        showPassword = false
        showConfirmPassword = false
        googleError = null
        stack = pushAuthStep(stack, target)
    }

    fun goBack() {
        if (busy) return
        clearFormErrors()
        infoMsg = null
        password = ""
        confirmPassword = ""
        showPassword = false
        showConfirmPassword = false
        googleError = null
        stack = popAuthStep(stack)
    }

    fun routeServerError(err: String) {
        when (err) {
            ctx.getString(R.string.auth_err_invalid_email),
            ctx.getString(R.string.auth_err_email_in_use) -> emailError = err
            ctx.getString(R.string.auth_err_empty_password),
            ctx.getString(R.string.auth_err_weak_password),
            ctx.getString(R.string.auth_err_wrong_credentials),
            ctx.getString(R.string.auth_err_wrong_password) -> passwordError = err
            ctx.getString(R.string.auth_err_password_mismatch) -> confirmPasswordError = err
            else -> formError = err
        }
    }

    fun applyValidationError(err: EmailAuthValidationError) {
        val text = vm.emailAuthErrorText(err)
        when (err) {
            EmailAuthValidationError.INVALID_EMAIL -> emailError = text
            EmailAuthValidationError.EMPTY_PASSWORD,
            EmailAuthValidationError.WEAK_PASSWORD -> passwordError = text
            EmailAuthValidationError.PASSWORD_MISMATCH -> confirmPasswordError = text
        }
    }

    BackHandler(enabled = stack.size > 1 && !showReset && !showLang) {
        goBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .authBackdrop()
            .safeDrawingPadding()
            .imePadding()
    ) {
        AnimatedContent(
            targetState = currentStep,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                val enter = slideInHorizontally(tween(240)) { w -> if (forward) w / 4 else -w / 4 } +
                    fadeIn(tween(200))
                val exit = slideOutHorizontally(tween(200)) { w -> if (forward) -w / 5 else w / 5 } +
                    fadeOut(tween(160))
                enter togetherWith exit
            },
            label = "auth_step_transition"
        ) { step ->
            when (step) {
                AuthStep.START -> AuthStartContent(
                    googleError = googleError,
                    currentLanguageLabel = currentLang.nativeName,
                    onGoogleSuccess = {
                        googleError = null
                        vm.onSignedInWithGoogle()
                    },
                    onGoogleError = { googleError = it },
                    onContinueWithEmail = { navigateTo(AuthStep.SIGN_IN) },
                    onOpenLanguage = { showLang = true }
                )

                AuthStep.SIGN_IN, AuthStep.REGISTER -> {
                    val isRegister = step == AuthStep.REGISTER
                    AuthEmailFormContent(
                        isRegister = isRegister,
                        email = email,
                        password = password,
                        confirmPassword = confirmPassword,
                        showPassword = showPassword,
                        showConfirmPassword = showConfirmPassword,
                        emailError = emailError,
                        passwordError = passwordError,
                        confirmPasswordError = confirmPasswordError,
                        formError = formError,
                        infoMessage = infoMsg,
                        busy = busy,
                        onBack = { goBack() },
                        onEmailChange = { email = it; emailError = null; formError = null },
                        onPasswordChange = { password = it; passwordError = null; formError = null },
                        onConfirmPasswordChange = {
                            confirmPassword = it
                            confirmPasswordError = null
                            formError = null
                        },
                        onToggleShowPassword = { showPassword = !showPassword },
                        onToggleShowConfirmPassword = { showConfirmPassword = !showConfirmPassword },
                        onForgotPassword = { showReset = true },
                        onSubmit = {
                            clearFormErrors()
                            infoMsg = null
                            val validationError = if (isRegister) {
                                validateEmailRegister(email, password, confirmPassword)
                            } else {
                                validateEmailSignIn(email, password)
                            }
                            if (validationError != null) {
                                applyValidationError(validationError)
                                return@AuthEmailFormContent
                            }
                            busy = true
                            if (isRegister) {
                                vm.registerWithEmail(email, password, confirmPassword) { err ->
                                    busy = false
                                    if (err != null) routeServerError(err)
                                }
                            } else {
                                vm.signInWithEmail(email, password) { err ->
                                    busy = false
                                    if (err != null) routeServerError(err)
                                }
                            }
                        },
                        onSwitchMode = {
                            navigateTo(if (isRegister) AuthStep.SIGN_IN else AuthStep.REGISTER)
                        }
                    )
                }
            }
        }
    }

    if (showReset) {
        PasswordResetDialog(
            initialEmail = email,
            vm = vm,
            onDismiss = { showReset = false },
            onSent = { sentMsg ->
                showReset = false
                clearFormErrors()
                infoMsg = sentMsg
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

    AppFormDialog(
        title = stringResource(R.string.auth_reset_title),
        confirmLabel = stringResource(R.string.auth_reset_send),
        onConfirm = {
            err = null
            busy = true
            vm.sendPasswordReset(resetEmail) { ok, message ->
                busy = false
                if (ok) onSent(message) else err = message
            }
        },
        onDismiss = onDismiss,
        busy = busy,
        confirmTestTag = "auth_reset_send_button"
    ) {
        Text(
            stringResource(R.string.auth_reset_body),
            style = MaterialTheme.typography.bodyMedium
        )
        AppTextField(
            value = resetEmail,
            onValueChange = { resetEmail = it; err = null },
            label = stringResource(R.string.auth_email_label),
            error = err,
            enabled = !busy,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done
            ),
            testTag = "auth_reset_email_input"
        )
    }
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
            .padding(AppSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md, Alignment.CenterVertically),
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
        Spacer(Modifier.height(AppSpacing.xs))
        AppPrimaryButton(
            text = stringResource(R.string.auth_verify_check),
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
            loading = checking,
            testTag = "verify_email_check_button",
            modifier = fw
        )
        AppSecondaryButton(
            text = stringResource(R.string.auth_verify_resend),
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
            loading = resending,
            testTag = "verify_email_resend_button",
            modifier = fw
        )
        AppTextButton(
            text = stringResource(R.string.setup_different_account),
            onClick = { vm.logout() },
            enabled = !busy,
            testTag = "verify_email_sign_out_button"
        )
        AppTextButton(
            text = stringResource(R.string.account_delete_menu),
            onClick = { showDeleteAccount = true },
            enabled = !busy,
            destructive = true,
            testTag = "verify_email_delete_button"
        )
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
    var tuitionName by remember { mutableStateOf("") }
    var responsibilityAccepted by remember { mutableStateOf(false) }
    var inviteTuitionId by remember { mutableStateOf("") }
    var foundInvite by remember { mutableStateOf<InviteLookupResult.Found?>(null) }
    var code by remember { mutableStateOf("") }
    var parentConsentAccepted by remember { mutableStateOf(false) }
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
            .padding(AppSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(AppSpacing.xl))
        LanguageChipButton(
            onClick = { showLang = true },
            currentLabel = currentLang.nativeName,
            modifier = Modifier.align(Alignment.End)
        )
        AppLogo(64.dp)
        Text(stringResource(R.string.setup_almost_done), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.setup_who_are_you), style = MaterialTheme.typography.titleMedium)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm, Alignment.CenterHorizontally)
        ) {
            FilterChip(
                selected = role == "TEACHER",
                onClick = { role = "TEACHER"; code = ""; foundInvite = null; msg = null },
                label = { Text(stringResource(R.string.role_teacher)) },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget).testTag("role_teacher_chip")
            )
            FilterChip(
                selected = role == "INVITE",
                onClick = { role = "INVITE"; code = ""; msg = null },
                label = { Text(stringResource(R.string.role_join_invite)) },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget).testTag("role_invite_chip")
            )
            FilterChip(
                selected = role == "PARENT",
                onClick = { role = "PARENT"; code = ""; foundInvite = null; msg = null },
                label = { Text(stringResource(R.string.role_parent)) },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget).testTag("role_parent_chip")
            )
        }
        AppTextField(
            value = name,
            onValueChange = { name = it; msg = null },
            label = stringResource(R.string.setup_your_name),
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            testTag = "setup_name_input",
            modifier = fw
        )
        when (role) {
            "PARENT" -> {
                AppTextField(
                    value = code,
                    onValueChange = { code = it; msg = null },
                    label = stringResource(R.string.setup_parent_code),
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    testTag = "setup_parent_code_input",
                    modifier = fw
                )
                Row(
                    modifier = fw
                        .defaultMinSize(minHeight = AppSpacing.touchTarget)
                        .clickable(enabled = !busy) { parentConsentAccepted = !parentConsentAccepted; msg = null },
                    verticalAlignment = Alignment.Top
                ) {
                    Checkbox(
                        checked = parentConsentAccepted,
                        onCheckedChange = { if (!busy) { parentConsentAccepted = it; msg = null } },
                        modifier = Modifier.testTag("setup_parent_consent_checkbox")
                    )
                    Spacer(Modifier.width(AppSpacing.xs))
                    Text(
                        stringResource(R.string.parent_consent_checkbox),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = AppSpacing.sm)
                    )
                }
                Text(
                    stringResource(R.string.setup_parent_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            "INVITE" -> {
                AppTextField(
                    value = inviteTuitionId,
                    onValueChange = { inviteTuitionId = it; foundInvite = null; msg = null },
                    label = stringResource(R.string.invite_tuition_id_label),
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    testTag = "setup_invite_tuition_id_input",
                    modifier = fw
                )
                Text(
                    stringResource(R.string.invite_join_hint, vm.currentEmail),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                AppSecondaryButton(
                    text = stringResource(R.string.invite_check_button),
                    loading = busy && foundInvite == null,
                    enabled = !busy && inviteTuitionId.isNotBlank(),
                    testTag = "setup_check_invite_button",
                    modifier = fw,
                    onClick = {
                        msg = null
                        foundInvite = null
                        busy = true
                        vm.lookupInvite(inviteTuitionId) { res ->
                            busy = false
                            when (res) {
                                is InviteLookupResult.Found -> foundInvite = res
                                InviteLookupResult.AlreadyDeclined -> msg = ctx.getString(R.string.invite_err_declined)
                                InviteLookupResult.NotFound -> msg = ctx.getString(R.string.invite_err_not_found)
                                is InviteLookupResult.AlreadyHandled -> msg = ctx.getString(R.string.invite_err_already_handled, res.status)
                                is InviteLookupResult.Error -> msg = res.message
                            }
                        }
                    }
                )
                foundInvite?.let { item ->
                    com.example.ui.AppOutlinedCard(contentPadding = PaddingValues(AppSpacing.md)) {
                        Text(stringResource(R.string.invite_found_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.invite_found_body, item.tuitionId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(fw, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                            AppPrimaryButton(
                                text = stringResource(R.string.invite_accept_button),
                                loading = busy,
                                enabled = !busy,
                                testTag = "setup_accept_invite_button",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    msg = null
                                    busy = true
                                    vm.acceptInvite(item.tuitionId, item.invite, name) { err ->
                                        busy = false
                                        msg = err
                                    }
                                }
                            )
                            AppSecondaryButton(
                                text = stringResource(R.string.invite_decline_button),
                                enabled = !busy,
                                testTag = "setup_decline_invite_button",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    vm.declineInvite(item.tuitionId)
                                    foundInvite = null
                                }
                            )
                        }
                    }
                }
            }
            else -> {
                AppTextField(
                    value = tuitionName,
                    onValueChange = { if (it.length <= 100) { tuitionName = it; msg = null } },
                    label = stringResource(R.string.tuition_name_label),
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    testTag = "setup_tuition_name_input",
                    modifier = fw
                )
                Row(
                    modifier = fw
                        .defaultMinSize(minHeight = AppSpacing.touchTarget)
                        .clickable(enabled = !busy) { responsibilityAccepted = !responsibilityAccepted; msg = null },
                    verticalAlignment = Alignment.Top
                ) {
                    Checkbox(
                        checked = responsibilityAccepted,
                        onCheckedChange = { if (!busy) { responsibilityAccepted = it; msg = null } },
                        modifier = Modifier.testTag("setup_tutor_responsibility_checkbox")
                    )
                    Spacer(Modifier.width(AppSpacing.xs))
                    Text(
                        stringResource(R.string.tuition_responsibility_checkbox),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = AppSpacing.sm)
                    )
                }
                Text(
                    stringResource(R.string.setup_teacher_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        msg?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }
        if (role != "INVITE") {
            AppPrimaryButton(
                text = stringResource(if (busy) R.string.setup_please_wait else R.string.setup_continue),
                onClick = {
                    msg = null
                    busy = true
                    val cb: (String?) -> Unit = { err -> busy = false; msg = err }
                    if (role == "TEACHER") {
                        vm.completeTeacher(
                            name = name,
                            cb = cb,
                            tuitionName = tuitionName,
                            responsibilityAccepted = responsibilityAccepted
                        )
                    } else {
                        vm.completeParent(
                            name = name,
                            code = code,
                            cb = cb,
                            adultConfirmed = parentConsentAccepted,
                            consentAccepted = parentConsentAccepted
                        )
                    }
                },
                enabled = !busy && when (role) {
                    "TEACHER" -> responsibilityAccepted && tuitionName.isNotBlank()
                    "PARENT" -> parentConsentAccepted && name.isNotBlank() && normalizeParentCode(code).length == 8
                    else -> true
                },
                loading = busy,
                testTag = "setup_continue_button",
                modifier = fw
            )
        }
        AppTextButton(
            text = stringResource(R.string.setup_different_account),
            onClick = { vm.logout() }
        )
        AppTextButton(
            text = stringResource(R.string.account_delete_menu),
            onClick = { showDeleteAccount = true },
            destructive = true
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
