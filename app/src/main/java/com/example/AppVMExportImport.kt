package com.example

import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private const val EXPORT_IMPORT_PAGE_SIZE = 200L
private const val MAX_IMPORT_BYTES = 10 * 1024 * 1024 // 10 MB safety cap
private const val PAYMENT_BATCH_SIZE = 400 // 1 write per payment = 400 <= 500
private const val ATTENDANCE_BATCH_SIZE = 400 // 1 write per attendance record = 400 <= 500

class ExportImportState {
    val exporting = MutableStateFlow(false)
    val exportProgress = MutableStateFlow(0f)
    val exportStatus = MutableStateFlow<String?>(null)
    val exportError = MutableStateFlow<String?>(null)

    val importKind = MutableStateFlow(ImportKind.STUDENTS)
    val importFileName = MutableStateFlow<String?>(null)
    val loadingPreview = MutableStateFlow(false)
    val importing = MutableStateFlow(false)
    val importError = MutableStateFlow<String?>(null)
    val studentPreview = MutableStateFlow<StudentImportPreview?>(null)
    val paymentPreview = MutableStateFlow<PaymentImportPreview?>(null)
    val attendancePreview = MutableStateFlow<AttendanceImportPreview?>(null)
    val importSummary = MutableStateFlow<ImportSummary?>(null)

    fun clearPreview() {
        importFileName.value = null
        importError.value = null
        studentPreview.value = null
        paymentPreview.value = null
        attendancePreview.value = null
    }

    fun reset() {
        exporting.value = false
        exportProgress.value = 0f
        exportStatus.value = null
        exportError.value = null
        importKind.value = ImportKind.STUDENTS
        loadingPreview.value = false
        importing.value = false
        clearPreview()
        importSummary.value = null
    }
}

private suspend fun <T : Any> fetchPaged(
    baseQuery: Query,
    cls: Class<T>,
    withId: (T, String) -> T,
    estimateTimestamps: Boolean = false,
    onPageLoaded: (Int) -> Unit = {}
): List<T> {
    val out = mutableListOf<T>()
    var lastDoc: DocumentSnapshot? = null
    val behavior = if (estimateTimestamps) {
        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    } else {
        DocumentSnapshot.ServerTimestampBehavior.NONE
    }
    while (true) {
        currentCoroutineContext().ensureActive()
        val q = if (lastDoc != null) {
            baseQuery.startAfter(lastDoc).limit(EXPORT_IMPORT_PAGE_SIZE)
        } else {
            baseQuery.limit(EXPORT_IMPORT_PAGE_SIZE)
        }
        val snap = q.get().await()
        currentCoroutineContext().ensureActive()
        val docs = snap.documents
        if (docs.isEmpty()) break
        docs.forEach { d ->
            d.toObject(cls, behavior)?.let { out += withId(it, d.id) }
        }
        onPageLoaded(out.size)
        if (docs.size < EXPORT_IMPORT_PAGE_SIZE.toInt()) break
        lastDoc = docs.last()
    }
    return out
}

