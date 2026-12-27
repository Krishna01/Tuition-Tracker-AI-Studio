package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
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
import androidx.core.net.toUri
import com.google.firebase.Timestamp
import java.net.URLEncoder
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ---------- minSdk 24-safe Date & Time helpers (replaces java.time.*) ----------

data class YearMonthKey(val year: Int, val month: Int) : Comparable<YearMonthKey> {
    override fun compareTo(other: YearMonthKey): Int =
        if (year != other.year) year.compareTo(other.year) else month.compareTo(other.month)

    override fun toString(): String = String.format(Locale.US, "%04d-%02d", year, month)

    fun isBefore(other: YearMonthKey): Boolean = compareTo(other) < 0
    fun isAfter(other: YearMonthKey): Boolean = compareTo(other) > 0

    fun plusMonths(count: Int): YearMonthKey {
        val total = year * 12 + (month - 1) + count
        val y = Math.floorDiv(total, 12)
        val m = Math.floorMod(total, 12) + 1
        return YearMonthKey(y, m)
    }

    fun minusMonths(count: Int): YearMonthKey = plusMonths(-count)

    fun lengthOfMonth(): Int {
        val c = Calendar.getInstance(Locale.US)
        c.clear()
        c.set(year, month - 1, 1)
        return c.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    /** Sunday = 0, Monday = 1, ..., Saturday = 6 */
    fun firstDayOfWeekOffset(): Int {
        val c = Calendar.getInstance(Locale.US)
        c.clear()
        c.set(year, month - 1, 1)
        return c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
    }

    fun isoDay(day: Int): String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    fun fullMonthName(): String {
        val names = DateFormatSymbols(Locale.getDefault()).months
        return names.getOrNull(month - 1).orEmpty().replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    fun shortMonthName(): String {
        val names = DateFormatSymbols(Locale.getDefault()).shortMonths
        return names.getOrNull(month - 1).orEmpty()
    }

    fun narrowLetter(): String = shortMonthName().take(1).uppercase(Locale.getDefault())

    companion object {
        fun now(): YearMonthKey {
            val c = Calendar.getInstance()
            return YearMonthKey(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
        }

        fun fromIso(iso: String): YearMonthKey? {
            val p = parseIsoDate(iso) ?: return null
            return YearMonthKey(p.first, p.second)
        }

        fun fromIsoMonth(ym: String): YearMonthKey? {
            val parts = ym.trim().split("-")
            if (parts.size != 2 || parts[0].length != 4 || parts[1].length != 2) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            if (y < 1900 || m !in 1..12) return null
            return YearMonthKey(y, m)
        }
    }
}

fun parseIsoDate(iso: String): Triple<Int, Int, Int>? {
    val parts = iso.trim().split("-")
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    if (m !in 1..12 || d !in 1..31) return null
    return Triple(y, m, d)
}

fun today(): String {
    val c = Calendar.getInstance()
    return String.format(
        Locale.US,
        "%04d-%02d-%02d",
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH)
    )
}

fun daysAgoIso(days: Int): String {
    val c = Calendar.getInstance()
    c.add(Calendar.DAY_OF_YEAR, -days)
    return String.format(
        Locale.US,
        "%04d-%02d-%02d",
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH)
    )
}

private fun isoToUtcMillis(iso: String): Long? {
    val p = parseIsoDate(iso) ?: return null
    val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    c.clear()
    c.set(p.first, p.second - 1, p.third)
    return c.timeInMillis
}

private fun utcMillisToIso(millis: Long): String {
    val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    c.timeInMillis = millis
    return String.format(
        Locale.US,
        "%04d-%02d-%02d",
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH)
    )
}

fun inr(v: Double): String = "₹" + String.format(Locale.getDefault(), "%,.0f", v)

