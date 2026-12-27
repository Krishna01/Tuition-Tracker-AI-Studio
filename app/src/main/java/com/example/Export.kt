package com.example

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSpacing
import java.io.File
import java.util.Locale

object Export {
    fun receiptNo(p: Payment) = "R" + p.id.takeLast(6).uppercase(Locale.getDefault())
    private fun rs(v: Double) = "Rs. " + String.format(Locale.getDefault(), "%,.0f", v)
    private fun esc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    private fun share(ctx: Context, file: File, mime: String, title: String) {
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val i = Intent(Intent.ACTION_SEND).setType(mime)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = ClipData.newRawUri("", uri)
            ctx.startActivity(Intent.createChooser(i, title))
        } catch (_: Exception) {
            Toast.makeText(ctx, ctx.getString(R.string.err_could_not_share), Toast.LENGTH_SHORT).show()
        }
    }

    private fun outFile(ctx: Context, name: String): File =
        File(ctx.cacheDir, "shared").apply { mkdirs() }.let { File(it, name) }

    fun csv(ctx: Context, fileName: String, header: List<String>, rows: List<List<String>>) {
        val f = outFile(ctx, fileName)
        val text = buildString {
            append('\uFEFF') // BOM so Excel reads UTF-8 correctly
            append(header.joinToString(",") { esc(it) }).append("\n")
            rows.forEach { r -> append(r.joinToString(",") { esc(it) }).append("\n") }
        }
        f.writeText(text)
        share(ctx, f, "text/csv", ctx.getString(R.string.export_share_title, fileName))
    }

    /** Draws the app icon (round-cornered) into a bitmap for the PDF header. */
    private fun logoBitmap(ctx: Context, px: Int): Bitmap? = try {
        val bmp = createBitmap(px, px)
        val cv = Canvas(bmp)
        val clip = Path().apply {
            addRoundRect(0f, 0f, px.toFloat(), px.toFloat(), px * 0.22f, px * 0.22f, Path.Direction.CW)
        }
        cv.clipPath(clip)
        val size = (px * 1.5f).toInt()
        val off = -(size - px) / 2
        for (id in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
            val d = ContextCompat.getDrawable(ctx, id) ?: continue
            d.setBounds(off, off, off + size, off + size)
            d.draw(cv)
        }
        bmp
    } catch (_: Exception) {
        null
    }

    fun receipt(ctx: Context, s: Student, p: Payment, fee: FeeStat, centre: String = "") {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        val title = Paint().apply { textSize = 24f; isFakeBoldText = true }
        val bold = Paint().apply { textSize = 14f; isFakeBoldText = true }
        val body = Paint().apply { textSize = 14f }
        val line = Paint().apply { strokeWidth = 1f }
        var y = 70f
        logoBitmap(ctx, 52)?.let { c.drawBitmap(it, 40f, 32f, null) }
        c.drawText(ctx.getString(R.string.receipt_title), 104f, 58f, title)
        c.drawText(centre.ifBlank { ctx.getString(R.string.app_name) }, 104f, 76f, Paint().apply { textSize = 12f; color = 0xFF666666.toInt() })
        y += 20f
        c.drawLine(40f, y, 555f, y, line); y += 30f
        val rows = listOf(
            ctx.getString(R.string.receipt_no) to receiptNo(p),
            ctx.getString(R.string.receipt_date) to p.date,
            ctx.getString(R.string.receipt_student) to s.name,
            ctx.getString(R.string.receipt_grade) to s.grade,
            ctx.getString(R.string.receipt_guardian) to s.guardianName,
            ctx.getString(R.string.receipt_amount) to rs(p.amount),
            ctx.getString(R.string.receipt_mode) to p.mode,
            ctx.getString(R.string.receipt_note) to p.note
        )
        rows.forEach { (k, v) -> c.drawText("$k:", 40f, y, bold); c.drawText(v, 200f, y, body); y += 26f }
        y += 6f
        c.drawLine(40f, y, 555f, y, line); y += 28f
        c.drawText(ctx.getString(R.string.receipt_account_summary, today()), 40f, y, bold); y += 26f
        val paymentYm = YearMonthKey.fromIso(p.date) ?: YearMonthKey.now()
        val currentFee = currentMonthlyFee(s)
        val paymentMonthFee = feeForMonth(s, paymentYm)
        val summaryRows = buildList {
            add(ctx.getString(R.string.receipt_fee_month) to rs(currentFee))
            if (s.feeHistory.isNotEmpty() && kotlin.math.abs(paymentMonthFee - currentFee) > 0.001) {
                add(ctx.getString(R.string.receipt_fee_for_month, formatMonthYear(paymentYm.toString())) to rs(paymentMonthFee))
            }
            add(ctx.getString(R.string.receipt_pending) to rs(fee.due.coerceAtLeast(0.0)))
        }
        summaryRows.forEach { (k, v) -> c.drawText("$k:", 40f, y, bold); c.drawText(v, 200f, y, body); y += 26f }
        if (s.feeHistory.isNotEmpty()) {
            val histLine = normalizeFeeHistory(s.feeHistory)
                .joinToString(" -> ") { "${formatMonthYear(it.from)}: ${rs(it.fee)}" }
            val smallPaint = Paint().apply { textSize = 11f; color = 0xFF666666.toInt() }
            c.drawText("${ctx.getString(R.string.receipt_fee_history)}: $histLine", 40f, y, smallPaint)
            y += 22f
        }
        y += 30f
        c.drawText(ctx.getString(R.string.receipt_thank_you), 40f, y, body)
        c.drawLine(380f, y + 20f, 555f, y + 20f, line)
        c.drawText(ctx.getString(R.string.receipt_signature), 380f, y + 36f, Paint().apply { textSize = 11f; color = 0xFF666666.toInt() })
        doc.finishPage(page)
        val f = outFile(ctx, "Receipt_${s.name.replace(" ", "_")}_${p.date}_R${p.id}.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        share(ctx, f, "application/pdf", ctx.getString(R.string.export_share_receipt))
    }
}