private fun startOfDayTimestamp(iso: String): Timestamp? {
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(iso) ?: return null
    val cal = Calendar.getInstance().apply {
        time = parsed
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return Timestamp(cal.time)
}

private fun endOfDayTimestamp(iso: String): Timestamp? {
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(iso) ?: return null
    val cal = Calendar.getInstance().apply {
        time = parsed
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }
    return Timestamp(cal.time)
}

private fun AppVM.datasetLabel(kind: ExportDataset): String = when (kind) {
    ExportDataset.STUDENTS -> str(R.string.expimp_ds_students)
    ExportDataset.PAYMENTS -> str(R.string.expimp_ds_payments)
    ExportDataset.ATTENDANCE -> str(R.string.expimp_ds_attendance)
    ExportDataset.HOLIDAYS -> str(R.string.expimp_ds_holidays)
    ExportDataset.PROGRESS -> str(R.string.expimp_ds_progress)
    ExportDataset.MESSAGES -> str(R.string.expimp_ds_messages)
}

private suspend fun AppVM.fetchExportStudents(
    studentId: String?,
    onCount: (Int) -> Unit
): List<Student> = if (studentId != null) {
    currentCoroutineContext().ensureActive()
    val snap = tuitionCol(TuitionPaths.SUB_STUDENTS).document(studentId).get().await()
    currentCoroutineContext().ensureActive()
    val one = snap.toObject(Student::class.java)?.copy(id = snap.id)
    val list = if (one != null) listOf(one) else emptyList()
    onCount(list.size)
    list
} else {
    fetchPaged(
        baseQuery = tuitionCol(TuitionPaths.SUB_STUDENTS).orderBy(FieldPath.documentId()),
        cls = Student::class.java,
        withId = { o, id -> o.copy(id = id) },
        onPageLoaded = onCount
    )
}

private suspend fun AppVM.fetchExportPayments(
    filter: ExportFilter,
    onCount: (Int) -> Unit
): List<Payment> {
    var q: Query = tuitionCol(TuitionPaths.SUB_PAYMENTS)
    val hasDate = filter.fromDate.isNotBlank() || filter.toDate.isNotBlank()
    if (filter.studentId != null) {
        q = q.whereEqualTo("studentId", filter.studentId)
        if (filter.fromDate.isNotBlank()) q = q.whereGreaterThanOrEqualTo("date", filter.fromDate)
        if (filter.toDate.isNotBlank()) q = q.whereLessThanOrEqualTo("date", filter.toDate)
        q = q.orderBy("date", Query.Direction.ASCENDING)
    } else if (hasDate) {
        if (filter.fromDate.isNotBlank()) q = q.whereGreaterThanOrEqualTo("date", filter.fromDate)
        if (filter.toDate.isNotBlank()) q = q.whereLessThanOrEqualTo("date", filter.toDate)
        q = q.orderBy("date", Query.Direction.ASCENDING)
    } else {
        q = q.orderBy(FieldPath.documentId())
    }
    return fetchPaged(q, Payment::class.java, { o, id -> o.copy(id = id) }, onPageLoaded = onCount)
}

private suspend fun AppVM.fetchExportAttendance(
    filter: ExportFilter,
    onCount: (Int) -> Unit
): List<Attendance> {
    var q: Query = tuitionCol(TuitionPaths.SUB_ATTENDANCE)
    val hasDate = filter.fromDate.isNotBlank() || filter.toDate.isNotBlank()
    if (filter.studentId != null) {
        q = q.whereEqualTo("studentId", filter.studentId)
        if (filter.fromDate.isNotBlank()) q = q.whereGreaterThanOrEqualTo("date", filter.fromDate)
        if (filter.toDate.isNotBlank()) q = q.whereLessThanOrEqualTo("date", filter.toDate)
        q = q.orderBy("date", Query.Direction.ASCENDING)
    } else if (hasDate) {
        if (filter.fromDate.isNotBlank()) q = q.whereGreaterThanOrEqualTo("date", filter.fromDate)
        if (filter.toDate.isNotBlank()) q = q.whereLessThanOrEqualTo("date", filter.toDate)
        q = q.orderBy("date", Query.Direction.ASCENDING)
    } else {
        q = q.orderBy(FieldPath.documentId())
    }
    return fetchPaged(q, Attendance::class.java, { o, id -> o.copy(id = id) }, onPageLoaded = onCount)
}

private suspend fun AppVM.fetchExportProgress(
    filter: ExportFilter,
    onCount: (Int) -> Unit
): List<ProgressRecord> {
    val hasDate = filter.fromDate.isNotBlank() || filter.toDate.isNotBlank()
    val raw = if (filter.studentId != null) {
        // Matches existing composite index: progress (studentId ASC, createdAt ASC).
        val q = tuitionCol(TuitionPaths.SUB_PROGRESS)
            .whereEqualTo("studentId", filter.studentId)
            .orderBy("createdAt", Query.Direction.ASCENDING)
        fetchPaged(q, ProgressRecord::class.java, { o, id -> o.copy(id = id) }, estimateTimestamps = true, onPageLoaded = onCount)
            .filter { filter.matchesDate(it.date) }
    } else {
        var q: Query = tuitionCol(TuitionPaths.SUB_PROGRESS)
        if (hasDate) {
            if (filter.fromDate.isNotBlank()) q = q.whereGreaterThanOrEqualTo("date", filter.fromDate)
            if (filter.toDate.isNotBlank()) q = q.whereLessThanOrEqualTo("date", filter.toDate)
            q = q.orderBy("date", Query.Direction.ASCENDING)
        } else {
            q = q.orderBy(FieldPath.documentId())
        }
        fetchPaged(q, ProgressRecord::class.java, { o, id -> o.copy(id = id) }, estimateTimestamps = true, onPageLoaded = onCount)
    }
    return raw
}

private suspend fun AppVM.fetchExportMessages(
    filter: ExportFilter,
    onCount: (Int) -> Unit
): List<ChatMessage> {
    // Read-only paged query on `messages`; never touches `chats` or marks messages read.
    return if (filter.studentId != null) {
        // Matches existing composite index: messages (studentId ASC, createdAt DESC).
        val q = tuitionCol(TuitionPaths.SUB_MESSAGES)
            .whereEqualTo("studentId", filter.studentId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
        fetchPaged(q, ChatMessage::class.java, { o, id -> o.copy(id = id) }, estimateTimestamps = true, onPageLoaded = onCount)
            .filter {
                val iso = CsvSchemas.messageDateIso(it)
                if (iso.isBlank()) filter.fromDate.isBlank() && filter.toDate.isBlank()
                else filter.matchesDate(iso)
            }
    } else {
        var q: Query = tuitionCol(TuitionPaths.SUB_MESSAGES)
        if (filter.fromDate.isNotBlank()) {
            startOfDayTimestamp(filter.fromDate)?.let { q = q.whereGreaterThanOrEqualTo("createdAt", it) }
        }
        if (filter.toDate.isNotBlank()) {
            endOfDayTimestamp(filter.toDate)?.let { q = q.whereLessThanOrEqualTo("createdAt", it) }
        }
        q = q.orderBy("createdAt", Query.Direction.ASCENDING)
        fetchPaged(q, ChatMessage::class.java, { o, id -> o.copy(id = id) }, estimateTimestamps = true, onPageLoaded = onCount)
    }
}

fun AppVM.startExport(selected: Set<ExportDataset>, filter: ExportFilter) {
    if (user?.role != "TEACHER") return
    val st = exportImport
    if (st.exporting.value) return
    val ordered = ExportDataset.entries.filter { it in selected }
    if (ordered.isEmpty()) {
        st.exportError.value = str(R.string.expimp_err_select_one)
        return
    }
    if (!filter.isDateRangeValid()) {
        st.exportError.value = str(R.string.expimp_err_date_range)
        return
    }

    st.exporting.value = true
    st.exportProgress.value = 0f
    st.exportError.value = null
    st.exportStatus.value = str(R.string.expimp_progress_starting)

    exportJob = viewModelScope.launch {
        try {
            val totalSteps = ordered.size.toFloat()
            val ctx = localizedContext()
            val unknownName = ctx.getString(R.string.common_unknown_student)
            val presentLabel = ctx.getString(R.string.att_present)
            val absentLabel = ctx.getString(R.string.att_absent)

            val nameMap = students.value.associate { it.id to it.name }.toMutableMap()
            var freshStudents: List<Student>? = null
            var filteredPayments: List<Payment>? = null
            var allTimePaymentsForSummary: List<Payment>? = null
            val hasDateFilter = filter.fromDate.isNotBlank() || filter.toDate.isNotBlank()

            val outputs = mutableListOf<Pair<ExportDataset, ByteArray>>()
            val dateStamp = today()

            ordered.forEachIndexed { idx, ds ->
                currentCoroutineContext().ensureActive()
                val label = datasetLabel(ds)
                val baseProgress = idx / totalSteps
                st.exportProgress.value = baseProgress
                st.exportStatus.value = str(R.string.expimp_progress_reading, label, 0)

                val bytes = when (ds) {
                    ExportDataset.STUDENTS -> {
                        val list = fetchExportStudents(filter.studentId) { count ->
                            st.exportStatus.value = str(R.string.expimp_progress_reading, label, count)
                        }
                        freshStudents = list
                        list.forEach { nameMap[it.id] = it.name }
                        val payForSummary = when {
                            allTimePaymentsForSummary != null -> allTimePaymentsForSummary!!
                            filteredPayments != null && !hasDateFilter -> filteredPayments!!
                            else -> {
                                st.exportStatus.value = str(R.string.expimp_progress_reading, str(R.string.expimp_ds_payments), 0)
                                fetchExportPayments(ExportFilter(studentId = filter.studentId)) { count ->
                                    st.exportStatus.value = str(R.string.expimp_progress_reading, str(R.string.expimp_ds_payments), count)
                                }.also {
                                    allTimePaymentsForSummary = it
                                    if (!hasDateFilter) filteredPayments = it
                                }
                            }
                        }
                        CsvSchemas.buildStudentsCsv(list, payForSummary)
                    }

                    ExportDataset.PAYMENTS -> {
                        val list = when {
                            filteredPayments != null -> filteredPayments!!
                            !hasDateFilter && allTimePaymentsForSummary != null -> allTimePaymentsForSummary!!
                            else -> fetchExportPayments(filter) { count ->
                                st.exportStatus.value = str(R.string.expimp_progress_reading, label, count)
                            }.also {
                                filteredPayments = it
                                if (!hasDateFilter) allTimePaymentsForSummary = it
                            }
                        }
                        val nameOf = { id: String -> nameMap[id] ?: unknownName }
                        CsvSchemas.buildPaymentsCsv(list, nameOf)
                    }

                    ExportDataset.ATTENDANCE -> {
                        val list = fetchExportAttendance(filter) { count ->
                            st.exportStatus.value = str(R.string.expimp_progress_reading, label, count)
                        }
                        val nameOf = { id: String -> nameMap[id] ?: unknownName }
                        CsvSchemas.buildAttendanceCsv(list, nameOf, presentLabel, absentLabel)
                    }

                    ExportDataset.HOLIDAYS -> {
                        val list = fetchPaged(
                            baseQuery = tuitionCol(TuitionPaths.SUB_HOLIDAYS).orderBy(FieldPath.documentId()),
                            cls = Holiday::class.java,
                            withId = { o, id -> o.copy(id = id) },
                            onPageLoaded = { count ->
                                st.exportStatus.value = str(R.string.expimp_progress_reading, label, count)
                            }
                        )
                        CsvSchemas.buildHolidaysCsv(list)
                    }

                    ExportDataset.PROGRESS -> {
                        val list = fetchExportProgress(filter) { count ->
                            st.exportStatus.value = str(R.string.expimp_progress_reading, label, count)
                        }
                        val nameOf = { id: String -> nameMap[id] ?: unknownName }
                        CsvSchemas.buildProgressCsv(list, nameOf)
                    }

                    ExportDataset.MESSAGES -> {
                        val list = fetchExportMessages(filter) { count ->
                            st.exportStatus.value = str(R.string.expimp_progress_reading, label, count)
                        }
                        val nameOf = { id: String -> nameMap[id] ?: unknownName }
                        CsvSchemas.buildMessagesCsv(list, nameOf)
                    }
                }
                outputs += ds to bytes
                st.exportProgress.value = (idx + 1) / totalSteps
            }

            // Never build or save a partial file if cancelled just as reading finishes.
            currentCoroutineContext().ensureActive()
            st.exportStatus.value = str(R.string.expimp_progress_packaging)
            val pkg = withContext(Dispatchers.Default) {
                CsvSchemas.packageExport(outputs, dateStamp)
            }
            currentCoroutineContext().ensureActive()

            Export.shareBytes(
                ctx = getApplication(),
                fileName = pkg.fileName,
                mimeType = pkg.mimeType,
                bytes = pkg.bytes,
                title = str(R.string.export_share_title, pkg.fileName)
            )
            message = str(R.string.expimp_export_done, pkg.fileName)
            // Keep freshStudents reference used cleanly
            if (freshStudents != null) {
                st.exportProgress.value = 1f
            }
        } catch (_: CancellationException) {
            st.exportError.value = null
            message = str(R.string.expimp_export_cancelled)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "export")
            st.exportError.value = friendlyErr(e, R.string.expimp_err_export_failed)
        } finally {
            st.exporting.value = false
            st.exportProgress.value = 0f
            st.exportStatus.value = null
            exportJob = null
        }
    }
}

fun AppVM.cancelExport() {
    exportJob?.cancel()
}

fun AppVM.downloadImportTemplate(kind: ImportKind) {
    if (user?.role != "TEACHER") return
    val slug = when (kind) {
        ImportKind.STUDENTS -> "students_template.csv"
        ImportKind.PAYMENTS -> "fee_payments_template.csv"
        ImportKind.ATTENDANCE -> "attendance_template.csv"
    }
    val bytes = CsvSchemas.buildTemplate(kind)
    Export.shareBytes(
        ctx = getApplication(),
        fileName = slug,
        mimeType = "text/csv",
        bytes = bytes,
        title = str(R.string.export_share_title, slug)
    )
}

fun AppVM.selectImportKind(kind: ImportKind) {
    val st = exportImport
    if (st.importing.value || st.loadingPreview.value) return
    if (st.importKind.value != kind) {
        st.importKind.value = kind
        st.clearPreview()
        st.importSummary.value = null
    }
}

fun AppVM.loadImportPreview(kind: ImportKind, uri: Uri) {
    if (user?.role != "TEACHER") return
    val st = exportImport
    if (st.importing.value || st.loadingPreview.value) return

    st.importKind.value = kind
    st.clearPreview()
    st.importSummary.value = null
    st.loadingPreview.value = true

    viewModelScope.launch {
        try {
            val ctx = getApplication<android.app.Application>()
            val (fileName, bytes) = withContext(Dispatchers.IO) {
                var displayName = "import.csv"
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                }
                val stream = ctx.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot open file")
                val data = stream.use { s ->
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = s.read(chunk)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_IMPORT_BYTES) {
                            throw IllegalArgumentException("FILE_TOO_LARGE")
                        }
                        buf.write(chunk, 0, n)
                    }
                    buf.toByteArray()
                }
                displayName to data
            }

            st.importFileName.value = fileName
            val existingStudents = fetchExportStudents(null) {}
            when (kind) {
                ImportKind.STUDENTS -> {
                    val preview = withContext(Dispatchers.Default) {
                        CsvImportEngine.previewStudents(bytes, existingStudents)
                    }
                    st.studentPreview.value = preview
                }

                ImportKind.PAYMENTS -> {
                    // Page ALL existing payments (including >90 days old) for exact duplicate checks.
                    val existingPayments = fetchExportPayments(ExportFilter()) {}
                    val preview = withContext(Dispatchers.Default) {
                        CsvImportEngine.previewPayments(bytes, existingStudents, existingPayments)
                    }
                    st.paymentPreview.value = preview
                }

                ImportKind.ATTENDANCE -> {
                    // Page ALL existing attendance records so older records are never overwritten.
                    val existingAttendance = fetchExportAttendance(ExportFilter()) {}
                    val preview = withContext(Dispatchers.Default) {
                        CsvImportEngine.previewAttendance(bytes, existingStudents, existingAttendance)
                    }
                    st.attendancePreview.value = preview
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            st.importError.value = if (e.message == "FILE_TOO_LARGE") {
                str(R.string.expimp_err_file_too_large)
            } else {
                friendlyErr(e, R.string.expimp_err_read_file)
            }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "import_preview")
            st.importError.value = friendlyErr(e, R.string.expimp_err_read_file)
        } finally {
            st.loadingPreview.value = false
        }
    }
}

