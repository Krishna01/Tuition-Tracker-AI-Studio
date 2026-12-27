package com.example

import android.content.Context
import java.util.Locale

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

fun Announcement.visibleTo(s: Student?): Boolean =
    audience == "ALL" || (s != null && (audience == "class:${s.grade}" || audience == "batch:${s.batchTime}"))

fun audienceLabel(ctx: Context, a: String): String = when {
    a == "ALL" -> ctx.getString(R.string.audience_everyone)
    a.startsWith("class:") -> ctx.getString(R.string.audience_class, a.removePrefix("class:"))
    a.startsWith("batch:") -> ctx.getString(R.string.audience_batch, batchLabel(a.removePrefix("batch:")))
    else -> a
}
