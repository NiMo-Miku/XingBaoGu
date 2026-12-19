package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.backup.ImportFormat
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class XlsxStatementTableTest {
    @Test fun choosesVisibleNamedSheetUsingRelationshipsAndKeepsSparseColumnsAndRowNumbers() {
        val files = workbook(listOf(
            Triple("说明", "intro", "visible"), Triple("账单", "hidden", "hidden"), Triple("交易明细", "ledger", "visible"),
        )).apply {
            this["xl/worksheets/intro.xml"] = sheet("<row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>说明</t></is></c></row>")
            this["xl/worksheets/ledger.xml"] = sheet("""
                <row r="3"><c r="A3" t="s"><v>0</v></c><c r="C3" t="inlineStr"><is><r><t>金</t></r><r><t>额</t></r></is></c></row>
                <row r="7"><c r="A7" t="d"><v>2026-12-18T09:30:00</v></c><c r="C7"><v>1.2300E2</v></c><c r="D7" t="inlineStr"><is><t>中文备注</t></is></c></row>
            """.trimIndent())
            this["xl/sharedStrings.xml"] = """<sst xmlns="$MAIN"><si><r><t>日</t></r><r><t>期</t></r><rPh sb="0" eb="1"><t>拼音</t></rPh></si></sst>"""
        }
        withZip(files) { file ->
            val rows = XlsxStatementTable.rows(file) {}
            assertEquals(listOf(3L, 7L), rows.map { it.line })
            assertEquals(listOf("日期", null, "金额"), rows[0].fields)
            assertEquals(listOf("2026-12-18 09:30:00", null, "123", "中文备注"), rows[1].fields)
        }
    }

    @Test fun converts1900BuiltinAndCustomStylesAndUsesOnlyCachedFormulaValues() {
        val files = workbook().apply {
            this["xl/styles.xml"] = """<styleSheet xmlns="$MAIN"><numFmts count="1"><numFmt numFmtId="165" formatCode="yyyy年m月d日 h:mm:ss"/></numFmts><cellXfs count="3"><xf numFmtId="0"/><xf numFmtId="14"/><xf numFmtId="165"/></cellXfs></styleSheet>"""
            this["xl/worksheets/data.xml"] = sheet("""
                <row r="1"><c r="A1" s="1"><v>1</v></c><c r="B1" s="1"><v>61</v></c><c r="C1" s="2"><v>46374.5</v></c><c r="D1"><f>HYPERLINK("https://invalid",1)</f><v>3.50</v></c><c r="E1"><f>1+2</f></c><c r="F1" t="b"><v>1</v></c></row>
            """.trimIndent())
        }
        withZip(files) { file ->
            assertEquals(listOf("1900-01-01 00:00:00", "1900-03-01 00:00:00", "2026-12-18 12:00:00", "3.5", null, "true"),
                XlsxStatementTable.rows(file) {}.single().fields)
        }
    }

    @Test fun acceptsSafeParentRelativeTargetsAndIgnoresUnrelatedExternalLinksAndExtensionElements() {
        val files = workbook().apply {
            this["xl/_rels/workbook.xml.rels"] = """<Relationships xmlns="$RELS"><Relationship Id="r0" Type="$DOC/worksheet" Target="../xl/worksheets/data.xml"/><Relationship Id="web" Type="$DOC/hyperlink" Target="https://invalid" TargetMode="External"/></Relationships>"""
            this["xl/worksheets/data.xml"] = """<worksheet xmlns="$MAIN" xmlns:x="urn:extension"><sheetData><row><c><v>2</v></c></row></sheetData><x:row><x:c><x:v>99</x:v></x:c></x:row></worksheet>"""
        }
        withZip(files) { assertEquals(listOf(CsvRecord(1, listOf("2"))), XlsxStatementTable.rows(it) {}) }
    }

    @Test fun converts1904DateSystemAndMapsRowsIntoStatementEntries() {
        val files = workbook(date1904 = true).apply {
            this["xl/styles.xml"] = """<styleSheet xmlns="$MAIN"><cellXfs><xf numFmtId="0"/><xf numFmtId="22"/></cellXfs></styleSheet>"""
            this["xl/worksheets/data.xml"] = sheet("""
                <row r="1"><c r="A1" t="inlineStr"><is><t>日期时间</t></is></c><c r="B1" t="inlineStr"><is><t>金额</t></is></c></row>
                <row r="2"><c r="A2" s="1"><v>0.25</v></c><c r="B2"><v>-12.01</v></c></row>
            """.trimIndent())
        }
        withZip(files) { file ->
            val rows = XlsxStatementTable.rows(file) {}
            assertEquals("1904-01-01 06:00:00", rows[1].fields[0])
            val batch = StatementMapper.parse(rows, ZoneId.of("Asia/Shanghai"))
            assertEquals(0, batch.skipped)
            assertEquals("12.01", batch.entries.single().amount.toPlainString())
        }
    }

    @Test fun fallsBackToFirstVisibleWorksheetAndRejectsExcelLeapDay() {
        val files = workbook(listOf(Triple("说明", "data", "visible"))).apply {
            this["xl/styles.xml"] = """<styleSheet xmlns="$MAIN"><cellXfs><xf numFmtId="14"/></cellXfs></styleSheet>"""
            this["xl/worksheets/data.xml"] = sheet("<row><c><v>59</v></c></row>")
        }
        withZip(files) { assertEquals("1900-02-28 00:00:00", XlsxStatementTable.rows(it) {}.single().fields.single()) }
        files["xl/worksheets/data.xml"] = sheet("<row><c><v>60</v></c></row>")
        withZip(files) { assertThrows(BackupFailure::class.java) { XlsxStatementTable.rows(it) {} } }
    }

    @Test fun rejectsOrdinaryZipBrokenXmlDtdExternalRelationshipsAndTraversal() {
        withZip(mapOf("notes.txt" to "not a workbook")) { file ->
            assertEquals(AppError.UNSUPPORTED_FORMAT, assertThrows(BackupFailure::class.java) { XlsxStatementTable.rows(file) {} }.error)
        }
        val cases = listOf(
            workbook().apply { this["xl/worksheets/data.xml"] = "<broken>" },
            workbook().apply { this["xl/worksheets/data.xml"] = """<!DOCTYPE worksheet [<!ENTITY x "secret">]><worksheet xmlns="$MAIN"><sheetData><row><c t="inlineStr"><is><t>&x;</t></is></c></row></sheetData></worksheet>""" },
            workbook().apply { this["xl/_rels/workbook.xml.rels"] = """<Relationships xmlns="$RELS"><Relationship Id="r1" Type="$DOC/worksheet" Target="https://invalid/sheet.xml" TargetMode="External"/></Relationships>""" },
            workbook().apply { this["../outside.xml"] = "bad" },
            workbook().apply { this["xl/_rels/workbook.xml.rels"] = """<Relationships xmlns="$RELS"><Relationship Id="r1" Type="$DOC/worksheet" Target="../../outside.xml"/></Relationships>""" },
        )
        cases.forEach { files -> withZip(files) { file -> assertThrows(BackupFailure::class.java) { XlsxStatementTable.rows(file) {} } } }
        val file = Files.createTempFile("xlsx-broken", ".xlsx").toFile()
        try { file.writeBytes(byteArrayOf(0x50, 0x4b, 3, 4, 0)); assertThrows(BackupFailure::class.java) { XlsxStatementTable.rows(file) {} } }
        finally { assertTrue(file.delete()) }
    }

    @Test fun rejectsOversizedCoordinatesTextAndZipEntryCount() {
        val cases = listOf(
            workbook().apply { this["xl/worksheets/data.xml"] = sheet("<row r=\"50001\"><c><v>1</v></c></row>") },
            workbook().apply { this["xl/worksheets/data.xml"] = sheet("<row r=\"1\"><c r=\"DY1\"><v>1</v></c></row>") },
            workbook().apply { this["xl/worksheets/data.xml"] = sheet("<row><c t=\"inlineStr\"><is><t>${"a".repeat(1_048_577)}</t></is></c></row>") },
            workbook().apply { repeat(2049) { this["extra/$it"] = "" } },
            workbook().apply { this["oversize.bin"] = "a".repeat(16 * 1024 * 1024 + 1) },
        )
        cases.forEach { files -> withZip(files) { file -> assertThrows(BackupFailure::class.java) { XlsxStatementTable.rows(file) {} } } }
    }

    @Test fun propagatesCancellationWithoutReplacingItWithFormatError() {
        val cancelled = CancellationException("cancelled")
        withZip(workbook()) { file ->
            val thrown = assertThrows(CancellationException::class.java) { XlsxStatementTable.rows(file) { throw cancelled } }
            assertSame(cancelled, thrown)
        }
    }

    @Test fun statementTableDetectsPkContentAndFeedsExistingMapper() {
        val files = workbook().apply {
            this["xl/worksheets/data.xml"] = sheet("""
                <row r="2"><c t="inlineStr"><is><t>交易时间</t></is></c><c t="inlineStr"><is><t>金额</t></is></c><c t="inlineStr"><is><t>收支</t></is></c></row>
                <row r="8"><c t="inlineStr"><is><t>2026-12-18 10:05:00</t></is></c><c><v>58.90</v></c><c t="inlineStr"><is><t>支出</t></is></c></row>
            """.trimIndent())
        }
        withZip(files) { file ->
            val format = StatementTable.format(file)
            assertEquals(ImportFormat.EXCEL_XLSX, format)
            val batch = StatementMapper.parse(StatementTable.rows(file, format) {}, ZoneId.of("Asia/Shanghai"))
            assertEquals(1, batch.entries.size)
            assertEquals(0, batch.skipped)
            assertEquals("58.90", batch.entries.single().amount.toPlainString())
        }
        withZip(mapOf("notes.txt" to "ordinary zip")) { file ->
            assertEquals(ImportFormat.EXCEL_XLSX, StatementTable.format(file))
            val failure = assertThrows(BackupFailure::class.java) { StatementTable.rows(file, StatementTable.format(file)) {} }
            assertEquals(AppError.UNSUPPORTED_FORMAT, failure.error)
        }
    }

    private fun workbook(sheets: List<Triple<String, String, String>> = listOf(Triple("账单", "data", "visible")), date1904: Boolean = false) = linkedMapOf(
        "[Content_Types].xml" to """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/></Types>""",
        "_rels/.rels" to """<Relationships xmlns="$RELS"><Relationship Id="book" Type="$DOC/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
        "xl/workbook.xml" to """<workbook xmlns="$MAIN" xmlns:r="$DOC"><workbookPr date1904="$date1904"/><sheets>${sheets.mapIndexed { i, (name, _, state) -> """<sheet name="$name" sheetId="${i + 1}" state="$state" r:id="r$i"/>""" }.joinToString("")}</sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="$RELS">${sheets.mapIndexed { i, (_, path, _) -> """<Relationship Id="r$i" Type="$DOC/worksheet" Target="worksheets/$path.xml"/>""" }.joinToString("")}<Relationship Id="strings" Type="$DOC/sharedStrings" Target="sharedStrings.xml"/><Relationship Id="styles" Type="$DOC/styles" Target="styles.xml"/></Relationships>""",
        "xl/sharedStrings.xml" to """<sst xmlns="$MAIN"/>""",
        "xl/styles.xml" to """<styleSheet xmlns="$MAIN"><cellXfs><xf numFmtId="0"/></cellXfs></styleSheet>""",
        "xl/worksheets/data.xml" to sheet("<row><c><v>1</v></c></row>"),
    )

    private fun sheet(rows: String) = """<worksheet xmlns="$MAIN"><sheetData>$rows</sheetData></worksheet>"""
    private fun withZip(files: Map<String, String>, action: (File) -> Unit) {
        val path = Files.createTempFile("xlsx-table", ".xlsx")
        val file = path.toFile()
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                files.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            }
            action(file)
        } finally { assertTrue(file.delete()) }
    }

    private companion object {
        const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        const val DOC = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        const val RELS = "http://schemas.openxmlformats.org/package/2006/relationships"
    }
}
