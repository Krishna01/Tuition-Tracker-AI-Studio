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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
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
            Toast.makeText(ctx, "Could not share file", Toast.LENGTH_SHORT).show()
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
        share(ctx, f, "text/csv", "Share $fileName")
    }

    /** Draws the app icon (round-cornered) into a bitmap for the PDF header. */
    private fun logoBitmap(ctx: Context, px: Int): Bitmap? = try {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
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
        c.drawText("Tuition Fee Receipt", 104f, 58f, title)
        c.drawText(centre.ifBlank { "Tuition Tracker" }, 104f, 76f, Paint().apply { textSize = 12f; color = 0xFF666666.toInt() })
        y += 20f
        c.drawLine(40f, y, 555f, y, line); y += 30f
        val rows = listOf(
            "Receipt No" to receiptNo(p),
            "Date" to p.date,
            "Student" to s.name,
            "Class / grade" to s.grade,
            "Parent / guardian" to s.guardianName,
            "Amount received" to rs(p.amount),
            "Payment mode" to p.mode,
            "Note" to p.note
        )
        rows.forEach { (k, v) -> c.drawText("$k:", 40f, y, bold); c.drawText(v, 200f, y, body); y += 26f }
        y += 6f
        c.drawLine(40f, y, 555f, y, line); y += 28f
        c.drawText("Account summary (as of ${today()})", 40f, y, bold); y += 26f
        listOf(
            "Fee per month" to rs(s.monthlyFee),
            "Pending" to rs(fee.due.coerceAtLeast(0.0))
        ).forEach { (k, v) -> c.drawText("$k:", 40f, y, bold); c.drawText(v, 200f, y, body); y += 26f }
        y += 40f
        c.drawText("Thank you!", 40f, y, body)
        c.drawLine(380f, y + 20f, 555f, y + 20f, line)
        c.drawText("Teacher's signature", 380f, y + 36f, Paint().apply { textSize = 11f; color = 0xFF666666.toInt() })
        doc.finishPage(page)
        val f = outFile(ctx, "Receipt_${s.name.replace(" ", "_")}_${p.date}_R${p.id}.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        share(ctx, f, "application/pdf", "Share receipt")
    }
}

@Composable
fun ExportScreen(vm: AppVM) {
    val ctx = LocalContext.current
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val att by vm.attendance.collectAsState()
    val fw = Modifier.fillMaxWidth()
    val name = { id: String -> students.find { it.id == id }?.name ?: "?" }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Export your data as CSV (opens in Excel / Google Sheets) and share it via WhatsApp, email or Drive.")
        Button(modifier = fw, onClick = {
            Export.csv(
                ctx,
                "students_${today()}.csv",
                listOf("Name", "DOB", "Joining date", "Ending date", "Fee per month", "Guardian", "Phone", "Class", "Subjects", "Total paid", "Pending", "Notes"),
                students.map { s ->
                    val f = feeStat(s, pays)
                    listOf(
                        s.name, s.dob, s.joinDate, s.endDate ?: "", s.monthlyFee.toString(), s.guardianName, s.phone,
                        s.grade, s.subjects, f.paid.toString(), f.due.coerceAtLeast(0.0).toString(), s.notes
                    )
                }
            )
        }) { Text("Students & fee summary (CSV)") }
        Button(modifier = fw, onClick = {
            Export.csv(
                ctx,
                "fee_payments_${today()}.csv",
                listOf("Receipt No", "Date", "Student", "Amount", "Mode", "Note"),
                pays.sortedBy { it.date }.map {
                    listOf(Export.receiptNo(it), it.date, name(it.studentId), it.amount.toString(), it.mode, it.note)
                }
            )
        }) { Text("All fee payments (CSV)") }
        Button(modifier = fw, onClick = {
            Export.csv(
                ctx,
                "attendance_${today()}.csv",
                listOf("Date", "Student", "Status"),
                att.sortedBy { it.date }.map {
                    listOf(it.date, name(it.studentId), if (it.present) "Present" else "Absent")
                }
            )
        }) { Text("Attendance records (CSV)") }
        Text("Fee receipts (PDF): open Fees & Trend and tap Receipt on any payment.", style = MaterialTheme.typography.labelMedium)
    }
}
