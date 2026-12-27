package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.isoToUtcMillis
import com.example.prettyDate
import com.example.utcMillisToIso

/** Keeps only digits and at most one decimal point with up to two fractional digits. */
internal fun sanitizeAmountInput(raw: String): String {
    val sb = StringBuilder()
    var seenDot = false
    var decimals = 0
    for (ch in raw) {
        when {
            ch.isDigit() -> {
                if (seenDot) {
                    if (decimals < 2) {
                        sb.append(ch)
                        decimals++
                    }
                } else {
                    sb.append(ch)
                }
            }
            ch == '.' && !seenDot -> {
                seenDot = true
                sb.append(ch)
            }
        }
    }
    return sb.toString()
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    helperText: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    testTag: String? = null,
) {
    val mod = modifier
        .fillMaxWidth()
        .let { if (testTag != null) it.testTag(testTag) else it }

    val supporting: @Composable (() -> Unit)? = when {
        error != null -> {
            { Text(text = error, style = MaterialTheme.typography.bodySmall) }
        }
        helperText != null -> {
            { Text(text = helperText, style = MaterialTheme.typography.bodySmall) }
        }
        else -> null
    }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = label, style = MaterialTheme.typography.bodyMedium) },
        placeholder = placeholder?.let { hint ->
            { Text(text = hint, style = MaterialTheme.typography.bodyLarge) }
        },
        textStyle = MaterialTheme.typography.bodyLarge,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        enabled = enabled,
        readOnly = readOnly,
        isError = error != null,
        supportingText = supporting,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = AppShapes.field,
        modifier = mod,
    )
}

@Composable
fun AppAmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    helperText: String? = null,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    currencySymbol: String = "₹",
    testTag: String? = null,
) {
    AppTextField(
        value = value,
        onValueChange = { onValueChange(sanitizeAmountInput(it)) },
        label = label,
        modifier = modifier,
        error = error,
        helperText = helperText,
        enabled = enabled,
        singleLine = true,
        prefix = {
            Text(
                text = currencySymbol,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = imeAction,
        ),
        keyboardActions = keyboardActions,
        testTag = testTag,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDateField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    allowClear: Boolean = false,
    enabled: Boolean = true,
    error: String? = null,
    testTag: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    val shown = if (value.isBlank()) stringResource(R.string.common_not_set) else prettyDate(value)
    val mod = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = AppSpacing.touchTarget)
        .let { if (testTag != null) it.testTag(testTag) else it }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
    ) {
        OutlinedButton(
            onClick = { open = true },
            enabled = enabled,
            shape = AppShapes.field,
            border = BorderStroke(
                width = 1.dp,
                color = when {
                    error != null -> MaterialTheme.colorScheme.error
                    enabled -> MaterialTheme.colorScheme.outline
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
                }
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (error != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            ),
            modifier = mod,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.CalendarToday,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (error != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Spacer(Modifier.width(AppSpacing.sm))
                Text(
                    text = stringResource(R.string.common_field_with_value, label, shown),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = AppSpacing.lg),
            )
        }
    }

    if (open) {
        val initial = remember(value) { isoToUtcMillis(value) }
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            shape = AppShapes.dialog,
            confirmButton = {
                AppTextButton(
                    text = stringResource(R.string.common_ok),
                    onClick = {
                        state.selectedDateMillis?.let { onChange(utcMillisToIso(it)) }
                        open = false
                    },
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    if (allowClear && value.isNotBlank()) {
                        AppTextButton(
                            text = stringResource(R.string.common_clear),
                            onClick = { onChange(""); open = false },
                        )
                    }
                    AppTextButton(
                        text = stringResource(R.string.common_cancel),
                        onClick = { open = false },
                    )
                }
            },
        ) {
            DatePicker(state = state)
        }
    }
}
