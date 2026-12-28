package com.example

import java.text.SimpleDateFormat
import java.util.Locale

enum class ExportDataset(val fileSlug: String) {
    STUDENTS("students"),
    PAYMENTS("fee_payments"),
    ATTENDANCE("attendance"),
    HOLIDAYS("holidays"),
    PROGRESS("progress"),
    MESSAGES("messages");

    companion object {
        val DEFAULT_SELECTED: Set<ExportDataset> = setOf(STUDENTS, PAYMENTS)
        val ALL: Set<ExportDataset> = entries.toSet()

        fun isAllSelected(selected: Set<ExportDataset>): Boolean =
            selected.containsAll(ALL)

        fun toggleSelectAll(selected: Set<ExportDataset>): Set<ExportDataset> =
            if (isAllSelected(selected)) emptySet() else ALL
    }
}

enum class ImportKind {
    STUDENTS,
    PAYMENTS,
    ATTENDANCE
}

enum class ImportRowStatus {
    NEW,
    DUPLICATE,
    INVALID
}

enum class ImportIssue {
    MISSING_HEADERS,
    UNCLOSED_QUOTE,
    EMPTY_FILE,
    MISSING_NAME,
    NAME_TOO_LONG,
    INVALID_JOIN_DATE,
    INVALID_DOB,
    INVALID_END_DATE,
    END_BEFORE_JOIN,
    INVALID_FEE,
    PHONE_TOO_LONG,
    GUARDIAN_TOO_LONG,
    GRADE_TOO_LONG,
    SUBJECTS_TOO_LONG,
    NOTES_TOO_LONG,
    INVALID_FEE_HISTORY,
    DUPLICATE_EXISTING_STUDENT,
    DUPLICATE_IN_FILE_STUDENT,
    MISSING_STUDENT,
    STUDENT_NOT_FOUND,
    AMBIGUOUS_STUDENT,
    INVALID_PAYMENT_DATE,
    INVALID_AMOUNT,
    MISSING_MODE,
    MODE_TOO_LONG,
    NOTE_TOO_LONG,
    DUPLICATE_EXISTING_PAYMENT,
    DUPLICATE_IN_FILE_PAYMENT,
    INVALID_ATTENDANCE_DATE,
    INVALID_STATUS,
    DUPLICATE_EXISTING_ATTENDANCE,
    DUPLICATE_IN_FILE_ATTENDANCE
}

data class ExportFilter(
    val studentId: String? = null,
    val fromDate: String = "",
    val toDate: String = ""
) {
    fun isDateRangeValid(): Boolean =
        fromDate.isBlank() || toDate.isBlank() || fromDate <= toDate

    fun matchesDate(isoDate: String): Boolean {
        if (fromDate.isNotBlank() && isoDate < fromDate) return false
        if (toDate.isNotBlank() && isoDate > toDate) return false
        return true
    }
}

data class ExportPackage(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val fileCount: Int
)

data class StudentImportRow(
    val lineNumber: Int,
    val status: ImportRowStatus,
    val issue: ImportIssue? = null,
    val student: Student? = null,
    val rawName: String = "",
    val rawPhone: String = ""
)

data class PaymentImportRow(
    val lineNumber: Int,
    val status: ImportRowStatus,
    val issue: ImportIssue? = null,
    val payment: Payment? = null,
    val studentName: String = "",
    val rawDate: String = "",
    val rawAmount: String = "",
    val rawMode: String = "",
    val includeDuplicate: Boolean = false
)

data class AttendanceImportRow(
    val lineNumber: Int,
    val status: ImportRowStatus,
    val issue: ImportIssue? = null,
    val attendance: Attendance? = null,
    val studentName: String = "",
    val rawDate: String = "",
    val rawStatus: String = ""
)

data class StudentImportPreview(
    val rows: List<StudentImportRow> = emptyList(),
    val fileIssue: ImportIssue? = null,
    val missingColumns: List<String> = emptyList()
) {
    val newCount: Int get() = rows.count { it.status == ImportRowStatus.NEW }
    val duplicateCount: Int get() = rows.count { it.status == ImportRowStatus.DUPLICATE }
    val invalidCount: Int get() = rows.count { it.status == ImportRowStatus.INVALID }
    val toImport: List<Student> get() = rows.mapNotNull { if (it.status == ImportRowStatus.NEW) it.student else null }
}