fun AppVM.togglePaymentDuplicate(lineNumber: Int) {
    val st = exportImport
    if (st.importing.value) return
    val current = st.paymentPreview.value ?: return
    val updatedRows = current.rows.map { row ->
        if (row.lineNumber == lineNumber && row.status == ImportRowStatus.DUPLICATE) {
            row.copy(includeDuplicate = !row.includeDuplicate)
        } else {
            row
        }
    }
    st.paymentPreview.value = current.copy(rows = updatedRows)
}

fun AppVM.commitImport() {
    if (user?.role != "TEACHER") return
    val st = exportImport
    if (st.importing.value || st.loadingPreview.value) return
    when (st.importKind.value) {
        ImportKind.STUDENTS -> commitStudentImport()
        ImportKind.PAYMENTS -> commitPaymentImport()
        ImportKind.ATTENDANCE -> commitAttendanceImport()
    }
}

private fun AppVM.commitStudentImport() {
    val st = exportImport
    val preview = st.studentPreview.value ?: return
    val items = preview.toImport
    if (items.isEmpty()) return
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken

    st.importing.value = true
    st.importError.value = null
    val skipped = preview.duplicateCount
    val invalid = preview.invalidCount
    val tRef = tuitionDocRef(tid)
    val studentsCol = tuitionCol(TuitionPaths.SUB_STUDENTS, tid)

    viewModelScope.launch {
        var added = 0
        var failed = 0
        var lastError: String? = null
        val usedCodes = mutableSetOf<String>()
        try {
            // Firestore rules enforce adding students one at a time, each updating studentCount (+1)
            // and naming that student in lastStudentId.
            for (s in items) {
                currentCoroutineContext().ensureActive()
                if (token != scopeToken) return@launch
                try {
                    var code = genCode()
                    while (!usedCodes.add(code)) {
                        code = genCode()
                    }
                    val ref = studentsCol.document()
                    val data = mutableMapOf<String, Any?>(
                        "name" to s.name,
                        "dob" to s.dob,
                        "joinDate" to s.joinDate,
                        "endDate" to s.endDate,
                        "monthlyFee" to s.monthlyFee,
                        "guardianName" to s.guardianName,
                        "phone" to s.phone,
                        "grade" to s.grade,
                        "subjects" to s.subjects,
                        "notes" to s.notes,
                        "parentCode" to code,
                        "batchTime" to ""
                    )
                    val cleanHistory = normalizeFeeHistory(s.feeHistory)
                    if (cleanHistory.isNotEmpty()) {
                        data["feeHistory"] = cleanHistory.map { mapOf("from" to it.from, "fee" to it.fee) }
                    }
                    db.runTransaction { tx ->
                        val tSnap = tx.get(tRef)
                        val currentCount = tSnap.getLong("studentCount") ?: 0L
                        val maxStudents = tSnap.getLong("maxStudents") ?: MAX_STUDENTS_PER_TUITION
                        if (tSnap.getString("status") != TUITION_STATUS_ACTIVE) {
                            throw IllegalStateException("Tuition is not active")
                        }
                        if (currentCount >= maxStudents) {
                            throw IllegalStateException("Student limit reached ($maxStudents)")
                        }
                        tx.set(ref, data)
                        tx.set(TuitionPaths.codeDoc(db, code), TuitionPaths.parentCodePayload(tid, ref.id))
                        tx.update(tRef, TuitionPaths.studentCreateTuitionUpdate(currentCount + 1L, ref.id))
                        null
                    }.await()
                    added++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.WRITE, "students_import")
                    failed++
                    lastError = friendlyErr(e, R.string.expimp_err_import_batch_failed)
                }
            }
            if (token != scopeToken) return@launch
            st.clearPreview()
            st.importSummary.value = ImportSummary(
                kind = ImportKind.STUDENTS,
                added = added,
                skippedDuplicates = skipped,
                invalid = invalid,
                failed = failed,
                lastError = lastError
            )
            message = str(R.string.expimp_import_done, added, skipped)
        } finally {
            if (token == scopeToken) st.importing.value = false
        }
    }
}

