package com.example

import com.google.firebase.Timestamp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.Date
import java.util.zip.ZipInputStream

class ExportImportTest {

    @Test
    fun csvCodec_writesUtf8BomProtectsFormulasAndParsesQuotedContent() {
        val header = listOf("Name", "Phone", "Note")
        val rows = listOf(
            listOf("ఆర్య / आर्या", "+91 9876543210", "=SUM(A1:A2), \"quoted\"\nline2"),
            listOf("Normal", "-12345", "@cmd")
        )

        val bytes = CsvCodec.encodeCsvBytes(header, rows)
        // UTF-8 BOM bytes: EF BB BF
        assertEquals(0xEF.toByte(), bytes[0])
        assertEquals(0xBB.toByte(), bytes[1])
        assertEquals(0xBF.toByte(), bytes[2])

        val rawText = String(bytes, StandardCharsets.UTF_8)
        assertTrue(rawText.contains("'+91 9876543210"))
        assertTrue(rawText.contains("'=SUM(A1:A2)"))
        assertTrue(rawText.contains("'-12345"))
        assertTrue(rawText.contains("'@cmd"))

        // Parse WITH BOM
        val parsedWithBom = CsvCodec.parseCsv(bytes)
        assertNull(parsedWithBom.error)
        assertEquals(3, parsedWithBom.rows.size)
        assertEquals("Name", parsedWithBom.rows[0].cells[0])
        assertEquals(2, parsedWithBom.rows[1].lineNumber)
        assertEquals(4, parsedWithBom.rows[2].lineNumber) // multiline cell in row 1 shifts line number
        assertEquals("ఆర్య / आर्या", CsvCodec.unprotectCell(parsedWithBom.rows[1].cells[0]))
        assertEquals("+91 9876543210", CsvCodec.cleanPhoneText(parsedWithBom.rows[1].cells[1]))
        assertEquals("=SUM(A1:A2), \"quoted\"\nline2", CsvCodec.unprotectCell(parsedWithBom.rows[1].cells[2]))
        assertEquals("-12345", CsvCodec.unprotectCell(parsedWithBom.rows[2].cells[1]))
        assertEquals("@cmd", CsvCodec.unprotectCell(parsedWithBom.rows[2].cells[2]))

        // Parse WITHOUT BOM
        val noBomBytes = rawText.removePrefix("\uFEFF").toByteArray(StandardCharsets.UTF_8)
        val parsedNoBom = CsvCodec.parseCsv(noBomBytes)
        assertNull(parsedNoBom.error)
        assertEquals(parsedWithBom.rows, parsedNoBom.rows)
    }

    @Test
    fun csvCodec_detectsUnclosedQuote() {
        val parsed = CsvCodec.parseCsv("Name,Note\nAarav,\"unclosed text")
        assertEquals("UNCLOSED_QUOTE", parsed.error)
    }

    @Test
    fun csvCodec_parsesFlexibleDatesAndRejectsInvalidCalendarDates() {
        assertEquals("2026-04-05", CsvCodec.parseFlexibleDate("2026-04-05"))
        assertEquals("2026-04-05", CsvCodec.parseFlexibleDate("05-04-2026"))
        assertEquals("2026-04-05", CsvCodec.parseFlexibleDate("5-4-2026"))
        assertNull(CsvCodec.parseFlexibleDate("30-02-2026"))
        assertNull(CsvCodec.parseFlexibleDate("2026-02-30"))
        assertNull(CsvCodec.parseFlexibleDate("2026/04/05"))
        assertNull(CsvCodec.parseFlexibleDate("not-a-date"))
    }

    @Test
    fun csvCodec_normalizesPhonesAsTextWithoutNumericLoss() {
        assertEquals("9876543210", CsvCodec.normalizePhoneKey("+91 98765 43210"))
        assertEquals("9876543210", CsvCodec.normalizePhoneKey("09876543210"))
        assertEquals("9876543210", CsvCodec.normalizePhoneKey("9876543210"))
        assertEquals("9876543210", CsvCodec.cleanPhoneText("'9876543210"))
        assertEquals("+91 9876543210", CsvCodec.cleanPhoneText("'+91 9876543210"))
    }

