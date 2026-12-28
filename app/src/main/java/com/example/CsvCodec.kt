package com.example

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Parsed CSV row preserving its 1-based starting line number in the source file. */
data class CsvRow(
    val lineNumber: Int,
    val cells: List<String>
)

data class CsvParseResult(
    val rows: List<CsvRow>,
    val error: String? = null
)

/**
 * Pure CSV & ZIP codec with:
 * - UTF-8 BOM on write (and optional BOM stripping on read) so Excel opens Hindi/Telugu cleanly.
 * - Formula-injection protection for cells starting with =, +, -, or @.
 * - RFC 4180 quoted commas, escaped quotes (""), and multiline values.
 * - DD-MM-YYYY and YYYY-MM-DD strict calendar date parsing.
 */
object CsvCodec {
    private const val UTF8_BOM = "\uFEFF"
    private val FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@')

    /** Protects spreadsheet formula-triggering prefixes (=, +, -, @) with a leading apostrophe. */
    fun protectCell(raw: String): String =
        if (raw.isNotEmpty() && raw[0] in FORMULA_PREFIXES) "'$raw" else raw

    /** Reverses [protectCell] cleanly during import while keeping plain text intact. */
    fun unprotectCell(raw: String): String =
        if (raw.length >= 2 && raw[0] == '\'' && raw[1] in FORMULA_PREFIXES) raw.substring(1) else raw

    /** Quotes and escapes a single CSV cell per RFC 4180 after applying formula protection. */
    fun encodeCell(raw: String): String {
        val safe = protectCell(raw)
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    /** Formats a CSV document as UTF-8 bytes with BOM for Excel compatibility (EN/HI/TE). */
    fun encodeCsvBytes(header: List<String>, rows: List<List<String>>): ByteArray {
        val text = buildString {
            append(UTF8_BOM)
            append(header.joinToString(",") { encodeCell(it) }).append("\r\n")
            rows.forEach { row ->
                append(row.joinToString(",") { encodeCell(it) }).append("\r\n")
            }
        }
        return text.toByteArray(StandardCharsets.UTF_8)
    }

    /** Bundles multiple named CSV files into a single ZIP archive in memory. */
    fun encodeZipBytes(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** Parses UTF-8 bytes (with or without BOM) into RFC 4180 CSV rows with 1-based line numbers. */
    fun parseCsv(bytes: ByteArray): CsvParseResult =
        parseCsv(String(bytes, StandardCharsets.UTF_8))

    /** Parses CSV text (with or without leading BOM) into rows with 1-based source line numbers. */
    fun parseCsv(rawText: String): CsvParseResult {
        val text = if (rawText.startsWith(UTF8_BOM)) rawText.substring(1) else rawText
        if (text.isBlank()) return CsvParseResult(emptyList())

        val rows = mutableListOf<CsvRow>()
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var line = 1
        var rowStartLine = 1
        var i = 0

        fun finishRow() {
            cells += cell.toString()
            cell.clear()
            if (cells.any { it.isNotBlank() }) {
                rows += CsvRow(rowStartLine, cells.toList())
            }
            cells.clear()
        }

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                when (ch) {
                    '"' -> {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            cell.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    }
                    '\r' -> {
                        cell.append('\n')
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        line++
                    }
                    '\n' -> {
                        cell.append('\n')
                        line++
                    }
                    else -> cell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (cell.isEmpty()) {
                            inQuotes = true
                        } else {
                            cell.append(ch)
                        }
                    }
                    ',' -> {
                        cells += cell.toString()
                        cell.clear()
                    }
                    '\r' -> {
                        finishRow()
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        line++
                        rowStartLine = line
                    }
                    '\n' -> {
                        finishRow()
                        line++
                        rowStartLine = line
                    }
                    else -> cell.append(ch)
                }
            }
            i++
        }