fun normalizeFeeHistory(history: List<FeeChange>): List<FeeChange> =
    history.mapNotNull { entry ->
        val ym = YearMonthKey.fromIsoMonth(entry.from) ?: return@mapNotNull null
        if (entry.fee < 0.0 || entry.fee.isNaN() || entry.fee.isInfinite()) return@mapNotNull null
        FeeChange(from = ym.toString(), fee = entry.fee)
    }.associateBy { it.from }.values.sortedBy { it.from }

/**
 * Applies a fee change starting at [effectiveFrom] ("yyyy-MM").
 * Earlier months keep the previous fee (seeding joinDate with [oldFee] when history was empty).
 */
fun applyFeeChange(
    existing: List<FeeChange>,
    joinDate: String,
    oldFee: Double,
    newFee: Double,
    effectiveFrom: String
): List<FeeChange> {
    val effYm = YearMonthKey.fromIsoMonth(effectiveFrom) ?: return normalizeFeeHistory(existing)
    val effStr = effYm.toString()
    val joinStr = YearMonthKey.fromIso(joinDate)?.toString()
    val base = normalizeFeeHistory(existing).ifEmpty {
        if (joinStr != null && joinStr < effStr) listOf(FeeChange(joinStr, oldFee))
        else emptyList()
    }
    return (base.filter { it.from < effStr } + FeeChange(effStr, newFee)).sortedBy { it.from }
}

/** Fee applicable for a specific [month]; falls back to [Student.monthlyFee] if no earlier entry exists. */
fun feeForMonth(s: Student, month: YearMonthKey): Double {
    val history = normalizeFeeHistory(s.feeHistory)
    if (history.isEmpty()) return s.monthlyFee
    val key = month.toString()
    return history.lastOrNull { it.from <= key }?.fee ?: s.monthlyFee
}

fun currentMonthlyFee(s: Student, asOf: YearMonthKey = YearMonthKey.now()): Double =
    feeForMonth(s, asOf)

fun formatMonthYear(ym: String): String =
    YearMonthKey.fromIsoMonth(ym)?.let { "${it.shortMonthName()} ${it.year}" } ?: ym

fun formatFeeHistorySummary(history: List<FeeChange>): String =
    normalizeFeeHistory(history).joinToString(" → ") { "${formatMonthYear(it.from)}: ${inr(it.fee)}" }

fun formatFeeHistoryCsv(history: List<FeeChange>): String =
    normalizeFeeHistory(history).joinToString("; ") { entry ->
        val feeText = if (entry.fee % 1.0 == 0.0) entry.fee.toLong().toString() else entry.fee.toString()
        "${entry.from}:$feeText"
    }

fun activeMonthKeys(join: String, end: String?, asOf: YearMonthKey = YearMonthKey.now()): List<YearMonthKey> {
    val j = YearMonthKey.fromIso(join) ?: return emptyList()
    val e = end?.takeIf { it.isNotBlank() }?.let { YearMonthKey.fromIso(it) }
    val last = if (e != null && e.isBefore(asOf)) e else asOf
    if (last.isBefore(j)) return emptyList()
    val out = mutableListOf<YearMonthKey>()
    var cur = j
    while (!cur.isAfter(last)) {
        out += cur
        cur = cur.plusMonths(1)
    }
    return out
}

fun monthsBetween(join: String, end: String?, asOf: YearMonthKey = YearMonthKey.now()): Int =
    activeMonthKeys(join, end, asOf).size

data class FeeStat(val months: Int, val expected: Double, val paid: Double) {
    val due: Double get() = expected - paid
}

fun feeStat(s: Student, pays: List<Payment>, asOf: YearMonthKey = YearMonthKey.now()): FeeStat {
    val months = activeMonthKeys(s.joinDate, s.endDate, asOf)
    val expected = months.sumOf { feeForMonth(s, it) }
    return FeeStat(months.size, expected, pays.filter { it.studentId == s.id }.sumOf { it.amount })
}

