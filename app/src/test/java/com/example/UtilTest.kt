package com.example

import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.Locale

class UtilTest {

    private fun isoFromOffsetDays(days: Int): String {
        val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, days) }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun dobYearsAgo(yearsAgo: Int, dayOffset: Int): String {
        val c = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.YEAR, get(Calendar.YEAR) - yearsAgo)
        }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun student(
        id: String = "s1",
        name: String = "Aarav",
        dob: String = "",
        joinDate: String = YearMonthKey.now().isoDay(1),
        endDate: String? = null,
        monthlyFee: Double = 1000.0
    ) = Student(
        id = id,
        name = name,
        dob = dob,
        joinDate = joinDate,
        endDate = endDate,
        monthlyFee = monthlyFee
    )

    private fun resetBoundaryMillis(batchTime: String): Long {
        val parts = batchTime.split(":")
        val h = parts[0].toInt()
        val m = parts[1].toInt()
        val now = Calendar.getInstance()
        val reset = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, h)
            set(Calendar.MINUTE, m)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.HOUR_OF_DAY, -1)
        }
        if (now.before(reset)) {
            reset.add(Calendar.DAY_OF_YEAR, -1)
        }
        return reset.timeInMillis
    }

    // ---------- feeStat ----------

    @Test
    fun feeStat_countsInclusiveMonthsAndFiltersByStudentId() {
        val join = YearMonthKey.now().minusMonths(2).isoDay(1)
        val s = student(id = "s1", joinDate = join, monthlyFee = 1500.0)
        val payments = listOf(
            Payment(id = "p1", studentId = "s1", date = join, amount = 1500.0),
            Payment(id = "p2", studentId = "s1", date = today(), amount = 700.0),
            Payment(id = "p3", studentId = "other", date = today(), amount = 9000.0)
        )

        val stat = feeStat(s, payments)

        assertEquals(3, stat.months)
        assertEquals(4500.0, stat.expected, 0.001)
        assertEquals(2200.0, stat.paid, 0.001)
        assertEquals(2300.0, stat.due, 0.001)
    }

    @Test
    fun feeStat_stopsAtEndDateBeforeNow() {
        val join = YearMonthKey.now().minusMonths(5).isoDay(1)
        val end = YearMonthKey.now().minusMonths(3).isoDay(28)
        val s = student(joinDate = join, endDate = end, monthlyFee = 1000.0)

        val stat = feeStat(s, listOf(Payment(studentId = s.id, amount = 3000.0)))

        assertEquals(3, stat.months)
        assertEquals(3000.0, stat.expected, 0.001)
        assertEquals(0.0, stat.due, 0.001)
    }

    @Test
    fun feeStat_futureJoinDateYieldsZeroMonths() {
        val futureJoin = YearMonthKey.now().plusMonths(1).isoDay(1)
        val s = student(joinDate = futureJoin, monthlyFee = 1000.0)

        val stat = feeStat(s, listOf(Payment(studentId = s.id, amount = 500.0)))

        assertEquals(0, stat.months)
        assertEquals(0.0, stat.expected, 0.001)
        assertEquals(500.0, stat.paid, 0.001)
        assertEquals(-500.0, stat.due, 0.001)
    }

    @Test
    fun feeStat_invalidJoinDateYieldsZeroMonths() {
        val s = student(joinDate = "not-a-date", monthlyFee = 1200.0)

        val stat = feeStat(s, emptyList())

        assertEquals(0, stat.months)
        assertEquals(0.0, stat.expected, 0.001)
        assertEquals(0.0, stat.due, 0.001)
    }

    // ---------- feeMonths ----------

    @Test
    fun feeMonths_marksOldestPaidThenPartThenDue() {
        val join = YearMonthKey.now().minusMonths(3).isoDay(1)
        val s = student(joinDate = join, monthlyFee = 1000.0)

        val states = feeMonths(s, paid = 2400.0).map { it.second }

        assertEquals(listOf("PAID", "PAID", "PART", "DUE"), states)
    }

    @Test
    fun feeMonths_ignoresTinyResidualUpToHalfRupee() {
        val join = YearMonthKey.now().minusMonths(1).isoDay(1)
        val s = student(joinDate = join, monthlyFee = 1000.0)

        assertEquals(listOf("PAID", "DUE"), feeMonths(s, paid = 1000.5).map { it.second })
        assertEquals(listOf("PAID", "PART"), feeMonths(s, paid = 1000.6).map { it.second })
    }

    @Test
    fun feeMonths_returnsEmptyForZeroFeeFutureJoinOrInvalidJoin() {
        val join = YearMonthKey.now().minusMonths(1).isoDay(1)
        assertTrue(feeMonths(student(joinDate = join, monthlyFee = 0.0), paid = 0.0).isEmpty())
        assertTrue(feeMonths(student(joinDate = YearMonthKey.now().plusMonths(1).isoDay(1)), paid = 0.0).isEmpty())
        assertTrue(feeMonths(student(joinDate = ""), paid = 0.0).isEmpty())
    }

    @Test
    fun feeMonths_respectsEndDateAndYearLabels() {
        val sameYearStart = YearMonthKey(2024, 1)
        val sameYearEnd = YearMonthKey(2024, 3)
        val sameYearLabels = feeMonths(
            student(joinDate = sameYearStart.isoDay(1), endDate = sameYearEnd.isoDay(15), monthlyFee = 500.0),
            paid = 1500.0
        )
        assertEquals(3, sameYearLabels.size)
        assertTrue(sameYearLabels.all { !it.first.contains("24") })
        assertTrue(sameYearLabels.all { it.second == "PAID" })

        val crossYearStart = YearMonthKey(2024, 12)
        val crossYearEnd = YearMonthKey(2025, 1)
        val crossYearLabels = feeMonths(
            student(joinDate = crossYearStart.isoDay(1), endDate = crossYearEnd.isoDay(10), monthlyFee = 500.0),
            paid = 500.0
        )
        assertEquals(2, crossYearLabels.size)
        assertTrue(crossYearLabels[0].first.endsWith(" 24"))
        assertTrue(crossYearLabels[1].first.endsWith(" 25"))
        assertEquals(listOf("PAID", "DUE"), crossYearLabels.map { it.second })
    }

    // ---------- currentPresence ----------

    @Test
    fun currentPresence_returnsNullWhenMissingOrNoTimestamps() {
        assertNull(currentPresence(null, "16:00"))
        assertNull(currentPresence(Presence(id = "s1", date = today()), "16:00"))
        assertNull(currentPresence(Presence(id = "s1", date = today()), ""))
    }

    @Test
    fun currentPresence_withoutBatchTimeFallsBackToTodayOnly() {
        val ts = Timestamp(Date())
        val todayP = Presence(id = "s1", date = today(), entryAt = ts)
        val yesterdayP = Presence(id = "s1", date = isoFromOffsetDays(-1), entryAt = ts)

        assertEquals(todayP, currentPresence(todayP, ""))
        assertNull(currentPresence(yesterdayP, ""))
        assertNull(currentPresence(yesterdayP, "invalid"))
    }

    @Test
    fun currentPresence_withBatchTimeUsesOneHourBeforeReset() {
        val batch = "16:00"
        val resetMs = resetBoundaryMillis(batch)

        val beforeReset = Presence(
            id = "s1",
            date = today(),
            entryAt = Timestamp(Date(resetMs - 60_000L))
        )
        val atReset = Presence(
            id = "s1",
            date = today(),
            entryAt = Timestamp(Date(resetMs))
        )
        val afterResetExit = Presence(
            id = "s1",
            date = today(),
            entryAt = Timestamp(Date(resetMs - 120_000L)),
            exitAt = Timestamp(Date(resetMs + 60_000L))
        )

        assertNull(currentPresence(beforeReset, batch))
        assertNotNull(currentPresence(atReset, batch))
        assertEquals(afterResetExit, currentPresence(afterResetExit, batch))
    }

    // ---------- birthdaysToday ----------

    @Test
    fun birthdaysToday_returnsActiveMatchesWithAgeAndSkipsInactiveOrInvalid() {
        val todayBday = student(id = "s1", name = "Today Active", dob = dobYearsAgo(12, 0))
        val inactiveToday = student(
            id = "s2",
            name = "Today Ended",
            joinDate = isoFromOffsetDays(-30),
            endDate = isoFromOffsetDays(-1),
            dob = dobYearsAgo(14, 0)
        )
        val tomorrowBday = student(id = "s3", name = "Tomorrow", dob = dobYearsAgo(10, 1))
        val badDob = student(id = "s4", name = "No DOB", dob = "")

        val res = birthdaysToday(listOf(todayBday, inactiveToday, tomorrowBday, badDob))

        assertEquals(1, res.size)
        assertEquals("s1", res[0].first.id)
        assertEquals(12, res[0].second)
    }

    // ---------- upcomingBirthdays ----------

    @Test
    fun upcomingBirthdays_sortsSoonestFirstFiltersWindowAndExcludesTodayAndInactive() {
        val inFive = student(id = "s5", name = "Five Days", dob = dobYearsAgo(10, 5))
        val inTwo = student(id = "s2", name = "Two Days", dob = dobYearsAgo(13, 2))
        val todayBday = student(id = "s0", name = "Today", dob = dobYearsAgo(11, 0))
        val inEight = student(id = "s8", name = "Eight Days", dob = dobYearsAgo(9, 8))
        val inactiveInThree = student(
            id = "sx",
            name = "Inactive",
            joinDate = isoFromOffsetDays(-30),
            endDate = isoFromOffsetDays(-1),
            dob = dobYearsAgo(12, 3)
        )
        val badDob = student(id = "sb", name = "Bad", dob = "2020-13-40")

        val res = upcomingBirthdays(listOf(inFive, todayBday, inEight, inactiveInThree, badDob, inTwo))

        assertEquals(listOf("s2", "s5"), res.map { it.first.id })
        assertEquals(isoFromOffsetDays(2), res[0].second)
        assertEquals(13, res[0].third)
        assertEquals(isoFromOffsetDays(5), res[1].second)
        assertEquals(10, res[1].third)

        val narrow = upcomingBirthdays(listOf(inFive, inTwo), days = 3)
        assertEquals(listOf("s2"), narrow.map { it.first.id })
    }
}