        if (inQuotes) {
            return CsvParseResult(rows, error = "UNCLOSED_QUOTE")
        }
        if (cell.isNotEmpty() || cells.isNotEmpty()) {
            finishRow()
        }
        return CsvParseResult(rows)
    }

    /**
     * Parses a date formatted as YYYY-MM-DD or DD-MM-YYYY into canonical YYYY-MM-DD.
     * Validates real calendar dates (rejects 2026-02-30, 32-01-2026, etc.).
     */
    fun parseFlexibleDate(raw: String): String? {
        val s = unprotectCell(raw).trim()
        if (s.isEmpty()) return null
        val ymd = Regex("^([0-9]{4})-([0-9]{1,2})-([0-9]{1,2})$").matchEntire(s)
        val dmy = Regex("^([0-9]{1,2})-([0-9]{1,2})-([0-9]{4})$").matchEntire(s)
        val (y, m, d) = when {
            ymd != null -> Triple(ymd.groupValues[1].toInt(), ymd.groupValues[2].toInt(), ymd.groupValues[3].toInt())
            dmy != null -> Triple(dmy.groupValues[3].toInt(), dmy.groupValues[2].toInt(), dmy.groupValues[1].toInt())
            else -> return null
        }
        if (y !in 1900..2100 || m !in 1..12 || d !in 1..31) return null
        return try {
            val c = Calendar.getInstance(Locale.US)
            c.isLenient = false
            c.clear()
            c.set(y, m - 1, d)
            // Triggers strict validation for invalid dates like Feb 30 or Apr 31
            c.time
            String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
        } catch (_: Exception) {
            null
        }
    }

    /** Parses fee history strings produced by [formatFeeHistoryCsv] (e.g. "2026-01:1000; 2026-04:1500"). */
    fun parseFeeHistory(raw: String): Pair<List<FeeChange>, Boolean> {
        val cleaned = unprotectCell(raw).trim()
        if (cleaned.isEmpty()) return emptyList<FeeChange>() to true
        val parts = cleaned.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size > 60) return emptyList<FeeChange>() to false
        val out = mutableListOf<FeeChange>()
        for (part in parts) {
            val idx = part.indexOf(':')
            if (idx <= 0 || idx == part.lastIndex) return emptyList<FeeChange>() to false
            val ym = YearMonthKey.fromIsoMonth(part.substring(0, idx).trim()) ?: return emptyList<FeeChange>() to false
            val fee = part.substring(idx + 1).trim().toDoubleOrNull() ?: return emptyList<FeeChange>() to false
            if (fee.isNaN() || fee.isInfinite() || fee < 0.0 || fee > 10_000_000.0) {
                return emptyList<FeeChange>() to false
            }
            out += FeeChange(from = ym.toString(), fee = fee)
        }
        return normalizeFeeHistory(out) to true
    }

    /** Normalizes phone numbers for student duplicate matching without converting through numbers. */
    fun normalizePhoneKey(raw: String): String {
        val stripped = unprotectCell(raw).trim()
        if (stripped.isEmpty()) return ""
        val digits = stripped.filter { it.isDigit() }
        return when {
            digits.isEmpty() -> stripped.lowercase(Locale.ROOT)
            digits.length == 12 && digits.startsWith("91") -> digits.drop(2)
            digits.length == 11 && digits.startsWith("0") -> digits.drop(1)
            else -> digits
        }
    }

    /** Preserves phone numbers as clean text strings (stripping leading formula-guard apostrophe only). */
    fun cleanPhoneText(raw: String): String {
        val s = unprotectCell(raw).trim()
        return if (s.startsWith("'") && s.length > 1 && s[1].isDigit()) s.substring(1) else s
    }

    fun normalizeNameKey(raw: String): String =
        unprotectCell(raw).trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun parseNumber(raw: String): Double? {
        val cleaned = unprotectCell(raw).trim().replace(",", "").replace("₹", "").trim()
        if (cleaned.isEmpty()) return null
        val v = cleaned.toDoubleOrNull() ?: return null
        return if (v.isNaN() || v.isInfinite()) null else v
    }
}