/** Per-student or aggregated fee breakdown where payments always clear the oldest dues first. */
data class FeeBreakdown(
    val earlierDue: Double,
    val thisMonthDue: Double,
    val paidThisMonth: Double
) {
    val totalPending: Double get() = earlierDue + thisMonthDue
}

fun feeBreakdown(s: Student, pays: List<Payment>, asOf: YearMonthKey = YearMonthKey.now()): FeeBreakdown {
    val months = activeMonthKeys(s.joinDate, s.endDate, asOf)
    val expectedEarlier = months.filter { it.isBefore(asOf) }.sumOf { feeForMonth(s, it) }
    val expectedThisMonth = if (asOf in months) feeForMonth(s, asOf) else 0.0
    val studentPays = pays.filter { it.studentId == s.id }
    val totalPaid = studentPays.sumOf { it.amount }
    val earlierDue = (expectedEarlier - totalPaid).coerceAtLeast(0.0)
    val remainingAfterEarlier = (totalPaid - expectedEarlier).coerceAtLeast(0.0)
    val thisMonthDue = (expectedThisMonth - remainingAfterEarlier).coerceAtLeast(0.0)
    val prefix = "${asOf}-"
    val paidThisMonth = studentPays.filter { it.date.startsWith(prefix) }.sumOf { it.amount }
    return FeeBreakdown(
        earlierDue = earlierDue,
        thisMonthDue = thisMonthDue,
        paidThisMonth = paidThisMonth
    )
}

fun feeBreakdownAll(students: List<Student>, pays: List<Payment>, asOf: YearMonthKey = YearMonthKey.now()): FeeBreakdown {
    var earlier = 0.0
    var current = 0.0
    var paidMonth = 0.0
    students.forEach { s ->
        val b = feeBreakdown(s, pays, asOf)
        earlier += b.earlierDue
        current += b.thisMonthDue
        paidMonth += b.paidThisMonth
    }
    return FeeBreakdown(earlierDue = earlier, thisMonthDue = current, paidThisMonth = paidMonth)
}

fun holidayDateSet(holidays: List<Holiday>): Set<String> =
    holidays.mapTo(mutableSetOf()) { it.date }

fun nonHolidayAttendance(attendance: List<Attendance>, holidays: List<Holiday>): List<Attendance> {
    val hDates = holidayDateSet(holidays)
    if (hDates.isEmpty()) return attendance
    return attendance.filter { it.date !in hDates }
}

fun attendancePercent(attendance: List<Attendance>, holidays: List<Holiday>): Int? {
    val counted = nonHolidayAttendance(attendance, holidays)
    if (counted.isEmpty()) return null
    return (counted.count { it.present } * 100) / counted.size
}

fun formatScoreNumber(v: Double): String =
    if (v % 1.0 == 0.0) v.toLong().toString()
    else String.format(Locale.US, "%.1f", v)

fun formatProgressScore(marks: Double, maxMarks: Double): String {
    if (maxMarks <= 0.0) return ""
    val pct = ((marks * 100.0) / maxMarks).toInt()
    return "${formatScoreNumber(marks)}/${formatScoreNumber(maxMarks)} ($pct%)"
}

fun averageProgressPercent(records: List<ProgressRecord>): Int? {
    val tests = records.filter { it.maxMarks > 0.0 }
    if (tests.isEmpty()) return null
    val avg = tests.sumOf { (it.marks * 100.0) / it.maxMarks } / tests.size
    return avg.toInt()
}

data class MonthlySummary(
    val month: YearMonthKey,
    val collected: Double,
    val pendingToday: Double,
    val presentCount: Int,
    val attendanceTotal: Int
) {
    val attendancePct: Int? get() = if (attendanceTotal == 0) null else (presentCount * 100) / attendanceTotal
}

