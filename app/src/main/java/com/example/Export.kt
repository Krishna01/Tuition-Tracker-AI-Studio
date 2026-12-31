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
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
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

    /** Deletes all shared/downloaded files (attachments, CSVs, ZIPs, and PDF receipts). */
    fun clearSharedFiles(ctx: Context) {
        val shared = File(ctx.cacheDir, "shared")
        if (shared.exists()) {
            shared.deleteRecursively()
        }
    }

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

    fun shareBytes(ctx: Context, fileName: String, mimeType: String, bytes: ByteArray, title: String? = null) {
        val f = outFile(ctx, fileName)
        f.writeBytes(bytes)
        share(ctx, f, mimeType, title ?: ctx.getString(R.string.export_share_title, fileName))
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
    ExportImportScreen(vm)
}