data class PaymentImportPreview(
    val rows: List<PaymentImportRow> = emptyList(),
    val fileIssue: ImportIssue? = null,
    val missingColumns: List<String> = emptyList()
) {
    val newCount: Int get() = rows.count { it.status == ImportRowStatus.NEW }
    val duplicateCount: Int get() = rows.count { it.status == ImportRowStatus.DUPLICATE }
    val invalidCount: Int get() = rows.count { it.status == ImportRowStatus.INVALID }
    val includedDuplicateCount: Int get() = rows.count { it.status == ImportRowStatus.DUPLICATE && it.includeDuplicate }
    val toImport: List<Payment>
        get() = rows.mapNotNull {
            if (it.status == ImportRowStatus.NEW || (it.status == ImportRowStatus.DUPLICATE && it.includeDuplicate)) {
                it.payment
            } else {
                null
            }
        }
}

data class AttendanceImportPreview(
    val rows: List<AttendanceImportRow> = emptyList(),
    val fileIssue: ImportIssue? = null,
    val missingColumns: List<String> = emptyList()
) {
    val newCount: Int get() = rows.count { it.status == ImportRowStatus.NEW }
    val duplicateCount: Int get() = rows.count { it.status == ImportRowStatus.DUPLICATE }
    val invalidCount: Int get() = rows.count { it.status == ImportRowStatus.INVALID }
    val toImport: List<Attendance> get() = rows.mapNotNull { if (it.status == ImportRowStatus.NEW) it.attendance else null }
}

data class ImportSummary(
    val kind: ImportKind,
    val added: Int,
    val skippedDuplicates: Int,
    val invalid: Int,
    val failed: Int,
    val lastError: String? = null
)

/** Shared canonical CSV columns (1:1 across Export, Templates, and Import). */
object CsvSchemas {
    val STUDENTS = listOf(
        "Name", "DOB", "Joining date", "Ending date", "Fee per month",
        "Guardian", "Phone", "Class", "Subjects", "Total paid", "Pending", "Notes", "Fee history"
    )
    val PAYMENTS = listOf("Receipt No", "Date", "Student", "Amount", "Mode", "Note")
    val ATTENDANCE = listOf("Date", "Student", "Status")
    val HOLIDAYS = listOf("Date", "Title")
    val PROGRESS = listOf("Date", "Student", "Title", "Marks", "Maximum", "Percentage", "Note")
    val MESSAGES = listOf("Student", "Date", "Time", "Sender role", "Sender name", "Message")

    fun formatAmount(v: Double): String {
        val bd = java.math.BigDecimal.valueOf(v).stripTrailingZeros()
        val scale = bd.scale()
        return when {
            scale <= 0 -> bd.toPlainString()
            scale <= 2 -> String.format(Locale.US, "%.2f", v)
            else -> bd.toPlainString()
        }
    }

    fun buildTemplate(kind: ImportKind): ByteArray = when (kind) {
        ImportKind.STUDENTS -> CsvCodec.encodeCsvBytes(STUDENTS, emptyList())
        ImportKind.PAYMENTS -> CsvCodec.encodeCsvBytes(PAYMENTS, emptyList())
        ImportKind.ATTENDANCE -> CsvCodec.encodeCsvBytes(ATTENDANCE, emptyList())
    }

    fun buildStudentsCsv(
        students: List<Student>,
        payments: List<Payment>,
        asOf: YearMonthKey = YearMonthKey.now()
    ): ByteArray {
        val rows = students.sortedBy { it.name.lowercase(Locale.ROOT) }.map { s ->
            val f = feeStat(s, payments, asOf)
            listOf(
                s.name,
                s.dob,
                s.joinDate,
                s.endDate ?: "",
                formatAmount(currentMonthlyFee(s, asOf)),
                s.guardianName,
                s.phone,
                s.grade,
                s.subjects,
                formatAmount(f.paid),
                formatAmount(f.due.coerceAtLeast(0.0)),
                s.notes,
                formatFeeHistoryCsv(s.feeHistory)
            )
        }
        return CsvCodec.encodeCsvBytes(STUDENTS, rows)
    }