fun monthlySummary(
    month: YearMonthKey,
    students: List<Student>,
    payments: List<Payment>,
    attendance: List<Attendance>,
    asOf: YearMonthKey = YearMonthKey.now(),
    holidays: List<Holiday> = emptyList()
): MonthlySummary {
    val prefix = "${month}-"
    val hDates = holidayDateSet(holidays)
    val collected = payments.filter { it.date.startsWith(prefix) }.sumOf { it.amount }
    val pendingToday = students.sumOf { feeStat(it, payments, asOf).due.coerceAtLeast(0.0) }
    val monthAtt = attendance.filter { it.date.startsWith(prefix) && it.date !in hDates }
    return MonthlySummary(
        month = month,
        collected = collected,
        pendingToday = pendingToday,
        presentCount = monthAtt.count { it.present },
        attendanceTotal = monthAtt.size
    )
}

fun isActive(s: Student, on: String = today()): Boolean =
    s.joinDate <= on && (s.endDate.isNullOrBlank() || s.endDate >= on)

fun feeReminderMessage(ctx: Context, s: Student, due: Double): String =
    ctx.getString(R.string.sms_fee_reminder, s.guardianName, inr(due), s.name)

/** Normalizes a phone number for wa.me links, adding country code 91 to 10-digit numbers. */
fun whatsAppPhone(raw: String): String? {
    val digits = raw.filter { it.isDigit() }
    return when {
        digits.length == 10 -> "91$digits"
        digits.length == 11 && digits.startsWith("0") -> "91${digits.drop(1)}"
        digits.length in 11..15 -> digits
        else -> null
    }
}

/** Builds a safe wa.me link with URL-encoded message text. */
fun whatsAppReminderUrl(phone: String, message: String): String? {
    val num = whatsAppPhone(phone) ?: return null
    val encoded = URLEncoder.encode(message, "UTF-8").replace("+", "%20")
    return "https://wa.me/$num?text=$encoded"
}

fun sendReminder(ctx: Context, s: Student, due: Double) {
    try {
        val i = Intent(Intent.ACTION_SENDTO, "smsto:${s.phone}".toUri())
            .putExtra("sms_body", feeReminderMessage(ctx, s, due))
        ctx.startActivity(i)
    } catch (_: Exception) {
        Toast.makeText(ctx, ctx.getString(R.string.err_no_sms_app), Toast.LENGTH_SHORT).show()
    }
}

