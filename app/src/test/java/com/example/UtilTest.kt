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
        monthlyFee: Double = 1000.0,
        feeHistory: List<FeeChange> = emptyList()
    ) = Student(
        id = id,
        name = name,
        dob = dob,
        joinDate = joinDate,
        endDate = endDate,
        monthlyFee = monthlyFee,
        feeHistory = feeHistory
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

    // ---------- feeHistory ----------

    @Test
    fun feeHistory_appliesOldFeeToEarlierMonthsAndNewFeeFromEffectiveMonth() {
        val s = student(
            id = "s1",
            joinDate = "2026-01-01",
            endDate = "2026-06-30",
            monthlyFee = 1500.0,
            feeHistory = listOf(
                FeeChange(from = "2026-01", fee = 1000.0),
                FeeChange(from = "2026-04", fee = 1500.0)
            )
        )
        // Jan-Mar: 3 * 1000 = 3000; Apr-Jun: 3 * 1500 = 4500 -> 7500 total
        val stat = feeStat(s, listOf(Payment(studentId = "s1", date = "2026-04-05", amount = 3500.0)), asOf = YearMonthKey(2026, 6))
        assertEquals(6, stat.months)
        assertEquals(7500.0, stat.expected, 0.001)
        assertEquals(3500.0, stat.paid, 0.001)
        assertEquals(4000.0, stat.due, 0.001)

        // 3500 covers Jan (1000), Feb (1000), Mar (1000), and 500 of Apr (1500) -> PART
        val states = feeMonths(s, paid = 3500.0, asOf = YearMonthKey(2026, 6)).map { it.second }
        assertEquals(listOf("PAID", "PAID", "PAID", "PART", "DUE", "DUE"), states)
    }

    @Test
    fun feeHistory_withoutHistoryFallsBackToMonthlyFeeAndFutureChangeKeepsCurrentFee() {
        val legacy = student(joinDate = "2026-01-01", monthlyFee = 1200.0)
        assertEquals(1200.0, feeForMonth(legacy, YearMonthKey(2026, 3)), 0.001)
        assertEquals(3600.0, feeStat(legacy, emptyList(), asOf = YearMonthKey(2026, 3)).expected, 0.001)

        val scheduled = student(
            joinDate = "2026-01-01",
            monthlyFee = 2000.0,
            feeHistory = listOf(
                FeeChange(from = "2026-01", fee = 1000.0),
                FeeChange(from = "2027-01", fee = 2000.0)
            )
        )
        assertEquals(1000.0, currentMonthlyFee(scheduled, asOf = YearMonthKey(2026, 12)), 0.001)
        assertEquals(2000.0, currentMonthlyFee(scheduled, asOf = YearMonthKey(2027, 1)), 0.001)
    }

    @Test
    fun feeHistory_beforeFirstEntryFallsBackToMonthlyFee() {
        val s = student(
            joinDate = "2026-01-01",
            monthlyFee = 1000.0,
            feeHistory = listOf(FeeChange(from = "2026-04", fee = 1500.0))
        )
        assertEquals(1000.0, feeForMonth(s, YearMonthKey(2026, 2)), 0.001)
        assertEquals(1500.0, feeForMonth(s, YearMonthKey(2026, 4)), 0.001)
    }

    @Test
    fun applyFeeChange_seedsJoinMonthReplacesSameMonthAndNormalizes() {
        val first = applyFeeChange(
            existing = emptyList(),
            joinDate = "2026-01-15",
            oldFee = 1000.0,
            newFee = 1200.0,
            effectiveFrom = "2026-04"
        )
        assertEquals(
            listOf(FeeChange("2026-01", 1000.0), FeeChange("2026-04", 1200.0)),
            first
        )

        val revised = applyFeeChange(
            existing = first,
            joinDate = "2026-01-15",
            oldFee = 1200.0,
            newFee = 1350.0,
            effectiveFrom = "2026-04"
        )
        assertEquals(
            listOf(FeeChange("2026-01", 1000.0), FeeChange("2026-04", 1350.0)),
            revised
        )

        val normalized = normalizeFeeHistory(
            listOf(
                FeeChange("2026-06", 1500.0),
                FeeChange("bad", 999.0),
                FeeChange("2026-02", -50.0),
                FeeChange("2026-01", 1000.0),
                FeeChange("2026-06", 1600.0)
            )
        )
        assertEquals(
            listOf(FeeChange("2026-01", 1000.0), FeeChange("2026-06", 1600.0)),
            normalized
        )
        assertEquals("2026-01:1000; 2026-06:1600", formatFeeHistoryCsv(normalized))
    }

    // ---------- WhatsApp reminder helpers ----------

    @Test
    fun whatsAppPhone_adds91ToTenDigitNumbersAndHandlesPrefixes() {
        assertEquals("919876543210", whatsAppPhone("9876543210"))
        assertEquals("919876543210", whatsAppPhone("98765 43210"))
        assertEquals("919876543210", whatsAppPhone("09876543210"))
        assertEquals("919876543210", whatsAppPhone("+91 98765-43210"))
        assertEquals("14155550199", whatsAppPhone("+1 415 555 0199"))
        assertNull(whatsAppPhone("12345"))
        assertNull(whatsAppPhone(""))
    }

    @Test
    fun whatsAppReminderUrl_encodesMessageAndValidatesPhone() {
        val url = whatsAppReminderUrl("9876543210", "Fee pending ₹1,500 for Aarav!")
        assertNotNull(url)
        assertTrue(url!!.startsWith("https://wa.me/919876543210?text="))
        assertTrue(!url.contains(" "))
        assertTrue(url.contains("%20"))
        assertTrue(url.contains("%E2%82%B9"))
        assertNull(whatsAppReminderUrl("123", "Hello"))
    }

    // ---------- monthlySummary ----------

    @Test
    fun monthlySummary_computesCollectedPendingTodayWithFeeHistoryAndAttendancePct() {
        val s1 = student(
            id = "s1",
            joinDate = "2026-01-01",
            monthlyFee = 1500.0,
            feeHistory = listOf(
                FeeChange("2026-01", 1000.0),
                FeeChange("2026-03", 1500.0)
            )
        )
        val s2 = student(id = "s2", joinDate = "2026-02-01", monthlyFee = 2000.0)
        // As of 2026-04: s1 expected = 1000+1000+1500+1500 = 5000; s2 expected = 3*2000 = 6000
        val pays = listOf(
            Payment(id = "p1", studentId = "s1", date = "2026-03-10", amount = 2500.0),
            Payment(id = "p2", studentId = "s2", date = "2026-03-15", amount = 6500.0), // overpaid by 500
            Payment(id = "p3", studentId = "s1", date = "2026-04-02", amount = 500.0)
        )
        val att = listOf(
            Attendance(id = "a1", studentId = "s1", date = "2026-03-01", present = true),
            Attendance(id = "a2", studentId = "s1", date = "2026-03-02", present = false),
            Attendance(id = "a3", studentId = "s2", date = "2026-03-01", present = true),
            Attendance(id = "a4", studentId = "s2", date = "2026-04-01", present = false)
        )

        val march = monthlySummary(YearMonthKey(2026, 3), listOf(s1, s2), pays, att, asOf = YearMonthKey(2026, 4))
        assertEquals(9000.0, march.collected, 0.001)
        // s1 pending = 5000 - 3000 = 2000; s2 overpaid so clamped to 0 -> total 2000
        assertEquals(2000.0, march.pendingToday, 0.001)
        assertEquals(2, march.presentCount)
        assertEquals(3, march.attendanceTotal)
        assertEquals(66, march.attendancePct)

        val feb = monthlySummary(YearMonthKey(2026, 2), listOf(s1, s2), pays, att, asOf = YearMonthKey(2026, 4))
        assertEquals(0.0, feb.collected, 0.001)
        assertNull(feb.attendancePct)
    }

    // ---------- holidays & progress ----------

    @Test
    fun holidays_excludedFromAttendancePercentagesAndMonthlySummary() {
        val holidays = listOf(Holiday(id = "2026-03-02", date = "2026-03-02", title = "Holi"))
        val att = listOf(
            Attendance(id = "a1", studentId = "s1", date = "2026-03-01", present = true),
            Attendance(id = "a2", studentId = "s1", date = "2026-03-02", present = false), // holiday
            Attendance(id = "a3", studentId = "s1", date = "2026-03-03", present = true)
        )
        assertEquals(setOf("2026-03-02"), holidayDateSet(holidays))
        assertEquals(2, nonHolidayAttendance(att, holidays).size)
        assertEquals(100, attendancePercent(att, holidays))
        assertNull(attendancePercent(listOf(att[1]), holidays))

        val s1 = student(id = "s1", joinDate = "2026-03-01", monthlyFee = 1000.0)
        val summary = monthlySummary(
            YearMonthKey(2026, 3),
            listOf(s1),
            emptyList(),
            att,
            asOf = YearMonthKey(2026, 3),
            holidays = holidays
        )
        assertEquals(2, summary.presentCount)
        assertEquals(2, summary.attendanceTotal)
        assertEquals(100, summary.attendancePct)
    }

    @Test
    fun progressHelpers_formatScoresAndComputeAverageIgnoringNotesOnly() {
        assertEquals("45/50 (90%)", formatProgressScore(45.0, 50.0))
        assertEquals("38.5/50 (77%)", formatProgressScore(38.5, 50.0))
        assertEquals("", formatProgressScore(0.0, 0.0))

        val records = listOf(
            ProgressRecord(id = "p1", studentId = "s1", title = "T1", date = "2026-03-01", marks = 40.0, maxMarks = 50.0), // 80%
            ProgressRecord(id = "p2", studentId = "s1", title = "Note", date = "2026-03-02", marks = 0.0, maxMarks = 0.0, note = "Good"),
            ProgressRecord(id = "p3", studentId = "s1", title = "T2", date = "2026-03-03", marks = 60.0, maxMarks = 100.0) // 60%
        )
        assertEquals(70, averageProgressPercent(records))
        assertNull(averageProgressPercent(listOf(records[1])))
    }

    // ---------- feeBreakdown & feeBreakdownAll ----------

    @Test
    fun feeBreakdown_clearsOldestDuesFirstAndTracksPaidThisMonth() {
        val s = student(
            id = "s1",
            joinDate = "2026-01-01",
            monthlyFee = 1500.0,
            feeHistory = listOf(
                FeeChange("2026-01", 1000.0),
                FeeChange("2026-03", 1500.0)
            )
        )
        // As of 2026-04: earlier (Jan-Mar) = 1000+1000+1500 = 3500; this month (Apr) = 1500.
        // Paid 2000 in Jan and 2000 in Apr -> total 4000.
        // Oldest dues cleared first: 3500 earlier covered (earlierDue = 0), 500 left for Apr (thisMonthDue = 1000).
        val pays = listOf(
            Payment(id = "p1", studentId = "s1", date = "2026-01-10", amount = 2000.0),
            Payment(id = "p2", studentId = "s1", date = "2026-04-05", amount = 2000.0),
            Payment(id = "p3", studentId = "other", date = "2026-04-06", amount = 9999.0)
        )

        val b = feeBreakdown(s, pays, asOf = YearMonthKey(2026, 4))
        assertEquals(0.0, b.earlierDue, 0.001)
        assertEquals(1000.0, b.thisMonthDue, 0.001)
        assertEquals(1000.0, b.totalPending, 0.001)
        assertEquals(2000.0, b.paidThisMonth, 0.001)
    }

    @Test
    fun feeBreakdown_carriesForwardUnpaidEarlierDuesWhenPartiallyPaid() {
        val s = student(id = "s1", joinDate = "2026-01-01", monthlyFee = 1000.0)
        // As of 2026-03: earlier (Jan-Feb) = 2000, this month (Mar) = 1000.
        // Paid 500 in Mar -> clears part of Jan, leaving earlierDue = 1500, thisMonthDue = 1000.
        val pays = listOf(
            Payment(id = "p1", studentId = "s1", date = "2026-03-04", amount = 500.0)
        )

        val b = feeBreakdown(s, pays, asOf = YearMonthKey(2026, 3))
        assertEquals(1500.0, b.earlierDue, 0.001)
        assertEquals(1000.0, b.thisMonthDue, 0.001)
        assertEquals(2500.0, b.totalPending, 0.001)
        assertEquals(500.0, b.paidThisMonth, 0.001)
    }

    @Test
    fun feeBreakdown_endedStudentHasZeroThisMonthDueAndEarlierRemainsIfUnpaid() {
        val s = student(
            id = "s1",
            joinDate = "2026-01-01",
            endDate = "2026-02-28",
            monthlyFee = 1200.0
        )
        val pays = listOf(
            Payment(id = "p1", studentId = "s1", date = "2026-01-10", amount = 1200.0)
        )

        val b = feeBreakdown(s, pays, asOf = YearMonthKey(2026, 4))
        assertEquals(1200.0, b.earlierDue, 0.001)
        assertEquals(0.0, b.thisMonthDue, 0.001)
        assertEquals(1200.0, b.totalPending, 0.001)
        assertEquals(0.0, b.paidThisMonth, 0.001)
    }

    @Test
    fun feeBreakdownAll_sumsPerStudentWithoutHidingDuesWithOverpayment() {
        val s1 = student(id = "s1", joinDate = "2026-02-01", monthlyFee = 1000.0)
        val s2 = student(id = "s2", joinDate = "2026-02-01", monthlyFee = 1000.0)
        // As of 2026-03: each expects 1000 earlier + 1000 this month = 2000.
        // s1 paid 5000 (overpaid by 3000); s2 paid 400 in March.
        val pays = listOf(
            Payment(id = "p1", studentId = "s1", date = "2026-02-10", amount = 5000.0),
            Payment(id = "p2", studentId = "s2", date = "2026-03-08", amount = 400.0)
        )

        val total = feeBreakdownAll(listOf(s1, s2), pays, asOf = YearMonthKey(2026, 3))
        assertEquals(600.0, total.earlierDue, 0.001)
        assertEquals(1000.0, total.thisMonthDue, 0.001)
        assertEquals(1600.0, total.totalPending, 0.001)
        assertEquals(400.0, total.paidThisMonth, 0.001)
    }
}