    @Test
    fun csvCodec_parsesFeeHistory() {
        val (valid, ok) = CsvCodec.parseFeeHistory("2026-01:1000; 2026-04:1500")
        assertTrue(ok)
        assertEquals(2, valid.size)
        assertEquals("2026-01", valid[0].from)
        assertEquals(1000.0, valid[0].fee, 0.001)
        assertEquals("2026-04", valid[1].from)
        assertEquals(1500.0, valid[1].fee, 0.001)

        val (_, badOk) = CsvCodec.parseFeeHistory("bad-entry")
        assertFalse(badOk)
    }

    @Test
    fun selectionAndPackaging_defaultAndSingleVsZipAndMessagesOrder() {
        assertEquals(setOf(ExportDataset.STUDENTS, ExportDataset.PAYMENTS), ExportDataset.DEFAULT_SELECTED)
        assertFalse(ExportDataset.MESSAGES in ExportDataset.DEFAULT_SELECTED)
        assertFalse(ExportDataset.isAllSelected(ExportDataset.DEFAULT_SELECTED))

        val all = ExportDataset.toggleSelectAll(ExportDataset.DEFAULT_SELECTED)
        assertTrue(ExportDataset.isAllSelected(all))
        assertEquals(emptySet<ExportDataset>(), ExportDataset.toggleSelectAll(all))

        // Date filter validation
        assertTrue(ExportFilter(fromDate = "2026-01-01", toDate = "2026-02-01").isDateRangeValid())
        assertFalse(ExportFilter(fromDate = "2026-03-01", toDate = "2026-02-01").isDateRangeValid())
        assertTrue(ExportFilter(fromDate = "2026-01-01", toDate = "2026-01-31").matchesDate("2026-01-15"))
        assertFalse(ExportFilter(fromDate = "2026-01-01", toDate = "2026-01-31").matchesDate("2026-02-01"))

        // Single dataset -> CSV
        val oneBytes = CsvCodec.encodeCsvBytes(listOf("Date", "Title"), listOf(listOf("2026-01-26", "Republic Day")))
        val singlePkg = CsvSchemas.packageExport(listOf(ExportDataset.HOLIDAYS to oneBytes), "2026-12-27")
        assertEquals("holidays_2026-12-27.csv", singlePkg.fileName)
        assertEquals("text/csv", singlePkg.mimeType)
        assertEquals(1, singlePkg.fileCount)
        assertArrayEquals(oneBytes, singlePkg.bytes)

        // Multiple datasets -> ZIP containing each CSV
        val msgs = listOf(
            ChatMessage(id = "m2", studentId = "s2", senderRole = "PARENT", senderName = "Rao", text = "Hello", createdAt = Timestamp(Date(2000L))),
            ChatMessage(id = "m3", studentId = "s1", senderRole = "TEACHER", senderName = "Ma'am", text = "Second", createdAt = Timestamp(Date(3000L))),
            ChatMessage(id = "m1", studentId = "s1", senderRole = "PARENT", senderName = "Devi", text = "First", createdAt = Timestamp(Date(1000L)))
        )
        val names = mapOf("s1" to "Aarav", "s2" to "Zoya")
        val msgBytes = CsvSchemas.buildMessagesCsv(msgs) { names[it] ?: "Unknown" }

        val multiPkg = CsvSchemas.packageExport(
            listOf(ExportDataset.HOLIDAYS to oneBytes, ExportDataset.MESSAGES to msgBytes),
            "2026-12-27"
        )
        assertEquals("tuition_export_2026-12-27.zip", multiPkg.fileName)
        assertEquals("application/zip", multiPkg.mimeType)
        assertEquals(2, multiPkg.fileCount)

        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(multiPkg.bytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entries[e.name] = zis.readBytes()
                e = zis.nextEntry
            }
        }
        assertEquals(setOf("holidays_2026-12-27.csv", "messages_2026-12-27.csv"), entries.keys)