fun sendWhatsAppReminder(ctx: Context, s: Student, due: Double) {
    val url = whatsAppReminderUrl(s.phone, feeReminderMessage(ctx, s, due))
    if (url == null) {
        Toast.makeText(ctx, ctx.getString(R.string.err_invalid_phone), Toast.LENGTH_SHORT).show()
        return
    }
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: Exception) {
        Toast.makeText(ctx, ctx.getString(R.string.err_no_whatsapp_app), Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun StatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
fun StudentPicker(students: List<Student>, selected: String?, allowAll: Boolean, onSelect: (String?) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val allLabel = stringResource(R.string.common_all_students)
    val selectLabel = stringResource(R.string.common_select_student)
    val label = students.find { it.id == selected }?.name ?: if (allowAll) allLabel else selectLabel
    Box {
        OutlinedButton(onClick = { isOpen = true }, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
            Text(stringResource(R.string.common_student_label, label))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (allowAll) DropdownMenuItem(text = { Text(allLabel) }, onClick = { onSelect(null); isOpen = false })
            students.forEach { s ->
                DropdownMenuItem(text = { Text(s.name) }, onClick = { onSelect(s.id); isOpen = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, onChange: (String) -> Unit, allowClear: Boolean = false, enabled: Boolean = true) {
    var isOpen by remember { mutableStateOf(false) }
    val shown = value.ifBlank { stringResource(R.string.common_not_set) }
    OutlinedButton(onClick = { isOpen = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
        Text(stringResource(R.string.common_field_with_value, label, shown))
    }
    if (isOpen) {
        val initial = remember(value) { isoToUtcMillis(value) }
        val st = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { isOpen = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { onChange(utcMillisToIso(it)) }
                    isOpen = false
                }) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = {
                Row {
                    if (allowClear) TextButton(onClick = { onChange(""); isOpen = false }) { Text(stringResource(R.string.common_clear)) }
                    TextButton(onClick = { isOpen = false }) { Text(stringResource(R.string.common_cancel)) }
                }
            }
        ) { DatePicker(state = st) }
    }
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !cumulative,
                onClick = { cumulative = false },
                label = { Text(stringResource(R.string.trend_monthly)) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            )
            FilterChip(
                selected = cumulative,
                onClick = { cumulative = true },
                label = { Text(stringResource(R.string.trend_cumulative)) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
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

/** Opens a UPI app with payee and amount filled in. pkg = null shows the system app chooser. */
fun payUpi(ctx: Context, pkg: String?, upi: UpiSettings, amount: Double, note: String) {
    val uri = Uri.Builder().scheme("upi").authority("pay")
        .appendQueryParameter("pa", upi.upiId)
        .appendQueryParameter("pn", upi.payeeName)
        .appendQueryParameter("am", String.format(Locale.US, "%.2f", amount))
        .appendQueryParameter("cu", "INR")
        .appendQueryParameter("tn", note)
        .build()
    val i = Intent(Intent.ACTION_VIEW, uri)
    try {
        if (pkg != null) { i.setPackage(pkg); ctx.startActivity(i) }
        else ctx.startActivity(Intent.createChooser(i, ctx.getString(R.string.fees_pay_with_chooser)))
    } catch (_: Exception) {
        Toast.makeText(ctx, ctx.getString(R.string.err_app_not_installed), Toast.LENGTH_SHORT).show()
    }
}

fun codeLabel(c: String): String = c.chunked(4).joinToString("-")

data class FileInfo(val name: String, val mime: String, val size: Long)

fun fileInfo(ctx: Context, uri: Uri): FileInfo {
    val defaultName = ctx.getString(R.string.file_default_name)
    var name = defaultName
    var size = -1L
    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0) name = c.getString(i) ?: defaultName
            val s = c.getColumnIndex(OpenableColumns.SIZE)
            if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
        }
    }
    return FileInfo(name, ctx.contentResolver.getType(uri) ?: ctx.getString(R.string.file_unknown_type), size)
}

fun humanSize(ctx: Context, b: Long): String = when {
    b < 0 -> ctx.getString(R.string.file_unknown_size)
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "${b / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
}

fun typeLabel(ctx: Context, mime: String, name: String): String = when {
    mime.startsWith("image/") -> ctx.getString(R.string.file_type_photo)
    mime == "application/pdf" -> ctx.getString(R.string.file_type_pdf)
    mime.contains("word") -> ctx.getString(R.string.file_type_word)
    mime.contains("presentation") || mime.contains("powerpoint") -> ctx.getString(R.string.file_type_presentation)
    mime.startsWith("text/") -> ctx.getString(R.string.file_type_text)
    else -> name.substringAfterLast('.', ctx.getString(R.string.file_type_generic)).uppercase(Locale.getDefault())
}

/** Text explaining why the file cannot be uploaded, or null when it is fine. */
fun fileProblem(ctx: Context, info: FileInfo): String? = when {
    info.size > 25_000_000 -> ctx.getString(R.string.err_file_too_large)
    !info.mime.startsWith("image/") && info.size > 700_000 ->
        ctx.getString(R.string.err_file_too_big_detail, humanSize(ctx, info.size))
    else -> null
}

@Composable
fun FileDetails(info: FileInfo, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val problem = fileProblem(ctx, info)
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.file_selected), style = MaterialTheme.typography.labelMedium)
            Text(info.name, style = MaterialTheme.typography.titleMedium)
            Text("${typeLabel(ctx, info.mime, info.name)} • ${humanSize(ctx, info.size)}")
            if (info.mime.startsWith("image/")) {
                Text(stringResource(R.string.file_photo_shrink_hint), style = MaterialTheme.typography.labelMedium)
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = onRemove) { Text(stringResource(R.string.common_remove)) }
        }
    }
}

// ---------- Batch time and entry/exit sessions ----------

private fun parseBatchTime(t: String): Pair<Int, Int>? {
    val parts = t.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h to m
}

fun batchLabel(t: String): String {
    val (h, m) = parseBatchTime(t) ?: return ""
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, h)
    c.set(Calendar.MINUTE, m)
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(c.time)
}

/**
 * Entry/exit status only counts from 1 hour before the student's batch time.
 * With no batch time set it falls back to "today only" (clears at midnight).
 */
fun currentPresence(p: Presence?, batchTime: String): Presence? {
    if (p == null) return null
    val latest = maxOf(p.entryAt?.toDate()?.time ?: 0L, p.exitAt?.toDate()?.time ?: 0L)
    if (latest == 0L) return null
    val hm = parseBatchTime(batchTime) ?: return if (p.date == today()) p else null
    val now = Calendar.getInstance()
    val reset = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hm.first)
        set(Calendar.MINUTE, hm.second)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.HOUR_OF_DAY, -1)
    }
    if (now.before(reset)) {
        reset.add(Calendar.DAY_OF_YEAR, -1)
    }
    return if (latest >= reset.timeInMillis) p else null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, value: String, onChange: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val shown = batchLabel(value).ifBlank { stringResource(R.string.common_not_set) }
    OutlinedButton(onClick = { isOpen = true }, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
        Text(stringResource(R.string.common_field_with_value, label, shown))
    }
    if (isOpen) {
        val init = parseBatchTime(value) ?: (16 to 0)
        val st = rememberTimePickerState(init.first, init.second, false)
        AlertDialog(
            onDismissRequest = { isOpen = false },
            confirmButton = {
                TextButton(onClick = {
                    onChange(String.format(Locale.US, "%02d:%02d", st.hour, st.minute))
                    isOpen = false
                }) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = {
                Row {
                    if (value.isNotBlank()) TextButton(onClick = { onChange(""); isOpen = false }) { Text(stringResource(R.string.common_clear)) }
                    TextButton(onClick = { isOpen = false }) { Text(stringResource(R.string.common_cancel)) }
                }
            },
            text = { TimePicker(state = st) }
        )
    }
}