private fun AppVM.commitPaymentImport() {
    val st = exportImport
    val preview = st.paymentPreview.value ?: return
    val items = preview.toImport
    if (items.isEmpty()) return
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken

    st.importing.value = true
    st.importError.value = null
    val skipped = preview.duplicateCount - preview.includedDuplicateCount
    val invalid = preview.invalidCount
    val paymentsCol = tuitionCol(TuitionPaths.SUB_PAYMENTS, tid)

    viewModelScope.launch {
        var added = 0
        var failed = 0
        var lastError: String? = null
        try {
            items.chunked(PAYMENT_BATCH_SIZE).forEach { chunk ->
                if (token != scopeToken) return@launch
                try {
                    val batch = db.batch()
                    chunk.forEach { p ->
                        val ref = paymentsCol.document()
                        // Omit createdAt intentionally so imported historical payments never trigger parent alerts.
                        val data = mapOf<String, Any?>(
                            "studentId" to p.studentId,
                            "date" to p.date,
                            "amount" to p.amount,
                            "mode" to p.mode,
                            "note" to p.note
                        )
                        batch.set(ref, data)
                    }
                    batch.commit().await()
                    added += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.WRITE, "payments_import")
                    failed += chunk.size
                    lastError = friendlyErr(e, R.string.expimp_err_import_batch_failed)
                }
            }
            if (token != scopeToken) return@launch
            st.clearPreview()
            st.importSummary.value = ImportSummary(
                kind = ImportKind.PAYMENTS,
                added = added,
                skippedDuplicates = skipped,
                invalid = invalid,
                failed = failed,
                lastError = lastError
            )
            message = str(R.string.expimp_import_done, added, skipped)
        } finally {
            if (token == scopeToken) st.importing.value = false
        }
    }
}

