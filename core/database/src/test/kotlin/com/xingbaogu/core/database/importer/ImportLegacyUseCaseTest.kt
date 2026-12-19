package com.xingbaogu.core.database.importer

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.ImportFormat
import com.xingbaogu.core.model.backup.ImportLocation
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.usecase.backup.ImportLegacyUseCase
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ImportLegacyUseCaseTest {
    private val store = FakeLegacyStore()
    private val documents = FixtureDocuments()
    private val useCase = importer()

    @Test
    fun `previews and imports UTF-8 rows with reordered headers and quoted fields`() = runBlocking {
        val expense = row().apply {
            this[10] = " 第一行, \"测试\"\r\n第二行 "
            this[11] = "通勤；未知标签、通勤"
            this[16] = "测试路"
            IGNORED.forEach { this[it] = "示例值" }
        }
        val income = row().apply {
            this[0] = "2025/03/04 09:10"
            this[1] = "收入"
            this[2] = "12"
            this[3] = "测试收入"
            this[4] = "奖金"
        }
        setCsv(expense, income, reverseColumns = true)

        val preview = useCase.preview(DOCUMENT).value()
        assertEquals(DOCUMENT, preview.archiveId)
        assertEquals(ImportFormat.XINGBAOGU_CSV, preview.format)
        assertEquals(2, preview.importableCount)
        assertEquals(0, preview.skippedCount)
        assertEquals(listOf(ImportLocation.FileRow(2), ImportLocation.FileRow(2)), preview.errors.map { it.location })
        assertTrue(preview.errors[0].message.startsWith("MissingTag"))
        assertTrue(preview.errors[0].message.contains("未知标签"))
        assertTrue(preview.errors[1].message.startsWith("UnsupportedFields"))
        IGNORED.forEach { assertTrue(preview.errors[1].message.contains(HEADERS[it])) }
        assertTrue(store.bills.isEmpty())
        assertTrue(documents.closed)

        val report = useCase.confirm(preview.token).value()
        assertEquals(2, report.importedCount)
        assertEquals(preview.errors, report.errors)
        val (debit, credit) = store.bills
        assertEquals(BillType.EXPENSE, debit.type)
        assertEquals(4.5, debit.amount)
        assertEquals(Instant.parse("2025-03-04T09:10:00Z").toEpochMilli(), debit.time)
        assertEquals(expense[10], debit.remark)
        assertEquals(listOf(7L), debit.tagIds)
        assertEquals(expense[16], debit.poiAddress)
        assertEquals(BillType.INCOME, credit.type)
        assertEquals(12.0, credit.amount)
        assertEquals(debit.time, credit.time)
        assertEquals(7.5, store.balance)
    }

    @Test
    fun `rejects OLE by magic before reading the ledger`() = runBlocking {
        documents.bytes = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte())

        assertEquals(Result.Failure(AppError.UNSUPPORTED_FORMAT), useCase.preview(DOCUMENT))
        assertEquals("请在 Excel 中另存为 CSV UTF-8 后导入", ImportLegacyUseCase.UNSUPPORTED_FORMAT_MESSAGE)
        assertEquals(0, store.transactions)
        assertTrue(documents.closed)
    }

    @Test
    fun `rejects an unrelated CSV header`() = runBlocking {
        documents.bytes = "日期,金额\n2025-03-04 09:10,4.5".toByteArray()

        assertEquals(Result.Failure(AppError.UNSUPPORTED_FORMAT), useCase.preview(DOCUMENT))
        assertEquals(0, store.transactions)
    }

    @Test
    fun `skips rows with missing references and reports physical line numbers`() = runBlocking {
        setCsv(
            row().apply { this[10] = "一行备注\r\n下一行" },
            row().apply { this[6] = "未知账本" },
            row().apply { this[5] = "其他账本账户" },
            row().apply { this[3] = "未知父分类" },
            row().apply { this[4] = "奖金" },
            row().apply { this[4] = "" },
        )

        val preview = useCase.preview(DOCUMENT).value()
        assertEquals(1, preview.importableCount)
        assertEquals(5, preview.skippedCount)
        assertEquals((4L..8L).map(ImportLocation::FileRow), preview.errors.map { it.location })
        assertEquals(
            listOf("MissingBook", "MissingAsset", "MissingCategory", "MissingCategory", "MissingCategory"),
            preview.errors.map { it.message.substringBefore('（') },
        )
        assertEquals(5, useCase.confirm(preview.token).value().skippedCount)
        assertEquals(1, store.bills.size)
    }

    @Test
    fun `locates invalid values and a terminal CSV syntax error`() = runBlocking {
        val header = HEADERS.joinToString(",")
        val rows = listOf(
            row().apply { this[0] = "2025-02-29 09:10" },
            row().apply { this[2] = "NaN" },
            row().apply { this[1] = "转账" },
            listOf("2025-03-04 09:10", "支出"),
            row(),
        )
        documents.bytes = (header + "\n" + rows.joinToString("\n", transform = ::csvLine) + "\n\"未闭合").toByteArray()

        val preview = useCase.preview(DOCUMENT).value()
        assertEquals(1, preview.importableCount)
        assertEquals(5, preview.skippedCount)
        assertEquals(listOf(2L, 3L, 4L, 5L, 7L).map(ImportLocation::FileRow), preview.errors.map { it.location })
        assertEquals(
            listOf("InvalidDate", "InvalidAmount", "UnsupportedBillType", "InvalidColumns", "InvalidCsv"),
            preview.errors.map { it.message.substringBefore('（') },
        )
    }

    @Test
    fun `detects equivalent CSV rows and duplicates imported since preview`() = runBlocking {
        setCsv(row(), row().apply {
            this[0] = "2025/03/04 09:10"
            this[2] = "-4.50"
        })
        val first = useCase.preview(DOCUMENT).value()
        val second = useCase.preview(DOCUMENT).value()
        assertEquals(1, first.importableCount)
        assertEquals(1, first.skippedCount)
        assertEquals(ImportLocation.FileRow(3), first.errors.single().location)

        assertEquals(1, useCase.confirm(first.token).value().importedCount)
        val repeated = useCase.confirm(second.token).value()
        assertEquals(0, repeated.importedCount)
        assertEquals(2, repeated.skippedCount)
        assertTrue(repeated.errors.all { it.message.startsWith("Duplicate") })
        assertEquals(listOf(ImportLocation.FileRow(2), ImportLocation.FileRow(3)), repeated.errors.map { it.location })
        val freshPreview = importer().preview(DOCUMENT).value()
        assertEquals(0, freshPreview.importableCount)
        assertEquals(2, freshPreview.skippedCount)
        assertEquals(-4.5, store.balance)
    }

    @Test
    fun `rolls back earlier bills and balance updates when a later write fails`() = runBlocking {
        setCsv(row(), row().apply { this[2] = "-17" })
        val preview = useCase.preview(DOCUMENT).value()
        store.failAfter = 1

        assertEquals(Result.Failure(AppError.STORAGE), useCase.confirm(preview.token))
        assertEquals(2, store.writeAttempts)
        assertTrue(store.bills.isEmpty())
        assertEquals(0.0, store.balance)

        store.failAfter = null
        assertEquals(2, useCase.confirm(preview.token).value().importedCount)
        assertEquals(-21.5, store.balance)
        assertEquals(Result.Failure(AppError.CONFLICT), useCase.confirm(preview.token))
    }

    @Test
    fun `cancels a staged preview`() = runBlocking {
        setCsv(row())
        val preview = useCase.preview(DOCUMENT).value()
        assertEquals(Result.Success(Unit), useCase.cancel(preview.token))
        assertEquals(Result.Failure(AppError.CONFLICT), useCase.confirm(preview.token))
        assertTrue(store.bills.isEmpty())
    }

    @Test
    fun `rejects confirmation after the live database was replaced`() = runBlocking {
        setCsv(row())
        val preview = useCase.preview(DOCUMENT).value()
        store.generation++

        assertEquals(Result.Failure(AppError.CONFLICT), useCase.confirm(preview.token))
        assertEquals(0, store.writeAttempts)
    }

    private fun importer() =
        ImportLegacyUseCase(RoomLegacyImportRepository(store, ZoneOffset.UTC, now = { 99L }), documents)

    private fun setCsv(vararg rows: List<String>, reverseColumns: Boolean = false) {
        val lines = listOf(HEADERS) + rows
        documents.bytes = lines.joinToString("\r\n", "\uFEFF", "\r\n") {
            csvLine(if (reverseColumns) it.reversed() else it)
        }.toByteArray()
    }

    private fun row() = MutableList(HEADERS.size) { "" }.apply {
        listOf("2025-03-04 09:10", "支出", "-4.5", "测试支出", "公交", "测试零钱", "测试账本")
            .forEachIndexed { index, value -> this[index] = value }
    }

    private fun csvLine(fields: List<String>) = fields.joinToString(",") {
        if (it.any { char -> char in ",\"\r\n" }) "\"${it.replace("\"", "\"\"")}\"" else it
    }

    private fun <T> Result<T>.value(): T = (this as Result.Success).value

    private companion object {
        const val DOCUMENT = "test-doc"
        val HEADERS = listOf(
            "日期", "收支类型", "金额", "类别", "二级分类", "账户", "账本", "退款", "退款明细", "优惠",
            "备注", "标签", "报销账户", "报销金额", "报销明细", "多币种", "地址", "创建用户", "其他",
            "附件1", "附件2", "附件3", "附件4", "附件5",
        )
        val IGNORED = listOf(7, 8, 9, 12, 13, 14, 15, 17, 18, 19, 20, 21, 22, 23)
    }
}