    fun buildPaymentsCsv(payments: List<Payment>, studentName: (String) -> String): ByteArray {
        val rows = payments.sortedWith(compareBy<Payment> { it.date }.thenBy { it.id }).map { p ->
            listOf(
                Export.receiptNo(p),
                p.date,
                studentName(p.studentId),
                formatAmount(p.amount),
                p.mode,
                p.note
            )
        }
        return CsvCodec.encodeCsvBytes(PAYMENTS, rows)
    }

    fun buildAttendanceCsv(
        attendance: List<Attendance>,
        studentName: (String) -> String,
        presentLabel: String,
        absentLabel: String
    ): ByteArray {
        val rows = attendance.sortedWith(compareBy<Attendance> { it.date }.thenBy { studentName(it.studentId).lowercase(Locale.ROOT) }).map { a ->
            listOf(
                a.date,
                studentName(a.studentId),
                if (a.present) presentLabel else absentLabel
            )
        }
        return CsvCodec.encodeCsvBytes(ATTENDANCE, rows)
    }

    fun buildHolidaysCsv(holidays: List<Holiday>): ByteArray {
        val rows = holidays.sortedBy { it.date }.map { listOf(it.date, it.title) }
        return CsvCodec.encodeCsvBytes(HOLIDAYS, rows)
    }

    fun buildProgressCsv(progress: List<ProgressRecord>, studentName: (String) -> String): ByteArray {
        val rows = progress.sortedWith(compareBy<ProgressRecord> { it.date }.thenBy { studentName(it.studentId).lowercase(Locale.ROOT) }).map { r ->
            val isScore = r.maxMarks > 0.0
            val pct = if (isScore) ((r.marks * 100.0) / r.maxMarks).toInt().toString() else ""
            listOf(
                r.date,
                studentName(r.studentId),
                r.title,
                if (isScore) formatScoreNumber(r.marks) else "",
                if (isScore) formatScoreNumber(r.maxMarks) else "",
                pct,
                r.note
            )
        }
        return CsvCodec.encodeCsvBytes(PROGRESS, rows)
    }

    fun messageDateIso(m: ChatMessage): String {
        val d = m.createdAt?.toDate() ?: return ""
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d)
    }

    fun messageTimeText(m: ChatMessage): String {
        val d = m.createdAt?.toDate() ?: return ""
        return SimpleDateFormat("HH:mm", Locale.US).format(d)
    }

    /** Messages columns: student, date, time, sender role, sender name, message. Ordered by student, then time. */
    fun buildMessagesCsv(messages: List<ChatMessage>, studentName: (String) -> String): ByteArray {
        val sorted = messages.sortedWith(
            compareBy<ChatMessage> { studentName(it.studentId).lowercase(Locale.ROOT) }
                .thenBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                .thenBy { it.id }
        )
        val rows = sorted.map { m ->
            listOf(
                studentName(m.studentId),
                messageDateIso(m),
                messageTimeText(m),
                m.senderRole,
                m.senderName,
                m.text
            )
        }
        return CsvCodec.encodeCsvBytes(MESSAGES, rows)
    }

    /** Produces one CSV if a single dataset is selected, or one ZIP of CSVs if multiple are selected. */
    fun packageExport(
        datasets: List<Pair<ExportDataset, ByteArray>>,
        dateStamp: String
    ): ExportPackage {
        require(datasets.isNotEmpty()) { "At least one dataset must be selected" }
        return if (datasets.size == 1) {
            val (kind, bytes) = datasets.first()
            ExportPackage(
                fileName = "${kind.fileSlug}_$dateStamp.csv",
                mimeType = "text/csv",
                bytes = bytes,
                fileCount = 1
            )
        } else {
            val zipEntries = datasets.map { (kind, bytes) -> "${kind.fileSlug}_$dateStamp.csv" to bytes }
            ExportPackage(
                fileName = "tuition_export_$dateStamp.zip",
                mimeType = "application/zip",
                bytes = CsvCodec.encodeZipBytes(zipEntries),
                fileCount = datasets.size
            )
        }
    }
}