private fun AppVM.commitAttendanceImport() {
    val st = exportImport
    val preview = st.attendancePreview.value ?: return
    val items = preview.toImport
    if (items.isEmpty()) return
    val tid = currentTuitionIdOrNull() ?: return
    val token = scopeToken

    st.importing.value = true
    st.importError.value = null
    val skipped = preview.duplicateCount
    val invalid = preview.invalidCount
    val attCol = tuitionCol(TuitionPaths.SUB_ATTENDANCE, tid)

    viewModelScope.launch {
        var added = 0
        var failed = 0
        var lastError: String? = null
        try {
            items.chunked(ATTENDANCE_BATCH_SIZE).forEach { chunk ->
                if (token != scopeToken) return@launch
                try {
                    val batch = db.batch()
                    chunk.forEach { a ->
                        val ref = attCol.document("${a.studentId}_${a.date}")
                        val data = mapOf(
                            "studentId" to a.studentId,
                            "date" to a.date,
                            "present" to a.present
                        )
                        batch.set(ref, data)
                    }
                    batch.commit().await()
                    added += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.WRITE, "attendance_import")
                    failed += chunk.size
                    lastError = friendlyErr(e, R.string.expimp_err_import_batch_failed)
                }
            }
            if (token != scopeToken) return@launch
            if (added > 0) {
                attendanceMonthCache.clear()
                attendanceSummaryMonthCache.clear()
                attendanceDateCache.clear()
                exportOlderAttendanceCache = null
            }
            st.clearPreview()
            st.importSummary.value = ImportSummary(
                kind = ImportKind.ATTENDANCE,
                added = added,
                skippedDuplicates = skipped,
                invalid = invalid,
                failed = failed,
                lastError = lastError
            )
            message = str(R.string.expimp_import_done, added, skipped)
        } finally {
            st.importing.value = false
        }
    }
}
