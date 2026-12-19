package com.xingbaogu.core.database.importer

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.database.backup.BackupFailure
import com.xingbaogu.core.database.backup.CsvReader
import com.xingbaogu.core.database.backup.CsvRecord
import com.xingbaogu.core.database.backup.corruptUnless
import com.xingbaogu.core.database.backup.requireBackup
import com.xingbaogu.domain.usecase.backup.ImportLegacyUseCase
import java.io.InputStream
import java.nio.charset.CharacterCodingException

internal enum class LegacyBillColumn(val header: String) {
    DATE("日期"),
    TYPE("收支类型"),
    AMOUNT("金额"),
    PARENT_CATEGORY("类别"),
    CHILD_CATEGORY("二级分类"),
    ASSET("账户"),
    BOOK("账本"),
    REFUND("退款"),
    REFUND_DETAIL("退款明细"),
    DISCOUNT("优惠"),
    REMARK("备注"),
    TAGS("标签"),
    REIMBURSEMENT_ASSET("报销账户"),
    REIMBURSEMENT_AMOUNT("报销金额"),
    REIMBURSEMENT_DETAIL("报销明细"),
    CURRENCY("多币种"),
    ADDRESS("地址"),
    CREATED_BY("创建用户"),
    OTHER("其他"),
    ATTACHMENT_1("附件1"),
    ATTACHMENT_2("附件2"),
    ATTACHMENT_3("附件3"),
    ATTACHMENT_4("附件4"),
    ATTACHMENT_5("附件5"),
}

internal data class LegacyBillCsvRow(val line: Long, private val fields: List<String?>) {
    val hasAllColumns: Boolean get() = fields.size == LegacyBillColumn.entries.size

    operator fun get(column: LegacyBillColumn): String? = fields[column.ordinal]
}

internal data class LegacyBillCsv(val rows: List<LegacyBillCsvRow>, val malformedLine: Long?)

internal object LegacyBillCsvReader {
    fun read(source: InputStream, ensureActive: () -> Unit): LegacyBillCsv {
        val input = source.buffered()
        input.mark(OLE_MAGIC.size)
        val isOle = OLE_MAGIC.all { input.read() == it }
        requireBackup(!isOle, AppError.UNSUPPORTED_FORMAT, ImportLegacyUseCase.UNSUPPORTED_FORMAT_MESSAGE)
        input.reset()

        val reader = CsvReader(input)
        val header = reader.read()
        val headers = header?.fields.orEmpty().map { it?.trim() }
        val columns = LegacyBillColumn.entries.map { headers.indexOf(it.header) }
        requireBackup(headers.size == columns.size && columns.none { it < 0 }, AppError.UNSUPPORTED_FORMAT,
            "CSV 表头需要包含原应用导出的 24 个列名")

        val rows = mutableListOf<LegacyBillCsvRow>()
        var nextLine = checkNotNull(header).nextPhysicalLine()
        var characters = 0L
        while (true) {
            ensureActive()
            val record = try {
                reader.read()
            } catch (failure: BackupFailure) {
                if (failure.cause is CharacterCodingException) throw failure
                // Quoted fields can span lines. After a syntax error, the next record boundary is unknown.
                return LegacyBillCsv(rows, nextLine)
            } ?: break
            characters += record.fields.size + record.fields.sumOf { it?.length ?: 0 }
            corruptUnless(characters <= MAX_CHARACTERS, "CSV exceeds the size limit")
            nextLine = record.nextPhysicalLine()
            if (record.fields.all { it.isNullOrBlank() }) continue
            corruptUnless(rows.size < MAX_ROWS, "CSV row limit exceeded")
            val fields = if (record.fields.size == columns.size) columns.map { record.fields[it] } else record.fields
            rows += LegacyBillCsvRow(record.line, fields)
        }
        return LegacyBillCsv(rows, null)
    }

    private fun CsvRecord.nextPhysicalLine(): Long =
        line + 1 + fields.sumOf { field -> if (field == null) 0 else lineBreaks.findAll(field).count() }

    private val OLE_MAGIC = intArrayOf(0xD0, 0xCF, 0x11, 0xE0)
    private val lineBreaks = Regex("\\r\\n|[\\r\\n]")
    private const val MAX_CHARACTERS = 16L * 1024 * 1024
    private const val MAX_ROWS = 250_000
}
