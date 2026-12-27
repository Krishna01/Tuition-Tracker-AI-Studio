package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.auth.GoogleSignInButton
import com.example.ui.AppIconButton
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

enum class AuthStep {
    START,
    SIGN_IN,
    REGISTER
}

/** Pushes [target], or pops when [target] is already the previous screen to avoid loops. */
internal fun pushAuthStep(stack: List<AuthStep>, target: AuthStep): List<AuthStep> {
    if (stack.lastOrNull() == target) return stack
    return if (stack.size >= 2 && stack[stack.lastIndex - 1] == target) {
        stack.dropLast(1)
    } else {
        stack + target
    }
}

/** Pops the top screen when possible, keeping at least [AuthStep.START]. */
internal fun popAuthStep(stack: List<AuthStep>): List<AuthStep> =
    if (stack.size > 1) stack.dropLast(1) else stack

/** Soft atmospheric teal backdrop consistent with the app's Material 3 color scheme. */
@Composable
internal fun Modifier.authBackdrop(): Modifier {
    val primaryTint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    val secondaryTint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.25f)
    val base = MaterialTheme.colorScheme.background
    return drawBehind {
        drawRect(color = base)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(primaryTint, Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.14f),
                radius = size.maxDimension * 0.62f
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(secondaryTint, Color.Transparent),
                center = Offset(size.width * 0.9f, size.height * 0.88f),
                radius = size.maxDimension * 0.45f
            )
        )
    }
}

@Composable
internal fun AuthStartContent(
    googleError: String?,
    currentLanguageLabel: String,
    onGoogleSuccess: () -> Unit,
    onGoogleError: (String) -> Unit,
    onContinueWithEmail: () -> Unit,
    onOpenLanguage: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minContentHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minContentHeight)
                .padding(horizontal = AppSpacing.xl, vertical = AppSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(AppSpacing.md))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(vertical = AppSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
            ) {
                Surface(
                    shape = AppShapes.dialog,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(104.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AppLogo(76.dp)
                    }
                }
                Spacer(Modifier.height(AppSpacing.xs))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.auth_tagline),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = AppSpacing.sm)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(bottom = AppSpacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
            ) {
                googleError?.let {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = AppShapes.card,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md)
                        )
                    }
                }
                GoogleSignInButton(
                    onAuthSuccess = onGoogleSuccess,
                    onAuthError = onGoogleError,
                    label = stringResource(R.string.auth_continue_google),
                    modifier = Modifier.fillMaxWidth()
                )
                AppSecondaryButton(
                    text = stringResource(R.string.auth_continue_email),
                    onClick = onContinueWithEmail,
                    icon = Icons.Outlined.Email,
                    testTag = "continue_with_email_button",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                )
                Spacer(Modifier.height(AppSpacing.xs))
                LanguageChipButton(
                    onClick = onOpenLanguage,
                    currentLabel = currentLanguageLabel
                )
            }
        }
    }
}

@Composable
internal fun AuthEmailFormContent(
    isRegister: Boolean,
    email: String,
    password: String,
    confirmPassword: String,
    showPassword: Boolean,
    showConfirmPassword: Boolean,
    emailError: String?,
    passwordError: String?,
    confirmPasswordError: String?,
    formError: String?,
    infoMessage: String?,
    busy: Boolean,
    onBack: () -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onToggleShowPassword: () -> Unit,
    onToggleShowConfirmPassword: () -> Unit,
    onForgotPassword: () -> Unit,
    onSubmit: () -> Unit,
    onSwitchMode: () -> Unit,
) {
    val formWidth = Modifier.fillMaxWidth().widthIn(max = 460.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.xl, vertical = AppSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = formWidth.padding(top = AppSpacing.xs)) {
            AppIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.auth_back),
                onClick = onBack,
                enabled = !busy,
                tint = MaterialTheme.colorScheme.onBackground,
                testTag = "auth_back_button",
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = (-AppSpacing.md))
            )
        }

        Column(
            modifier = formWidth.padding(top = AppSpacing.md, bottom = AppSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
        ) {
            Text(
                text = stringResource(
                    if (isRegister) R.string.auth_register_email else R.string.auth_tab_sign_in
                ),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(
                    if (isRegister) R.string.auth_register_subtitle else R.string.auth_email_signin_subtitle
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(AppSpacing.xs))

            AppTextField(
                value = email,
                onValueChange = onEmailChange,
                label = stringResource(R.string.auth_email_label),
                error = emailError,
                enabled = !busy,
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = null
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                testTag = "auth_email_input"
            )

            AppTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = stringResource(R.string.auth_password_label),
                error = passwordError,
                enabled = !busy,
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null
                    )
                },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = if (isRegister) ImeAction.Next else ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (!isRegister && !busy) onSubmit() }
                ),
                trailingIcon = {
                    AppIconButton(
                        icon = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(
                            if (showPassword) R.string.auth_hide_password else R.string.auth_show_password
                        ),
                        onClick = onToggleShowPassword
                    )
                },
                testTag = "auth_password_input"
            )

            if (isRegister) {
                AppTextField(
                    value = confirmPassword,
                    onValueChange = onConfirmPasswordChange,
                    label = stringResource(R.string.auth_confirm_password_label),
                    error = confirmPasswordError,
                    enabled = !busy,
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null
                        )
                    },
                    visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (!busy) onSubmit() }
                    ),
                    trailingIcon = {
                        AppIconButton(
                            icon = if (showConfirmPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (showConfirmPassword) R.string.auth_hide_password else R.string.auth_show_password
                            ),
                            onClick = onToggleShowConfirmPassword
                        )
                    },
                    testTag = "auth_confirm_password_input"
                )
            } else {
                AppTextButton(
                    text = stringResource(R.string.auth_forgot_password),
                    onClick = onForgotPassword,
                    enabled = !busy,
                    testTag = "auth_forgot_password_button",
                    modifier = Modifier.align(Alignment.End)
                )
            }

            infoMessage?.let {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = AppShapes.card,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md)
                    )
                }
            }

            formError?.let {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = AppShapes.card,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md)
                    )
                }
            }

            AppPrimaryButton(
                text = if (busy) {
                    stringResource(R.string.setup_please_wait)
                } else {
                    stringResource(if (isRegister) R.string.auth_register_email else R.string.auth_tab_sign_in)
                },
                onClick = onSubmit,
                loading = busy,
                testTag = "email_auth_submit_button",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppSpacing.xs),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (isRegister) R.string.auth_have_account_prompt else R.string.auth_no_account_prompt
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppTextButton(
                    text = stringResource(
                        if (isRegister) R.string.auth_tab_sign_in else R.string.auth_register_email
                    ),
                    onClick = onSwitchMode,
                    enabled = !busy,
                    testTag = if (isRegister) "auth_switch_to_sign_in_button"
                    else "auth_switch_to_register_button"
                )
            }
        }
    }
}