fun prettyDate(iso: String): String {
    val p = parseIsoDate(iso) ?: return iso
    val c = Calendar.getInstance()
    c.clear()
    c.set(p.first, p.second - 1, p.third)
    return SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(c.time)
}

fun prettyDayMonth(iso: String): String {
    val p = parseIsoDate(iso) ?: return iso
    val c = Calendar.getInstance()
    c.clear()
    c.set(p.first, p.second - 1, p.third)
    return SimpleDateFormat("d MMM", Locale.getDefault()).format(c.time)
}

// ---------- Shared UI pieces and helpers ----------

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
    Surface(color = container, shape = RoundedCornerShape(8.dp)) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
            }
            Text(text, color = content, style = MaterialTheme.typography.labelMedium)
        }
    }
}

fun clockText(t: Timestamp): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(t.toDate())

/** Active students whose birthday is today, with the age they turn. */
fun birthdaysToday(students: List<Student>): List<Pair<Student, Int>> {
    val now = Calendar.getInstance()
    val ty = now.get(Calendar.YEAR)
    val tm = now.get(Calendar.MONTH) + 1
    val td = now.get(Calendar.DAY_OF_MONTH)
    return students.mapNotNull { s ->
        val (y, m, d) = parseIsoDate(s.dob) ?: return@mapNotNull null
        if (m == tm && d == td && isActive(s)) s to (ty - y) else null
    }
}

