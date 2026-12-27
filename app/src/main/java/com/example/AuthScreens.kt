package com.example

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.auth.GoogleSignInButton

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
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp,
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(104.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AppLogo(76.dp)
                    }
                }
                Spacer(Modifier.height(4.dp))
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
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                googleError?.let {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
                GoogleSignInButton(
                    onAuthSuccess = onGoogleSuccess,
                    onAuthError = onGoogleError,
                    label = stringResource(R.string.auth_continue_google),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = onContinueWithEmail,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("continue_with_email_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.auth_continue_email),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(Modifier.height(4.dp))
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
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = formWidth.padding(top = 4.dp)) {
            IconButton(
                onClick = onBack,
                enabled = !busy,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = (-12).dp)
                    .testTag("auth_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.auth_back)
                )
            }
        }

        Column(
            modifier = formWidth.padding(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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

            Spacer(Modifier.height(6.dp))

            OutlinedTextField(
                value = email,
                onValueChange = onEmailChange,
                label = { Text(stringResource(R.string.auth_email_label)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = null
                    )
                },
                singleLine = true,
                enabled = !busy,
                isError = emailError != null,
                supportingText = emailError?.let { err -> { Text(err) } },
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_email_input")
            )

            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = { Text(stringResource(R.string.auth_password_label)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null
                    )
                },
                singleLine = true,
                enabled = !busy,
                isError = passwordError != null,
                supportingText = passwordError?.let { err -> { Text(err) } },
                shape = MaterialTheme.shapes.medium,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = if (isRegister) ImeAction.Next else ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (!isRegister && !busy) onSubmit() }
                ),
                trailingIcon = {
                    IconButton(onClick = onToggleShowPassword) {
                        Icon(
                            imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (showPassword) R.string.auth_hide_password else R.string.auth_show_password
                            )
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_password_input")
            )

            if (isRegister) {
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = onConfirmPasswordChange,
                    label = { Text(stringResource(R.string.auth_confirm_password_label)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null
                        )
                    },
                    singleLine = true,
                    enabled = !busy,
                    isError = confirmPasswordError != null,
                    supportingText = confirmPasswordError?.let { err -> { Text(err) } },
                    shape = MaterialTheme.shapes.medium,
                    visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (!busy) onSubmit() }
                    ),
                    trailingIcon = {
                        IconButton(onClick = onToggleShowConfirmPassword) {
                            Icon(
                                imageVector = if (showConfirmPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(
                                    if (showConfirmPassword) R.string.auth_hide_password else R.string.auth_show_password
                                )
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_confirm_password_input")
                )
            } else {
                TextButton(
                    onClick = onForgotPassword,
                    enabled = !busy,
                    modifier = Modifier
                        .align(Alignment.End)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("auth_forgot_password_button")
                ) {
                    Text(stringResource(R.string.auth_forgot_password))
                }
            }

            infoMessage?.let {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            formError?.let {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Button(
                onClick = onSubmit,
                enabled = !busy,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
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
                        text = stringResource(
                            if (isRegister) R.string.auth_register_email else R.string.auth_tab_sign_in
                        ),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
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
                TextButton(
                    onClick = onSwitchMode,
                    enabled = !busy,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag(
                            if (isRegister) "auth_switch_to_sign_in_button"
                            else "auth_switch_to_register_button"
                        )
                ) {
                    Text(
                        text = stringResource(
                            if (isRegister) R.string.auth_tab_sign_in else R.string.auth_register_email
                        ),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
