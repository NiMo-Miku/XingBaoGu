package com.xingbaogu.core.model

import com.xingbaogu.core.model.asset.IncomeSyncReport
import com.xingbaogu.core.model.asset.SyncTrigger
import com.xingbaogu.core.model.asset.YieldWarning
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.bill.LedgerPage
import com.xingbaogu.core.model.bill.LedgerTag
import com.xingbaogu.core.model.bill.TransferDraft
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.core.model.settings.WebDavSettings
import com.xingbaogu.core.model.statistics.CalendarMonth
import com.xingbaogu.core.model.statistics.CategoryStat
import com.xingbaogu.core.model.statistics.DailyTotals
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class ModelContractTest {
    @Test
    fun `asset codes are explicit in both directions`() {
        assertCodes(
            AssetType.entries,
            mapOf(
                1 to AssetType.CASH_ACCOUNT,
                2 to AssetType.FUND_ACCOUNT,
                3 to AssetType.CREDIT_ACCOUNT,
                4 to AssetType.INVESTMENT_ACCOUNT,
                5 to AssetType.RECHARGE_ACCOUNT,
            ),
            AssetType::code,
            AssetType::fromCode,
        )
    }

    @Test
    fun `bill and category codes represent only income and expense`() {
        assertCodes(
            BillType.entries,
            mapOf(1 to BillType.EXPENSE, 2 to BillType.INCOME),
            BillType::code,
            BillType::fromCode,
        )
        assertCodes(
            CategoryType.entries,
            mapOf(1 to CategoryType.EXPENSE, 2 to CategoryType.INCOME),
            CategoryType::code,
            CategoryType::fromCode,
        )
    }

    @Test
    fun `unknown codes report type and rejected value`() {
        for (code in listOf(-1, 0, 8, Int.MAX_VALUE)) {
            assertUnknownCode("AssetType", code) { AssetType.fromCode(code) }
        }
        for (code in listOf(-1, 0, 3, Int.MAX_VALUE)) {
            assertUnknownCode("BillType", code) { BillType.fromCode(code) }
            assertUnknownCode("CategoryType", code) { CategoryType.fromCode(code) }
        }
    }

    @Test
    fun `configuration starts offline with the documented defaults`() {
        val config = Config(firstLaunchTime = 100L, updateTime = 200L)
        assertEquals(1L, config.id)
        assertTrue(config.enableHabitMemory)
        assertFalse(config.enableNetwork)
        assertFalse(config.enableMarketSync)
        assertEquals(24, config.marketSyncInterval)
        assertNull(config.webDavUrl)
        assertNull(config.webDavUser)
        assertFalse(config.webDavAutoBackup)
        assertEquals(7, config.webDavBackupInterval)
        assertEquals(1L, config.themeId)
        assertEquals(0, config.darkMode)
        assertEquals(1, config.monthStartDay)
        assertFalse(WebDavSettings().hasCredential)
    }

    @Test
    fun `ledger defaults keep tags empty and include bills in totals`() {
        val bill = bill()
        assertEquals(0L, bill.id)
        assertTrue(bill.tagIds.isEmpty())
        assertNull(bill.imagePath)
        assertNull(bill.currencyAmount)
        assertNull(bill.currencyRate)
        assertNull(bill.legacyBillId)
        assertFalse(bill.excludeFromBudget || bill.excludeFromTotal)
        assertEquals(0L, transfer().id)
        assertEquals(0.0, transfer().serviceCharge)
        assertTrue(transfer().tagIds.isEmpty())
        assertEquals(50, BillQuery(bookId = 1L).pageSize)
    }

    @Test
    fun `statistics is a singleton and theme dimensions use documented defaults`() {
        assertEquals(StatisticsSetting(1L, 1, true, true, true, 1, 100L), StatisticsSetting(updateTime = 100L))
        val theme = Theme(
            name = "Theme", colorPrimary = 0, colorSecondary = 0, colorBackground = 0, colorSurface = 0,
            colorTextPrimary = 0, colorTextSecondary = 0, colorIncome = 0, colorExpense = 0,
            colorTransfer = 0, updateTime = 100L,
        )
        assertEquals(0L, theme.id)
        assertNull(theme.backgroundImage)
        assertFalse(theme.isBuiltIn || theme.isDark)
        assertEquals(1.0f, theme.backgroundAlpha)
        assertEquals(12f, theme.cornerRadius)
        assertEquals(1.0f, theme.fontScale)
    }

    @Test
    fun `ledger records and drafts snapshot tag IDs when constructed or copied`() {
        val tags = mutableListOf(1L, 2L)
        val bill = bill(tags)
        val transfer = transfer(tags)
        val draft = BillDraft(
            bookId = 1L, type = BillType.EXPENSE, amount = 2.0, assetId = 2L, parentCategoryId = 3L,
            childCategoryId = 4L, time = 100L, tagIds = tags,
        )
        val transferDraft = TransferDraft(
            bookId = 1L, fromAssetId = 2L, toAssetId = 3L, fromAmount = 2.0,
            toAmount = 2.0, time = 100L, tagIds = tags,
        )
        val nextTags = mutableListOf(3L, 4L)
        val copies = listOf(
            bill.copy(tagIds = nextTags).tagIds,
            transfer.copy(tagIds = nextTags).tagIds,
            draft.copy(tagIds = nextTags).tagIds,
            transferDraft.copy(tagIds = nextTags).tagIds,
        )
        tags.clear()
        nextTags.clear()
        for (snapshot in listOf(bill.tagIds, transfer.tagIds, draft.tagIds, transferDraft.tagIds)) {
            assertReadOnlyList(listOf(1L, 2L), snapshot)
        }
        copies.forEach { assertReadOnlyList(listOf(3L, 4L), it) }
        assertEquals(bill, bill.copy())
        assertEquals(bill, bill(listOf(1L, 2L)))
        assertEquals(bill.hashCode(), bill.copy().hashCode())
    }

    @Test
    fun `ledger page snapshots projections and distinguishes transfers`() {
        val tag = LedgerTag(5L, "Work")
        val tags = mutableListOf(tag)
        val bill = LedgerItem.Bill(bill(), "Cash", "Food", "Lunch", tags)
        val transfer = LedgerItem.Transfer(transfer(), "Cash", "Bank", tags)
        val items = mutableListOf(bill, transfer)
        val page = LedgerPage(items)
        val pageCopy = page.copy(items = items)
        items.clear()
        tags.clear()
        assertReadOnlyList(listOf(bill, transfer), page.items)
        assertEquals(page, pageCopy)
        assertReadOnlyList(listOf(tag), bill.tags)
        assertReadOnlyList(listOf(tag), transfer.tags)
        assertEquals(LedgerDisplayType.EXPENSE, bill.displayType)
        assertEquals(LedgerDisplayType.TRANSFER, transfer.displayType)
        assertEquals(LedgerEntryId(LedgerEntryKind.TRANSFER, transfer.transfer.id), transfer.entryId)
    }

    @Test
    fun `statistics calendar and income lists are read only snapshots`() {
        val category = CategoryStat(2L, "Food", 2.0, 1, 100.0)
        val categories = mutableListOf(category)
        val statistics = StatisticsData(2.0, 0.0, -2.0, 2.0, categories = categories)
        categories.clear()
        assertReadOnlyList(listOf(category), statistics.categories)

        val day = DailyTotals("2026-12-01")
        val days = mutableListOf(day)
        val calendar = CalendarMonth(1L, "2026-12", "Asia/Shanghai", days)
        days.clear()
        assertReadOnlyList(listOf(day), calendar.days)

        val warning = YieldWarning(1L, "2026-12-01", "Missing yield")
        val warnings = mutableListOf(warning)
        val sync = IncomeSyncReport(SyncTrigger.MANUAL).copy(warnings = warnings)
        warnings.clear()
        assertReadOnlyList(listOf(warning), sync.warnings)
    }

    @Test
    fun `monetary values reject non finite inputs`() {
        for (value in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { bill().copy(amount = value) }
            assertThrows(IllegalArgumentException::class.java) { bill().copy(currencyAmount = value) }
            assertThrows(IllegalArgumentException::class.java) { transfer().copy(serviceCharge = value) }
            assertThrows(IllegalArgumentException::class.java) {
                Asset(1L, 1L, "Cash", AssetType.CASH_ACCOUNT, value, createTime = 0L, updateTime = 0L)
            }
        }
    }

    private fun bill(tags: List<Long> = emptyList()): Bill = Bill(
        bookId = 1L, type = BillType.EXPENSE, amount = 2.0, assetId = 2L, parentCategoryId = 3L,
        childCategoryId = 4L, time = 100L, tagIds = tags, createTime = 100L, updateTime = 100L,
    )

    private fun transfer(tags: List<Long> = emptyList()): Transfer = Transfer(
        bookId = 1L, fromAssetId = 2L, toAssetId = 3L, fromAmount = 2.0, toAmount = 2.0,
        time = 100L, tagIds = tags, createTime = 100L, updateTime = 100L,
    )

    private fun <E : Enum<E>> assertCodes(
        entries: List<E>, expected: Map<Int, E>, code: (E) -> Int, fromCode: (Int) -> E,
    ) {
        assertEquals(expected, entries.associateBy(code))
        expected.forEach { (value, entry) -> assertEquals(entry, fromCode(value)) }
    }

    private fun assertUnknownCode(type: String, code: Int, call: () -> Any) {
        val exception = assertThrows(IllegalArgumentException::class.java) { call() }
        assertEquals("Unknown $type code: $code", exception.message)
    }

    private fun <T> assertReadOnlyList(expected: List<T>, actual: List<T>) {
        assertEquals(expected, actual)
        assertFalse(actual is MutableList<*>)
    }
}