/** Month-by-month fee state: label to PAID / PART / DUE (oldest months are treated as paid first). */
fun feeMonths(s: Student, paid: Double, asOf: YearMonthKey = YearMonthKey.now()): List<Pair<String, String>> {
    val months = activeMonthKeys(s.joinDate, s.endDate, asOf)
    if (months.isEmpty()) return emptyList()
    if (months.sumOf { feeForMonth(s, it) } <= 0.0) return emptyList()
    var remaining = paid.coerceAtLeast(0.0)
    val firstYear = months.first().year
    val lastYear = months.last().year
    return months.map { m ->
        val mFee = feeForMonth(s, m)
        val state = when {
            mFee <= 0.0 -> "PAID"
            remaining + 0.5 >= mFee -> {
                remaining = (remaining - mFee).coerceAtLeast(0.0)
                "PAID"
            }
            remaining > 0.5 -> {
                remaining = 0.0
                "PART"
            }
            else -> "DUE"
        }
        val label = m.shortMonthName() + (if (firstYear != lastYear) " ${m.year % 100}" else "")
        label to state
    }
}

fun Announcement.visibleTo(s: Student?): Boolean =
    audience == "ALL" || (s != null && (audience == "class:${s.grade}" || audience == "batch:${s.batchTime}"))

fun audienceLabel(ctx: Context, a: String): String = when {
    a == "ALL" -> ctx.getString(R.string.audience_everyone)
    a.startsWith("class:") -> ctx.getString(R.string.audience_class, a.removePrefix("class:"))
    a.startsWith("batch:") -> ctx.getString(R.string.audience_batch, batchLabel(a.removePrefix("batch:")))
    else -> a
}

fun fileIcon(mime: String, name: String): ImageVector = when {
    mime.startsWith("image/") -> Icons.Outlined.Image
    mime == "application/pdf" || name.endsWith(".pdf", true) -> Icons.Outlined.PictureAsPdf
    mime.contains("word") -> Icons.Outlined.Description
    mime.contains("presentation") || mime.contains("powerpoint") -> Icons.Outlined.Slideshow
    else -> Icons.Outlined.AttachFile
}

fun fileIconDescription(ctx: Context, mime: String, name: String): String = when {
    mime.startsWith("image/") -> ctx.getString(R.string.file_desc_image)
    mime == "application/pdf" || name.endsWith(".pdf", true) -> ctx.getString(R.string.file_desc_pdf)
    mime.contains("word") -> ctx.getString(R.string.file_desc_doc)
    mime.contains("presentation") || mime.contains("powerpoint") -> ctx.getString(R.string.file_desc_ppt)
    else -> ctx.getString(R.string.file_desc_generic)
}

/** Active students whose next birthday is within the coming days (not today), soonest first. */
fun upcomingBirthdays(students: List<Student>, days: Int = 7): List<Triple<Student, String, Int>> {
    val now = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val todayYear = now.get(Calendar.YEAR)
    val todayMs = now.timeInMillis
    return students.filter { isActive(it) }.mapNotNull { s ->
        val (by, bm, bd) = parseIsoDate(s.dob) ?: return@mapNotNull null
        val next = Calendar.getInstance().apply {
            clear()
            set(todayYear, bm - 1, bd)
        }
        if (next.timeInMillis < todayMs) {
            next.set(Calendar.YEAR, todayYear + 1)
        }
        val diffDays = ((next.timeInMillis - todayMs + 43_200_000L) / 86_400_000L).toInt()
        if (diffDays in 1..days) {
            val iso = String.format(
                Locale.US,
                "%04d-%02d-%02d",
                next.get(Calendar.YEAR),
                next.get(Calendar.MONTH) + 1,
                next.get(Calendar.DAY_OF_MONTH)
            )
            Triple(s, iso, next.get(Calendar.YEAR) - by)
        } else null
    }.sortedBy { it.second }
}

fun formatTimeFromDate(d: Date): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(d)