@Composable
fun ExportScreen(vm: AppVM) {
    val ctx = LocalContext.current
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val att by vm.attendance.collectAsState()
    val holidays by vm.holidays.collectAsState()
    val progress by vm.progress.collectAsState()
    val exportingAtt by vm.loadingExportAttendance.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    val fw = Modifier.fillMaxWidth()
    val unknownName = stringResource(R.string.common_unknown_student)
    val name = { id: String -> students.find { it.id == id }?.name ?: unknownName }

    val loading = vm.isLoading(loaded, errors, "students", "payments", "attendance", "holidays", "progress")
    val err = vm.errorFor(errors, "students", "payments", "attendance", "holidays", "progress")

    if (loading && students.isEmpty() && holidays.isEmpty() && progress.isEmpty()) {
        LoadingView(stringResource(R.string.export_loading))
        return
    }
    if (err != null && students.isEmpty() && holidays.isEmpty() && progress.isEmpty()) {
        ErrorView(err, onRetry = { vm.retrySync() })
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
    ) {
        if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() })
        if (students.isEmpty() && pays.isEmpty() && att.isEmpty() && holidays.isEmpty() && progress.isEmpty()) {
            EmptyView(
                icon = Icons.Outlined.FileUpload,
                title = stringResource(R.string.export_empty_title),
                subtitle = stringResource(R.string.export_empty_sub)
            )
            return
        }
        Text(stringResource(R.string.export_intro), style = MaterialTheme.typography.bodyMedium)
        AppPrimaryButton(
            text = stringResource(R.string.export_students_csv),
            modifier = fw,
            enabled = students.isNotEmpty(),
            onClick = {
                Export.csv(
                    ctx,
                    "students_${today()}.csv",
                    listOf("Name", "DOB", "Joining date", "Ending date", "Fee per month", "Guardian", "Phone", "Class", "Subjects", "Total paid", "Pending", "Notes", "Fee history"),
                    students.map { s ->
                        val f = feeStat(s, pays)
                        listOf(
                            s.name, s.dob, s.joinDate, s.endDate ?: "", currentMonthlyFee(s).toString(), s.guardianName, s.phone,
                            s.grade, s.subjects, f.paid.toString(), f.due.coerceAtLeast(0.0).toString(), s.notes,
                            formatFeeHistoryCsv(s.feeHistory)
                        )
                    }
                )
            }
        )
        AppPrimaryButton(
            text = stringResource(R.string.export_payments_csv),
            modifier = fw,
            enabled = pays.isNotEmpty(),
            onClick = {
                Export.csv(
                    ctx,
                    "fee_payments_${today()}.csv",
                    listOf("Receipt No", "Date", "Student", "Amount", "Mode", "Note"),
                    pays.sortedBy { it.date }.map {
                        listOf(Export.receiptNo(it), it.date, name(it.studentId), it.amount.toString(), it.mode, it.note)
                    }
                )
            }
        )
        AppPrimaryButton(
            text = if (exportingAtt) stringResource(R.string.export_loading_attendance) else stringResource(R.string.export_attendance_csv),
            loading = exportingAtt,
            enabled = students.isNotEmpty() && !exportingAtt,
            modifier = fw,
            onClick = {
                vm.loadAllAttendanceForExport { allAtt ->
                    Export.csv(
                        ctx,
                        "attendance_${today()}.csv",
                        listOf("Date", "Student", "Status"),
                        allAtt.sortedBy { it.date }.map {
                            listOf(
                                it.date,
                                name(it.studentId),
                                ctx.getString(if (it.present) R.string.att_present else R.string.att_absent)
                            )
                        }
                    )
                }
            }
        )
        AppPrimaryButton(
            text = stringResource(R.string.export_holidays_csv),
            modifier = fw,
            enabled = holidays.isNotEmpty(),
            onClick = {
                Export.csv(
                    ctx,
                    "holidays_${today()}.csv",
                    listOf("Date", "Title"),
                    holidays.sortedBy { it.date }.map { listOf(it.date, it.title) }
                )
            }
        )
        AppPrimaryButton(
            text = stringResource(R.string.export_progress_csv),
            modifier = fw,
            enabled = progress.isNotEmpty(),
            onClick = {
                Export.csv(
                    ctx,
                    "progress_${today()}.csv",
                    listOf("Date", "Student", "Title", "Marks", "Maximum", "Percentage", "Note"),
                    progress.sortedBy { it.date }.map { r ->
                        val isScore = r.maxMarks > 0.0
                        val pct = if (isScore) ((r.marks * 100.0) / r.maxMarks).toInt().toString() else ""
                        listOf(
                            r.date,
                            name(r.studentId),
                            r.title,
                            if (isScore) formatScoreNumber(r.marks) else "",
                            if (isScore) formatScoreNumber(r.maxMarks) else "",
                            pct,
                            r.note
                        )
                    }
                )
            }
        )
        Text(
            stringResource(R.string.export_receipt_hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
