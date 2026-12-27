package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import java.net.URLEncoder
import java.util.Locale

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