        // Verify messages columns and order: student name, then time
        val parsedMsg = CsvCodec.parseCsv(entries.getValue("messages_2026-12-27.csv"))
        assertEquals(
            listOf("Student", "Date", "Time", "Sender role", "Sender name", "Message"),
            parsedMsg.rows[0].cells
        )
        assertEquals("Aarav", parsedMsg.rows[1].cells[0])
        assertEquals("First", parsedMsg.rows[1].cells[5])
        assertEquals("Aarav", parsedMsg.rows[2].cells[0])
        assertEquals("Second", parsedMsg.rows[2].cells[5])
        assertEquals("Zoya", parsedMsg.rows[3].cells[0])
        assertEquals("Hello", parsedMsg.rows[3].cells[5])
    }

    @Test
    fun studentImport_checksDuplicatesValidationAndIgnoresParentCodes() {
        val existing = listOf(
            Student(id = "s1", name = "Aarav Kumar", phone = "+91 9876543210", joinDate = "2026-01-01", monthlyFee = 1000.0)
        )
        val csv = """
            Name,DOB,Joining date,Ending date,Fee per month,Guardian,Phone,Class,Subjects,Parent code,Notes
            Aarav Kumar,01-02-2015,01-01-2026,,1000,Ramesh,09876543210,6th,Math,OLD12345,existing dup
            Priya Sharma,,10-02-2026,,1200,Sita,9123456780,7th,"Math, Science",HACK9999,new student
            Priya Sharma,,10-02-2026,,1200,Sita,+91 91234 56780,7th,Math,OTHER123,in-file dup
            Bad Dates,,2026-05-01,2026-04-01,1000,G,9000000001,8th,English,,end before join
            Bad Fee,,2026-05-01,,-50,G,9000000002,8th,English,,negative fee
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val preview = CsvImportEngine.previewStudents(csv, existing)
        assertNull(preview.fileIssue)
        assertEquals(1, preview.newCount)
        assertEquals(2, preview.duplicateCount)
        assertEquals(2, preview.invalidCount)

        assertEquals(ImportIssue.DUPLICATE_EXISTING_STUDENT, preview.rows[0].issue)
        assertEquals(ImportRowStatus.NEW, preview.rows[1].status)
        assertEquals("2026-02-10", preview.rows[1].student?.joinDate)
        assertEquals("Math, Science", preview.rows[1].student?.subjects)
        assertEquals("", preview.rows[1].student?.parentCode) // never imported
        assertEquals(ImportIssue.DUPLICATE_IN_FILE_STUDENT, preview.rows[2].issue)
        assertEquals(ImportIssue.END_BEFORE_JOIN, preview.rows[3].issue)
        assertEquals(ImportIssue.INVALID_FEE, preview.rows[4].issue)
    }

    @Test
    fun paymentImport_checksStudentMatchingDuplicatesAndIncludeOptIn() {
        val students = listOf(
            Student(id = "s1", name = "Aarav"),
            Student(id = "s2", name = "Kiran"),
            Student(id = "s3", name = "Kiran")
        )
        val existingPayments = listOf(
            Payment(id = "p1", studentId = "s1", date = "2026-01-15", amount = 1000.0, mode = "Cash")
        )
        val csv = """
            Receipt No,Date,Student,Amount,Mode,Note
            R000001,15-01-2026,Aarav,1000,Cash,existing
            R000002,2026-02-15,Aarav,1000,UPI,new
            R000003,15-02-2026,Aarav,1000,upi,in-file dup
            R000004,2026-02-16,Missing Kid,500,Cash,not found
            R000005,2026-02-17,Kiran,500,Cash,ambiguous
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val preview = CsvImportEngine.previewPayments(csv, students, existingPayments)
        assertNull(preview.fileIssue)
        assertEquals(1, preview.newCount)
        assertEquals(2, preview.duplicateCount)
        assertEquals(2, preview.invalidCount)
        assertEquals(1, preview.toImport.size)

        assertEquals(ImportIssue.DUPLICATE_EXISTING_PAYMENT, preview.rows[0].issue)
        assertEquals(ImportIssue.DUPLICATE_IN_FILE_PAYMENT, preview.rows[2].issue)
        assertEquals(ImportIssue.STUDENT_NOT_FOUND, preview.rows[3].issue)
        assertEquals(ImportIssue.AMBIGUOUS_STUDENT, preview.rows[4].issue)

        // Opting in a genuine duplicate adds it to toImport
        val withOptIn = preview.copy(
            rows = preview.rows.mapIndexed { idx, r -> if (idx == 0) r.copy(includeDuplicate = true) else r }
        )
        assertEquals(1, withOptIn.includedDuplicateCount)
        assertEquals(2, withOptIn.toImport.size)
        assertTrue(withOptIn.toImport.all { it.createdAt == null })
    }

    @Test
    fun exportImportRoundTrip_studentsAndPaymentsReimportAddsNothingAndNoAlerts() {
        val students = listOf(
            Student(
                id = "s1",
                name = "కవిత",
                dob = "2014-06-12",
                joinDate = "2026-01-01",
                monthlyFee = 1500.0,
                feeHistory = listOf(FeeChange("2026-01", 1000.0), FeeChange("2026-03", 1500.0)),
                guardianName = "राकेश",
                phone = "+91 9988776655",
                grade = "8th",
                subjects = "Math, Science",
                notes = "=needs extra practice",
                parentCode = "SECRET99"
            )
        )
        val payments = listOf(
            Payment(id = "p1", studentId = "s1", date = "2026-01-10", amount = 1000.0, mode = "UPI", note = "జనవరి/Jan, fee", createdAt = Timestamp(Date(5000L)))
        )

        // Export -> import into empty DB produces clean NEW rows
        val studentCsv = CsvSchemas.buildStudentsCsv(students, payments, asOf = YearMonthKey(2026, 3))
        val importedStudents = CsvImportEngine.previewStudents(studentCsv, emptyList())
        assertEquals(1, importedStudents.newCount)
        assertEquals(0, importedStudents.invalidCount)
        val sOut = importedStudents.toImport.single()
        assertEquals("కవిత", sOut.name)
        assertEquals("राकेश", sOut.guardianName)
        assertEquals("+91 9988776655", sOut.phone)
        assertEquals("=needs extra practice", sOut.notes)
        assertEquals("", sOut.parentCode)
        assertEquals(2, sOut.feeHistory.size)
        assertEquals(1000.0, sOut.feeHistory[0].fee, 0.001)
        assertEquals(1500.0, sOut.feeHistory[1].fee, 0.001)

        // Re-import against existing students adds nothing
        val reimportStudents = CsvImportEngine.previewStudents(studentCsv, students)
        assertEquals(0, reimportStudents.newCount)
        assertEquals(1, reimportStudents.duplicateCount)
        assertEquals(0, reimportStudents.invalidCount)

        // Payments export -> import into empty payments produces NEW row without createdAt
        val paymentCsv = CsvSchemas.buildPaymentsCsv(payments) { "కవిత" }
        val importedPayments = CsvImportEngine.previewPayments(paymentCsv, students, emptyList())
        assertEquals(1, importedPayments.newCount)
        assertEquals(0, importedPayments.invalidCount)
        val pOut = importedPayments.toImport.single().copy(id = "imported1")
        assertEquals("s1", pOut.studentId)
        assertEquals("2026-01-10", pOut.date)
        assertEquals(1000.0, pOut.amount, 0.001)
        assertEquals("UPI", pOut.mode)
        assertNull(pOut.createdAt)

        // Re-import against existing payments adds nothing
        val reimportPayments = CsvImportEngine.previewPayments(paymentCsv, students, payments)
        assertEquals(0, reimportPayments.newCount)
        assertEquals(1, reimportPayments.duplicateCount)
        assertEquals(0, reimportPayments.invalidCount)

        val alertText = object : AlertText {
            override fun studentFallback() = "Student"
            override fun claimNewTitle() = ""
            override fun claimNewBody(studentName: String, amount: String) = ""
            override fun hwParentTitle() = ""
            override fun hwParentBody(studentName: String, hwTitle: String) = ""
            override fun msgParentTitle(studentName: String) = ""
            override fun msgBodyFallback() = ""
            override fun annTitle(annTitle: String) = ""
            override fun annBodyFallback() = ""
            override fun hwTeacherTitle(studentName: String) = ""
            override fun hwTeacherBody(hwTitle: String) = ""
            override fun paymentTitle(studentName: String) = "Paid: $studentName"
            override fun paymentBody(amount: String) = amount
            override fun claimRejectedTitle() = ""
            override fun claimRejectedBody(studentName: String, amount: String) = ""
            override fun msgTeacherTitle(studentName: String) = ""
            override fun entryTitle(studentName: String) = ""
            override fun entryBody(time: String) = ""
            override fun exitTitle(studentName: String) = ""
            override fun exitBody(time: String) = ""
            override fun progressTitle(studentName: String) = ""
            override fun progressBody(title: String, scoreText: String) = ""
        }

        // Imported payment without createdAt triggers ZERO parent alerts (even with sinceMs == null)
        val alerts = NotificationLogic.evaluateParentPaymentAlerts(
            payments = listOf(pOut),
            linkedIds = setOf("s1"),
            studentNames = mapOf("s1" to "కవిత"),
            text = alertText,
            sinceMs = null
        )
        assertTrue(alerts.isEmpty())
        assertNotNull(
            NotificationLogic.evaluateParentPaymentAlerts(
                payments = payments,
                linkedIds = setOf("s1"),
                studentNames = mapOf("s1" to "కవిత"),
                text = alertText,
                sinceMs = null
            ).firstOrNull()
        )
    }

    @Test
    fun attendanceImport_validatesStatusesDatesStudentsAndNeverOverwrites() {
        val students = listOf(
            Student(id = "s1", name = "Aarav"),
            Student(id = "s2", name = "Diya"),
            Student(id = "s3", name = "Kiran"),
            Student(id = "s4", name = "Kiran")
        )
        val existingAttendance = listOf(
            Attendance(id = "s1_2026-01-10", studentId = "s1", date = "2026-01-10", present = true)
        )
        val csv = """
            Date,Student,Status
            10-01-2026,Aarav,Absent
            11-01-2026,Aarav,Present
            2026-01-11,Aarav,Absent
            2026-01-12,Diya,absent
            2026-01-13,Diya,उपस्थित
            2026-01-14,Diya,గైర్హాజరు
            2026-01-15,Aarav,Late
            30-02-2026,Aarav,Present
            2026-01-16,Unknown,Present
            2026-01-16,Kiran,Present
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val preview = CsvImportEngine.previewAttendance(csv, students, existingAttendance)
        assertNull(preview.fileIssue)
        assertEquals(4, preview.newCount)
        assertEquals(2, preview.duplicateCount)
        assertEquals(4, preview.invalidCount)

        // Existing record is skipped even though status differs (never overwrites)
        assertEquals(ImportRowStatus.DUPLICATE, preview.rows[0].status)
        assertEquals(ImportIssue.DUPLICATE_EXISTING_ATTENDANCE, preview.rows[0].issue)
        // New rows keep exact dates and statuses
        assertEquals(ImportRowStatus.NEW, preview.rows[1].status)
        assertEquals("s1_2026-01-11", preview.rows[1].attendance?.id)
        assertEquals("2026-01-11", preview.rows[1].attendance?.date)
        assertEquals(true, preview.rows[1].attendance?.present)
        // In-file duplicate on same student+date is skipped
        assertEquals(ImportIssue.DUPLICATE_IN_FILE_ATTENDANCE, preview.rows[2].issue)
        // Lowercase English + Hindi + Telugu statuses accepted
        assertEquals(false, preview.rows[3].attendance?.present)
        assertEquals(true, preview.rows[4].attendance?.present)
        assertEquals(false, preview.rows[5].attendance?.present)
        // Invalid status, date, missing student, ambiguous student
        assertEquals(ImportIssue.INVALID_STATUS, preview.rows[6].issue)
        assertEquals(ImportIssue.INVALID_ATTENDANCE_DATE, preview.rows[7].issue)
        assertEquals(ImportIssue.STUDENT_NOT_FOUND, preview.rows[8].issue)
        assertEquals(ImportIssue.AMBIGUOUS_STUDENT, preview.rows[9].issue)

        // Export -> re-import attendance round trip adds nothing
        val names = students.associate { it.id to it.name }
        val exported = CsvSchemas.buildAttendanceCsv(preview.toImport, { names[it] ?: "?" }, "Present", "Absent")
        val reimport = CsvImportEngine.previewAttendance(exported, students, preview.toImport)
        assertEquals(0, reimport.newCount)
        assertEquals(4, reimport.duplicateCount)
        assertEquals(0, reimport.invalidCount)
    }

    @Test
    fun oldAppColumnLayout_studentsWithoutFeeHistoryAndIgnoredSummaryColumns() {
        // Exact 12-column layout from the old Tuition-Tracker app (no "Fee history" column).
        val oldStudentsCsv = """
            Name,DOB,Joining date,Ending date,Fee per month,Guardian,Phone,Class,Subjects,Total paid,Pending,Notes
            Meera,15-08-2013,03-01-2025,,1250.50,Suresh,+91 9000011111,7th,"Math, English",IGNORED_VAL,999999,Old import
            Rohan,,2025-02-14,2025-12-31,999.75,Anita,9000022222,8th,Science,,,-
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val preview = CsvImportEngine.previewStudents(oldStudentsCsv, emptyList())
        assertNull(preview.fileIssue)
        assertEquals(2, preview.newCount)
        assertEquals(0, preview.invalidCount)

        val meera = preview.toImport[0]
        assertEquals("2013-08-15", meera.dob)
        assertEquals("2025-01-03", meera.joinDate)
        assertNull(meera.endDate)
        assertEquals(1250.50, meera.monthlyFee, 0.0)
        assertEquals("+91 9000011111", meera.phone)
        assertTrue(meera.feeHistory.isEmpty())
        assertEquals("", meera.parentCode)

        val rohan = preview.toImport[1]
        assertEquals("2025-02-14", rohan.joinDate)
        assertEquals("2025-12-31", rohan.endDate)
        assertEquals(999.75, rohan.monthlyFee, 0.0)
        assertTrue(rohan.feeHistory.isEmpty())
    }

    @Test
    fun oldAppColumnLayout_paymentsIgnoresReceiptNoAndKeepsExactDatesAndAmounts() {
        val students = listOf(Student(id = "s1", name = "Meera"))
        val oldPaymentsCsv = """
            Receipt No,Date,Student,Amount,Mode,Note
            OLD-99999,05-03-2025,Meera,1250.50,Cash,March fee
            =BAD_FORMULA,2025-03-05,Meera,1250.51,Cash,Exact paise diff
            ,06-03-2025,Meera,1000.255,UPI,Exact decimal
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val preview = CsvImportEngine.previewPayments(oldPaymentsCsv, students, emptyList())
        assertNull(preview.fileIssue)
        assertEquals(3, preview.newCount)
        assertEquals(0, preview.duplicateCount)
        assertEquals(0, preview.invalidCount)

        val p0 = preview.toImport[0]
        val p1 = preview.toImport[1]
        val p2 = preview.toImport[2]
        assertEquals("2025-03-05", p0.date)
        assertEquals(1250.50, p0.amount, 0.0)
        assertEquals("2025-03-05", p1.date)
        assertEquals(1250.51, p1.amount, 0.0)
        assertEquals("2025-03-06", p2.date)
        assertEquals(1000.255, p2.amount, 0.0)
        assertEquals("1000.255", CsvSchemas.formatAmount(p2.amount))
        assertTrue(preview.toImport.all { it.createdAt == null })
        // Distinct sub-paise amounts also remain distinct in duplicate keys
        assertFalse(
            CsvImportEngine.paymentDuplicateKey("s1", "2025-03-06", 1000.255, "UPI") ==
                CsvImportEngine.paymentDuplicateKey("s1", "2025-03-06", 1000.256, "UPI")
        )
    }
}