/** Pure validation & duplicate-detection engine for Student and Payment CSV imports. */
object CsvImportEngine {
    private fun headerIndex(headerCells: List<String>): Map<String, Int> =
        headerCells.mapIndexed { idx, raw -> CsvCodec.unprotectCell(raw).trim().lowercase(Locale.ROOT) to idx }
            .toMap()

    private fun CsvRow.cellAt(map: Map<String, Int>, key: String): String {
        val idx = map[key.lowercase(Locale.ROOT)] ?: return ""
        return cells.getOrNull(idx).orEmpty()
    }

    fun studentDuplicateKey(name: String, phone: String): Pair<String, String> =
        CsvCodec.normalizeNameKey(name) to CsvCodec.normalizePhoneKey(phone)

    fun paymentDuplicateKey(studentId: String, date: String, amount: Double, mode: String): String {
        val exactAmount = java.math.BigDecimal.valueOf(amount).stripTrailingZeros().toPlainString()
        return "$studentId|$date|$exactAmount|${CsvCodec.unprotectCell(mode).trim().lowercase(Locale.ROOT)}"
    }

    fun attendanceDuplicateKey(studentId: String, date: String): String = "${studentId}_$date"

    /**
     * Accepts Present/Absent (case-insensitive) plus the app's localized Hindi/Telugu export labels.
     * Returns null for any other value.
     */
    fun parseAttendanceStatus(raw: String): Boolean? = when (
        CsvCodec.unprotectCell(raw).trim().lowercase(Locale.ROOT)
    ) {
        "present", "उपस्थित", "హాజరు" -> true
        "absent", "अनुपस्थित", "గైర్హాజరు" -> false
        else -> null
    }

