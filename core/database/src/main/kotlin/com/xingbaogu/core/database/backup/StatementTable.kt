package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.backup.ImportFormat
import java.io.File
import java.math.BigDecimal
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import jxl.DateCell
import jxl.NumberCell
import jxl.Workbook
import jxl.WorkbookSettings

/** Identify the stream itself: SAF MIME types and extensions are unreliable. */
internal object StatementTable {
    private val ole = byteArrayOf(-48, -49, 17, -32, -95, -79, 26, -31)
    private val dateFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")

    private fun File.prefix(limit: Int) = inputStream().use { stream ->
        val buffer = ByteArray(minOf(length(), limit.toLong()).toInt())
        java.io.DataInputStream(stream).readFully(buffer)
        buffer
    }

    fun format(file: File): ImportFormat {
        val bytes = file.prefix(64)
        if (bytes.take(8) == ole.toList()) return ImportFormat.EXCEL_XLS
        if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte() &&
            (bytes[2] == 3.toByte() && bytes[3] == 4.toByte() || bytes[2] == 5.toByte() && bytes[3] == 6.toByte())) {
            return ImportFormat.EXCEL_XLSX
        }
        if (bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").startsWith("Xingbaogu CSV,")) {
            return ImportFormat.XINGBAOGU_CSV
        }
        return ImportFormat.TABLE_CSV
    }

    fun rows(file: File, format: ImportFormat, check: () -> Unit): List<CsvRecord> {
        requireBackup(file.length() in 1..(16L * 1024 * 1024), AppError.UNSUPPORTED_FORMAT, "表格大小超限")
        if (format == ImportFormat.EXCEL_XLS) return excel(file, check)
        if (format == ImportFormat.EXCEL_XLSX) return XlsxStatementTable.rows(file, check)
        return try { csv(file, Charsets.UTF_8, check) } catch (e: BackupFailure) {
            if (e.cause !is CharacterCodingException) throw e
            csv(file, Charset.forName("GB18030"), check)
        }
    }

    private fun csv(file: File, charset: Charset, check: () -> Unit): List<CsvRecord> {
        val sample = file.prefix(8192).toString(charset)
        val separator = listOf(',', '\t', ';').maxBy { sep ->
            sample.lineSequence().take(20).maxOfOrNull { line -> line.count { it == sep } } ?: 0
        }
        return file.inputStream().use { stream ->
            val reader = CsvReader(stream, separator, charset)
            val rows = ArrayList<CsvRecord>()
            var cells = 0
            while (true) {
                check()
                val row = reader.read() ?: break
                if (row.fields.all { it.isNullOrBlank() }) continue
                cells += row.fields.size
                corruptUnless(rows.size < 50_000 && cells <= 1_500_000, "表格行数超限")
                rows.add(row)
            }
            rows
        }
    }

    private fun excel(file: File, check: () -> Unit): List<CsvRecord> {
        val options = WorkbookSettings().apply {
            setSuppressWarnings(true)
            setDrawingsDisabled(true)
            setIgnoreBlanks(true)
            setCellValidationDisabled(true)
        }
        val workbook = Workbook.getWorkbook(file, options)
        try {
            val sheets = workbook.sheetNames
            val sheet = workbook.getSheet(sheets.indexOfFirst { it.trim() in setOf("账单", "流水", "交易明细") }.coerceAtLeast(0))
            corruptUnless(sheet.rows in 1..50_000 && sheet.columns in 1..128 && sheet.rows * sheet.columns <= 1_500_000, "工作表过大")
            return buildList {
                var chars = 0L
                repeat(sheet.rows) { row ->
                    check()
                    val fields = List(sheet.columns) { column ->
                        val cell = sheet.getCell(column, row)
                        val text = when (cell) {
                            is DateCell -> cell.date.toInstant().atZone(ZoneOffset.UTC).format(dateFormat)
                            is NumberCell -> BigDecimal.valueOf(cell.value).stripTrailingZeros().toPlainString()
                            else -> cell.contents
                        }
                        chars += text.length
                        corruptUnless(chars <= 16_000_000, "工作表文本过大")
                        text.takeUnless(String::isBlank)
                    }
                    if (fields.any { it != null }) add(CsvRecord(row + 1L, fields))
                }
            }
        } finally { workbook.close() }
    }
}
