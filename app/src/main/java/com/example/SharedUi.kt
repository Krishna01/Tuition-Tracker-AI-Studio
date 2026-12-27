package com.example

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.AppCard
import com.example.ui.AppDateField
import com.example.ui.AppOutlinedCard
import com.example.ui.AppSecondaryButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import java.util.Locale

@Composable
fun StatCard(title: String, value: String, modifier: Modifier = Modifier) {
    AppCard(
        modifier = modifier,
        contentPadding = PaddingValues(AppSpacing.md)
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun StudentPicker(
    students: List<Student>,
    selected: String?,
    allowAll: Boolean,
    error: String? = null,
    onSelect: (String?) -> Unit
) {
    var isOpen by remember { mutableStateOf(false) }
    val allLabel = stringResource(R.string.common_all_students)
    val selectLabel = stringResource(R.string.common_select_student)
    val label = students.find { it.id == selected }?.name ?: if (allowAll) allLabel else selectLabel
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Box {
            AppSecondaryButton(
                text = stringResource(R.string.common_student_label, label),
                onClick = { isOpen = true },
                modifier = Modifier.fillMaxWidth()
            )
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                if (allowAll) DropdownMenuItem(text = { Text(allLabel) }, onClick = { onSelect(null); isOpen = false })
                students.forEach { s ->
                    DropdownMenuItem(text = { Text(s.name) }, onClick = { onSelect(s.id); isOpen = false })
                }
            }
        }
        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = AppSpacing.lg)
            )
        }
    }
}

@Composable
fun DateField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    allowClear: Boolean = false,
    enabled: Boolean = true,
    error: String? = null
) {
    AppDateField(
        label = label,
        value = value,
        onChange = onChange,
        allowClear = allowClear,
        enabled = enabled,
        error = error
    )
}

/** Fee-received trend: last 12 months, monthly or cumulative. */
@Composable
fun TrendChart(payments: List<Payment>) {
    var cumulative by remember { mutableStateOf(false) }
    val nowYm = remember { YearMonthKey.now() }
    val months = remember(nowYm) { (11 downTo 0).map { nowYm.minusMonths(it) } }
    val monthly = remember(payments, months) {
        months.map { m ->
            payments.filter { YearMonthKey.fromIso(it.date) == m }.sumOf { it.amount }
        }
    }
    val before = remember(payments, months) {
        payments.filter { p ->
            val ym = YearMonthKey.fromIso(p.date)
            ym != null && ym.isBefore(months.first())
        }.sumOf { it.amount }
    }
    val cum = remember(monthly, before) { monthly.runningFold(before) { a, b -> a + b }.drop(1) }
    val data = if (cumulative) cum else monthly
    val max = (data.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val chartDesc = when {
        payments.isEmpty() -> stringResource(R.string.trend_desc_empty)
        cumulative -> stringResource(R.string.trend_desc_cumulative, inr(max))
        else -> stringResource(R.string.trend_desc_monthly, inr(max))
    }
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            FilterChip(
                selected = !cumulative,
                onClick = { cumulative = false },
                shape = AppShapes.chip,
                label = { Text(stringResource(R.string.trend_monthly)) },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
            )
            FilterChip(
                selected = cumulative,
                onClick = { cumulative = true },
                shape = AppShapes.chip,
                label = { Text(stringResource(R.string.trend_cumulative)) },
                modifier = Modifier.defaultMinSize(minHeight = AppSpacing.touchTarget)
            )
        }
        if (payments.isEmpty()) {
            Text(
                stringResource(R.string.trend_no_payments),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        } else {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .semantics { contentDescription = chartDesc }
            ) {
                val w = size.width
                val h = size.height
                drawLine(color = grid, start = Offset(0f, h), end = Offset(w, h), strokeWidth = 2f)
                drawLine(color = grid, start = Offset(0f, h / 2), end = Offset(w, h / 2), strokeWidth = 1f)
                drawLine(color = grid, start = Offset(0f, 0f), end = Offset(w, 0f), strokeWidth = 1f)
                val step = w / (data.size - 1)
                val pts = data.mapIndexed { i, v -> Offset(i * step, h - (v / max).toFloat() * h) }
                val path = Path()
                pts.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
                drawPath(path = path, color = color, style = Stroke(width = 5f))
                pts.forEach { drawCircle(color = color, radius = 8f, center = it) }
            }
            Row(Modifier.fillMaxWidth()) {
                months.forEach {
                    Text(
                        it.narrowLetter(),
                        Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                stringResource(R.string.trend_highest_point, inr(max)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun FileDetails(info: FileInfo, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val problem = fileProblem(ctx, info)
    AppOutlinedCard(contentPadding = PaddingValues(AppSpacing.md)) {
        Text(stringResource(R.string.file_selected), style = MaterialTheme.typography.labelMedium)
        Text(info.name, style = MaterialTheme.typography.titleMedium)
        Text("${typeLabel(ctx, info.mime, info.name)} • ${humanSize(ctx, info.size)}", style = MaterialTheme.typography.bodyMedium)
        if (info.mime.startsWith("image/")) {
            Text(stringResource(R.string.file_photo_shrink_hint), style = MaterialTheme.typography.labelMedium)
        }
        problem?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        AppTextButton(text = stringResource(R.string.common_remove), onClick = onRemove, destructive = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, value: String, onChange: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val shown = batchLabel(value).ifBlank { stringResource(R.string.common_not_set) }
    OutlinedButton(
        onClick = { isOpen = true },
        shape = AppShapes.field,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = AppSpacing.touchTarget)
    ) {
        Text(stringResource(R.string.common_field_with_value, label, shown), style = MaterialTheme.typography.bodyLarge)
    }
    if (isOpen) {
        val init = parseBatchTime(value) ?: (16 to 0)
        val st = rememberTimePickerState(init.first, init.second, false)
        AlertDialog(
            onDismissRequest = { isOpen = false },
            shape = AppShapes.dialog,
            confirmButton = {
                AppTextButton(
                    text = stringResource(R.string.common_ok),
                    onClick = {
                        onChange(String.format(Locale.US, "%02d:%02d", st.hour, st.minute))
                        isOpen = false
                    }
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    if (value.isNotBlank()) {
                        AppTextButton(
                            text = stringResource(R.string.common_clear),
                            onClick = { onChange(""); isOpen = false }
                        )
                    }
                    AppTextButton(
                        text = stringResource(R.string.common_cancel),
                        onClick = { isOpen = false }
                    )
                }
            },
            text = { TimePicker(state = st) }
        )
    }
}

@Composable
fun Avatar(name: String, size: Dp = 44.dp) {
    val initials = name.trim().split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Text(initials, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun StatusChip(text: String, container: Color, content: Color, leadingIcon: ImageVector? = null) {
    Surface(color = container, shape = AppShapes.chip) {
        Row(
            Modifier.padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
            }
            Text(text, color = content, style = MaterialTheme.typography.labelMedium)
        }
    }
}
