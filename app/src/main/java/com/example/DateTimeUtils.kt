package com.example

import com.google.firebase.Timestamp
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

internal fun dayBeforeIso(iso: String): String? {
    val p = parseIsoDate(iso) ?: return null
    val c = Calendar.getInstance(Locale.US)
    c.clear()
    c.set(p.first, p.second - 1, p.third)
    c.add(Calendar.DAY_OF_YEAR, -1)
    return String.format(
        Locale.US,
        "%04d-%02d-%02d",
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH)
    )
}

internal fun isoToUtcMillis(iso: String): Long? {
    val p = parseIsoDate(iso) ?: return null
    val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    c.clear()
    c.set(p.first, p.second - 1, p.third)
    return c.timeInMillis
}

internal fun utcMillisToIso(millis: Long): String {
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

fun formatMonthYear(ym: String): String =
    YearMonthKey.fromIsoMonth(ym)?.let { "${it.shortMonthName()} ${it.year}" } ?: ym

fun isActive(s: Student, on: String = today()): Boolean =
    s.joinDate <= on && (s.endDate.isNullOrBlank() || s.endDate >= on)

// ---------- Batch time and entry/exit sessions ----------

internal fun parseBatchTime(t: String): Pair<Int, Int>? {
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

fun clockText(t: Timestamp): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(t.toDate())

fun formatTimeFromDate(d: Date): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(d)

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
