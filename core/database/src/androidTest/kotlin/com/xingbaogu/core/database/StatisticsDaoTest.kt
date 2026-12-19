package com.xingbaogu.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.cache.StatisticsCache
import com.xingbaogu.core.database.entity.BillEntity
import com.xingbaogu.core.database.entity.ChildCategoryEntity
import com.xingbaogu.core.database.entity.ParentCategoryEntity
import com.xingbaogu.core.database.entity.TransferEntity
import com.xingbaogu.core.database.repository.RoomBudgetRepository
import com.xingbaogu.core.database.repository.RoomBillRepository
import com.xingbaogu.core.database.repository.RoomStatisticsRepository
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.Budget
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.statistics.AssetStat
import com.xingbaogu.core.model.statistics.DailyTotals
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsDimension
import com.xingbaogu.core.model.statistics.StatisticsQuery
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class StatisticsDaoTest {
    private lateinit var db: XingbaoguDatabase
    private lateinit var bill: BillEntity
    private lateinit var otherCategory: BillEntity
    private var hiddenAsset = 0L
    private val zone = ZoneId.of("America/New_York")
    private val start = midnight("2024-03-01")
    private val end = midnight("2024-04-01")

    @Before
    fun open() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, XingbaoguDatabase::class.java).build()
        DefaultDataSeeder(db).seed(1L)
        val book = db.bookDao().list().single()
        val asset = db.assetDao().list(book.id).single()
        hiddenAsset = db.assetDao().insert(asset.copy(id = 0L, name = "Hidden", hide = true))
        val category = db.categoryDao().listChildren(type = 1).single()
        bill = BillEntity(bookId = book.id, type = 1, amount = 10.0, assetId = asset.id,
            parentCategoryId = category.parentId, childCategoryId = category.id, time = start,
            createTime = 1L, updateTime = 1L)
        val parent = db.categoryDao().insertParent(ParentCategoryEntity(name = "Other parent", type = 1, updateTime = 1L))
        val child = db.categoryDao().insertChild(ChildCategoryEntity(parentId = parent, name = "Other child", type = 1,
            updateTime = 1L))
        otherCategory = bill.copy(parentCategoryId = parent, childCategoryId = child)
    }

    @After
    fun close() = db.close()

    @Test
    fun totalsCategoriesAndBudgetUseIndependentExclusionFlags() = runBlocking {
        val income = db.categoryDao().listChildren(type = 2).single()
        listOf(
            bill,
            bill.copy(amount = 20.0, excludeFromTotal = true),
            bill.copy(amount = 30.0, excludeFromBudget = true),
            bill.copy(amount = 1000.0, excludeFromBudget = true, excludeFromTotal = true),
            bill.copy(type = 2, amount = 7.0, parentCategoryId = income.parentId, childCategoryId = income.id),
            bill.copy(time = start - 1L, amount = 90.0),
            bill.copy(time = end, amount = 90.0),
            otherCategory.copy(amount = 1.0, time = end - 1L),
            otherCategory.copy(assetId = hiddenAsset, amount = 3.0),
        ).forEach { db.billDao().insert(it) }
        db.transferDao().insert(transfer(start))

        val statistics = RoomStatisticsRepository(db)
        val query = query()
        val totals = statistics.read(query)
        assertEquals(41.0, totals.totalExpense, 0.0)
        assertEquals(7.0, totals.totalIncome, 0.0)
        assertEquals(-34.0, totals.balance, 0.0)
        assertEquals(41.0 / 31, totals.dailyAverage, 0.0)
        assertEquals(listOf(bill.parentCategoryId, null), totals.categories.map { it.categoryId })
        assertEquals(100.0, totals.categories.sumOf { it.percentage }, 1e-10)
        assertEquals(44.0, statistics.read(query.copy(includeHiddenAssets = true)).totalExpense, 0.0)
        val drilldown = statistics.read(query.copy(parentCategoryId = bill.parentCategoryId))
        assertEquals(bill.childCategoryId, drilldown.categories.single().categoryId)

        val budget = RoomBudgetRepository(db)
        val overall = Budget(bookId = bill.bookId, type = 1, amount = 32.0, month = "2024-03", updateTime = 1L)
        budget.save(overall).value()
        budget.save(overall.copy(type = 2, categoryId = bill.parentCategoryId)).value()
        val progress = budget.observeProgress(bill.bookId, overall.month, zone.id).first().value()
        assertEquals(listOf(34.0, 30.0), progress.map { it.used })
        assertEquals(listOf(-2.0, 2.0), progress.map { it.remaining })
        assertEquals(listOf(true, false), progress.map { it.isOverspent })
    }

    @Test
    fun parentOnlyAndChildBillsAppearAsDisjointDrilldownRows() = runBlocking {
        db.billDao().insert(bill.copy(amount = 5.0))
        db.billDao().insert(bill.copy(amount = 7.0, childCategoryId = null))
        val data = RoomStatisticsRepository(db).read(query().copy(parentCategoryId = bill.parentCategoryId))
        assertEquals(12.0, data.totalExpense, 0.0)
        assertEquals(12.0, data.categories.sumOf { it.total }, 0.0)
        assertEquals(mapOf(bill.childCategoryId to 5.0, null to 7.0), data.categories.associate { it.categoryId to it.total })
        var detailCursor: com.xingbaogu.core.model.bill.LedgerCursor? = null
        val detailRows = mutableListOf<com.xingbaogu.core.model.bill.LedgerItem>()
        do {
            val page = GetBillsUseCase(RoomBillRepository(db))(
                BillQuery(bill.bookId, range = TimeRange(start, end), parentCategoryId = bill.parentCategoryId, pageSize = 1),
                detailCursor,
            ).let { result -> (result as Result.Success).value }
            detailRows += page.items
            detailCursor = page.nextCursor
        } while (detailCursor != null)
        assertEquals(12.0, detailRows.sumOf { (it as com.xingbaogu.core.model.bill.LedgerItem.Bill).bill.amount }, 0.0)
        assertEquals(2, detailRows.size)
    }

    @Test
    fun calendarSeparatesEntryPresenceAndUsesExplicitZoneAcrossDst() = runBlocking {
        val march10 = midnight("2024-03-10")
        val march11 = midnight("2024-03-11")
        assertEquals(Duration.ofHours(23).toMillis(), march11 - march10)
        db.billDao().insert(bill.copy(time = march10))
        db.billDao().insert(bill.copy(time = march11, excludeFromTotal = true))
        db.transferDao().insert(transfer(midnight("2024-03-12")))
        db.billDao().insert(bill.copy(time = midnight("2024-03-13"), amount = 0.0))
        db.billDao().insert(bill.copy(time = start - 1L))
        db.billDao().insert(bill.copy(time = end))

        val repository = RoomStatisticsRepository(db)
        val days = repository.observeCalendarMonth(bill.bookId, "2024-03", zone.id).first().value().days
        assertEquals(31, days.size)
        assertEquals(listOf(
            DailyTotals("2024-03-10", expense = 10.0, hasEntries = true),
            DailyTotals("2024-03-11", hasEntries = true),
            DailyTotals("2024-03-12", hasEntries = true),
            DailyTotals("2024-03-13", hasEntries = true),
            DailyTotals("2024-03-14"),
        ), days.subList(9, 14))
        val utc = repository.observeCalendarMonth(bill.bookId, "2024-03", "UTC").first().value()
        assertEquals(DailyTotals("2024-03-01"), days.first())
        assertEquals(10.0, utc.days.first().expense, 0.0)
    }

    @Test
    fun trendDownsamplingUsesCalendarBucketsAndZeroFills() = runBlocking {
        db.billDao().insert(bill)
        val repository = RoomStatisticsRepository(db)
        val last = LocalDate.parse("2024-03-01")
        suspend fun dates(dayCount: Long): List<String> {
            val range = TimeRange(midnight(last.minusDays(dayCount - 1).toString()), midnight("2024-03-02"))
            val trend = repository.read(query().copy(range = range)).trend
            assertEquals(10.0, trend.sumOf { it.expense }, 0.0)
            return trend.map { it.date }
        }
        assertEquals(60, dates(60L).size)
        assertEquals("2024-02-26", dates(61L).last())
        assertEquals("2024-02-26", dates(365L).last())
        assertEquals("2024-03-01", dates(366L).last())
    }

    @Test
    fun assetMovementsIncludeTransfersAndReconstructBoundariesFromCurrentBalance() = runBlocking {
        db.billDao().insert(bill.copy(excludeFromTotal = true))
        db.billDao().insert(bill.copy(time = end, amount = 2.0))
        db.transferDao().insert(transfer(start).copy(serviceCharge = 1.0))
        db.assetDao().adjustBalance(bill.assetId, 82.0, 1L)
        db.assetDao().adjustBalance(hiddenAsset, 5.0, 1L)
        val query = query().copy(dimension = StatisticsDimension.ASSET)
        val stats = RoomStatisticsRepository(db).read(query)
        assertEquals(0.0, stats.totalExpense, 0.0)
        assertEquals(listOf(AssetStat(bill.assetId, "现金", 100.0, 0.0, 16.0, 84.0)), stats.assets)
    }

    @Test
    fun cacheExpiresAtSixtySecondsAndInvalidatesAfterCommittedWritesWithoutCollectors() = runBlocking {
        var clock = 0L
        val cache = StatisticsCache(db.invalidationTracker) { clock }
        val repository = RoomStatisticsRepository(db, cache)
        val query = query()
        val initial = repository.read(query)
        clock = 59_999L
        assertTrue(initial === repository.read(query))
        clock = 60_000L
        assertTrue(initial !== repository.read(query))
        val revision = cache.revisions.value
        db.billDao().insert(bill)
        withTimeout(5_000L) { cache.revisions.first { it != revision } }
        assertEquals(10.0, repository.read(query).totalExpense, 0.0)
    }

    @Test
    fun representativeStatisticsRangeUsesBookTimeIndex() {
        val plan = buildList {
            db.openHelper.readableDatabase.query("""
                EXPLAIN QUERY PLAN SELECT parentCategoryId, SUM(amount) FROM bill
                WHERE bookId = 1 AND time >= 0 AND time < 10 AND type = 1 AND excludeFromTotal = 0
                GROUP BY parentCategoryId
            """.trimIndent()).use { cursor ->
                while (cursor.moveToNext()) add(cursor.getString(3))
            }
        }
        assertTrue(plan.toString(), plan.any { "index_bill_bookId_time" in it })
    }

    private suspend fun RoomStatisticsRepository.read(query: StatisticsQuery): StatisticsData =
        observeStatistics(query).first().value()

    private fun query() = StatisticsQuery(bill.bookId, zone.id, TimeRange(start, end))

    private fun midnight(date: String): Long = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun transfer(time: Long) = TransferEntity(bookId = bill.bookId, fromAssetId = bill.assetId,
        toAssetId = hiddenAsset, fromAmount = 5.0, toAmount = 5.0, time = time, createTime = 1L, updateTime = 1L)

    private fun <T> Result<T>.value(): T = when (this) {
        is Result.Success -> value
        is Result.Failure -> error("Repository failed: $error")
    }
}