    fun previewStudents(csvBytes: ByteArray, existingStudents: List<Student>): StudentImportPreview {
        val parsed = CsvCodec.parseCsv(csvBytes)
        if (parsed.error == "UNCLOSED_QUOTE") {
            return StudentImportPreview(fileIssue = ImportIssue.UNCLOSED_QUOTE)
        }
        if (parsed.rows.isEmpty()) {
            return StudentImportPreview(fileIssue = ImportIssue.EMPTY_FILE)
        }
        val headers = headerIndex(parsed.rows.first().cells)
        val required = listOf("Name", "Joining date", "Fee per month")
        val missing = required.filter { it.lowercase(Locale.ROOT) !in headers }
        if (missing.isNotEmpty()) {
            return StudentImportPreview(fileIssue = ImportIssue.MISSING_HEADERS, missingColumns = missing)
        }

        val existingKeys = existingStudents.map { studentDuplicateKey(it.name, it.phone) }.toSet()
        val seenNewKeys = mutableSetOf<Pair<String, String>>()
        val previewRows = mutableListOf<StudentImportRow>()

        for (row in parsed.rows.drop(1)) {
            val rawName = CsvCodec.unprotectCell(row.cellAt(headers, "Name")).trim()
            val rawDob = row.cellAt(headers, "DOB")
            val rawJoin = row.cellAt(headers, "Joining date")
            val rawEnd = row.cellAt(headers, "Ending date")
            val rawFee = row.cellAt(headers, "Fee per month")
            val rawGuardian = CsvCodec.unprotectCell(row.cellAt(headers, "Guardian")).trim()
            val rawPhone = CsvCodec.cleanPhoneText(row.cellAt(headers, "Phone"))
            val rawGrade = CsvCodec.unprotectCell(row.cellAt(headers, "Class")).trim()
            val rawSubjects = CsvCodec.unprotectCell(row.cellAt(headers, "Subjects")).trim()
            val rawNotes = CsvCodec.unprotectCell(row.cellAt(headers, "Notes")).trim()
            val rawHistory = row.cellAt(headers, "Fee history")

            fun invalid(issue: ImportIssue) {
                previewRows += StudentImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.INVALID,
                    issue = issue,
                    rawName = rawName,
                    rawPhone = rawPhone
                )
            }

            if (rawName.isBlank()) { invalid(ImportIssue.MISSING_NAME); continue }
            if (rawName.length > 120) { invalid(ImportIssue.NAME_TOO_LONG); continue }
            val joinIso = CsvCodec.parseFlexibleDate(rawJoin)
            if (joinIso == null) { invalid(ImportIssue.INVALID_JOIN_DATE); continue }
            val dobIso = if (CsvCodec.unprotectCell(rawDob).isBlank()) "" else {
                CsvCodec.parseFlexibleDate(rawDob) ?: run { invalid(ImportIssue.INVALID_DOB); continue }
            }
            val endIso = if (CsvCodec.unprotectCell(rawEnd).isBlank()) null else {
                CsvCodec.parseFlexibleDate(rawEnd) ?: run { invalid(ImportIssue.INVALID_END_DATE); continue }
            }
            if (endIso != null && endIso < joinIso) { invalid(ImportIssue.END_BEFORE_JOIN); continue }
            val fee = CsvCodec.parseNumber(rawFee)
            if (fee == null || fee < 0.0 || fee > 10_000_000.0) { invalid(ImportIssue.INVALID_FEE); continue }
            if (rawPhone.length > 32) { invalid(ImportIssue.PHONE_TOO_LONG); continue }
            if (rawGuardian.length > 120) { invalid(ImportIssue.GUARDIAN_TOO_LONG); continue }
            if (rawGrade.length > 40) { invalid(ImportIssue.GRADE_TOO_LONG); continue }
            if (rawSubjects.length > 200) { invalid(ImportIssue.SUBJECTS_TOO_LONG); continue }
            if (rawNotes.length > 1000) { invalid(ImportIssue.NOTES_TOO_LONG); continue }
            val (history, historyOk) = CsvCodec.parseFeeHistory(rawHistory)
            if (!historyOk) { invalid(ImportIssue.INVALID_FEE_HISTORY); continue }

            val key = studentDuplicateKey(rawName, rawPhone)
            if (key in existingKeys) {
                previewRows += StudentImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.DUPLICATE,
                    issue = ImportIssue.DUPLICATE_EXISTING_STUDENT,
                    rawName = rawName,
                    rawPhone = rawPhone
                )
                continue
            }
            if (key in seenNewKeys) {
                previewRows += StudentImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.DUPLICATE,
                    issue = ImportIssue.DUPLICATE_IN_FILE_STUDENT,
                    rawName = rawName,
                    rawPhone = rawPhone
                )
                continue
            }
            seenNewKeys += key
            // Never import parentCode or account links; new codes are assigned at save time.
            previewRows += StudentImportRow(
                lineNumber = row.lineNumber,
                status = ImportRowStatus.NEW,
                student = Student(
                    id = "",
                    name = rawName,
                    dob = dobIso,
                    joinDate = joinIso,
                    endDate = endIso,
                    monthlyFee = fee,
                    feeHistory = history,
                    guardianName = rawGuardian,
                    phone = rawPhone,
                    grade = rawGrade,
                    subjects = rawSubjects,
                    notes = rawNotes,
                    parentCode = "",
                    batchTime = ""
                ),
                rawName = rawName,
                rawPhone = rawPhone
            )
        }
        return StudentImportPreview(rows = previewRows)
    }

    fun previewPayments(
        csvBytes: ByteArray,
        existingStudents: List<Student>,
        existingPayments: List<Payment>
    ): PaymentImportPreview {
        val parsed = CsvCodec.parseCsv(csvBytes)
        if (parsed.error == "UNCLOSED_QUOTE") {
            return PaymentImportPreview(fileIssue = ImportIssue.UNCLOSED_QUOTE)
        }
        if (parsed.rows.isEmpty()) {
            return PaymentImportPreview(fileIssue = ImportIssue.EMPTY_FILE)
        }
        val headers = headerIndex(parsed.rows.first().cells)
        val required = listOf("Date", "Student", "Amount", "Mode")
        val missing = required.filter { it.lowercase(Locale.ROOT) !in headers }
        if (missing.isNotEmpty()) {
            return PaymentImportPreview(fileIssue = ImportIssue.MISSING_HEADERS, missingColumns = missing)
        }

        val studentsByName = existingStudents.groupBy { CsvCodec.normalizeNameKey(it.name) }
        val existingKeys = existingPayments.map {
            paymentDuplicateKey(it.studentId, it.date, it.amount, it.mode)
        }.toSet()
        val seenNewKeys = mutableSetOf<String>()
        val previewRows = mutableListOf<PaymentImportRow>()

        for (row in parsed.rows.drop(1)) {
            val rawDate = CsvCodec.unprotectCell(row.cellAt(headers, "Date")).trim()
            val rawStudent = CsvCodec.unprotectCell(row.cellAt(headers, "Student")).trim()
            val rawAmount = CsvCodec.unprotectCell(row.cellAt(headers, "Amount")).trim()
            val rawMode = CsvCodec.unprotectCell(row.cellAt(headers, "Mode")).trim()
            val rawNote = CsvCodec.unprotectCell(row.cellAt(headers, "Note")).trim()

            fun invalid(issue: ImportIssue) {
                previewRows += PaymentImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.INVALID,
                    issue = issue,
                    studentName = rawStudent,
                    rawDate = rawDate,
                    rawAmount = rawAmount,
                    rawMode = rawMode
                )
            }

            if (rawStudent.isBlank()) { invalid(ImportIssue.MISSING_STUDENT); continue }
            val matches = studentsByName[CsvCodec.normalizeNameKey(rawStudent)].orEmpty()
            if (matches.isEmpty()) { invalid(ImportIssue.STUDENT_NOT_FOUND); continue }
            if (matches.size > 1) { invalid(ImportIssue.AMBIGUOUS_STUDENT); continue }
            val student = matches.first()

            val dateIso = CsvCodec.parseFlexibleDate(rawDate)
            if (dateIso == null) { invalid(ImportIssue.INVALID_PAYMENT_DATE); continue }
            val amount = CsvCodec.parseNumber(rawAmount)
            if (amount == null || amount <= 0.0 || amount > 10_000_000.0) { invalid(ImportIssue.INVALID_AMOUNT); continue }
            if (rawMode.isBlank()) { invalid(ImportIssue.MISSING_MODE); continue }
            if (rawMode.length > 40) { invalid(ImportIssue.MODE_TOO_LONG); continue }
            if (rawNote.length > 300) { invalid(ImportIssue.NOTE_TOO_LONG); continue }

            val payment = Payment(
                id = "",
                studentId = student.id,
                date = dateIso,
                amount = amount,
                mode = rawMode,
                note = rawNote,
                createdAt = null
            )
            val key = paymentDuplicateKey(student.id, dateIso, amount, rawMode)
            if (key in existingKeys) {
                previewRows += PaymentImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.DUPLICATE,
                    issue = ImportIssue.DUPLICATE_EXISTING_PAYMENT,
                    payment = payment,
                    studentName = student.name,
                    rawDate = dateIso,
                    rawAmount = CsvSchemas.formatAmount(amount),
                    rawMode = rawMode
                )
                continue
            }
            if (key in seenNewKeys) {
                previewRows += PaymentImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.DUPLICATE,
                    issue = ImportIssue.DUPLICATE_IN_FILE_PAYMENT,
                    payment = payment,
                    studentName = student.name,
                    rawDate = dateIso,
                    rawAmount = CsvSchemas.formatAmount(amount),
                    rawMode = rawMode
                )
                continue
            }
            seenNewKeys += key
            previewRows += PaymentImportRow(
                lineNumber = row.lineNumber,
                status = ImportRowStatus.NEW,
                payment = payment,
                studentName = student.name,
                rawDate = dateIso,
                rawAmount = CsvSchemas.formatAmount(amount),
                rawMode = rawMode
            )
        }
        return PaymentImportPreview(rows = previewRows)
    }

    fun previewAttendance(
        csvBytes: ByteArray,
        existingStudents: List<Student>,
        existingAttendance: List<Attendance>
    ): AttendanceImportPreview {
        val parsed = CsvCodec.parseCsv(csvBytes)
        if (parsed.error == "UNCLOSED_QUOTE") {
            return AttendanceImportPreview(fileIssue = ImportIssue.UNCLOSED_QUOTE)
        }
        if (parsed.rows.isEmpty()) {
            return AttendanceImportPreview(fileIssue = ImportIssue.EMPTY_FILE)
        }
        val headers = headerIndex(parsed.rows.first().cells)
        val required = listOf("Date", "Student", "Status")
        val missing = required.filter { it.lowercase(Locale.ROOT) !in headers }
        if (missing.isNotEmpty()) {
            return AttendanceImportPreview(fileIssue = ImportIssue.MISSING_HEADERS, missingColumns = missing)
        }

        val studentsByName = existingStudents.groupBy { CsvCodec.normalizeNameKey(it.name) }
        val existingKeys = existingAttendance.map { attendanceDuplicateKey(it.studentId, it.date) }.toSet()
        val seenNewKeys = mutableSetOf<String>()
        val previewRows = mutableListOf<AttendanceImportRow>()

        for (row in parsed.rows.drop(1)) {
            val rawDate = CsvCodec.unprotectCell(row.cellAt(headers, "Date")).trim()
            val rawStudent = CsvCodec.unprotectCell(row.cellAt(headers, "Student")).trim()
            val rawStatus = CsvCodec.unprotectCell(row.cellAt(headers, "Status")).trim()

            fun invalid(issue: ImportIssue) {
                previewRows += AttendanceImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.INVALID,
                    issue = issue,
                    studentName = rawStudent,
                    rawDate = rawDate,
                    rawStatus = rawStatus
                )
            }

            if (rawStudent.isBlank()) { invalid(ImportIssue.MISSING_STUDENT); continue }
            val matches = studentsByName[CsvCodec.normalizeNameKey(rawStudent)].orEmpty()
            if (matches.isEmpty()) { invalid(ImportIssue.STUDENT_NOT_FOUND); continue }
            if (matches.size > 1) { invalid(ImportIssue.AMBIGUOUS_STUDENT); continue }
            val student = matches.first()

            val dateIso = CsvCodec.parseFlexibleDate(rawDate)
            if (dateIso == null) { invalid(ImportIssue.INVALID_ATTENDANCE_DATE); continue }

            val present = parseAttendanceStatus(rawStatus)
            if (present == null) { invalid(ImportIssue.INVALID_STATUS); continue }

            val record = Attendance(
                id = "${student.id}_$dateIso",
                studentId = student.id,
                date = dateIso,
                present = present
            )
            val key = attendanceDuplicateKey(student.id, dateIso)
            if (key in existingKeys) {
                previewRows += AttendanceImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.DUPLICATE,
                    issue = ImportIssue.DUPLICATE_EXISTING_ATTENDANCE,
                    attendance = record,
                    studentName = student.name,
                    rawDate = dateIso,
                    rawStatus = rawStatus
                )
                continue
            }
            if (key in seenNewKeys) {
                previewRows += AttendanceImportRow(
                    lineNumber = row.lineNumber,
                    status = ImportRowStatus.DUPLICATE,
                    issue = ImportIssue.DUPLICATE_IN_FILE_ATTENDANCE,
                    attendance = record,
                    studentName = student.name,
                    rawDate = dateIso,
                    rawStatus = rawStatus
                )
                continue
            }
            seenNewKeys += key
            previewRows += AttendanceImportRow(
                lineNumber = row.lineNumber,
                status = ImportRowStatus.NEW,
                attendance = record,
                studentName = student.name,
                rawDate = dateIso,
                rawStatus = rawStatus
            )
        }
        return AttendanceImportPreview(rows = previewRows)
    }
}
