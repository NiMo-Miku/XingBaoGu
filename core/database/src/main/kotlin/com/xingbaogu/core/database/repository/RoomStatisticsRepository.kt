package com.xingbaogu.core.database.repository

import androidx.room.invalidationTrackerFlow
import androidx.room.withTransaction
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.cache.StatisticsCache
import com.xingbaogu.core.database.dao.CategoryTotal
import com.xingbaogu.core.database.dao.StatisticsBucket
import com.xingbaogu.core.database.dao.bucketTotals
import com.xingbaogu.core.database.mapper.toEntity
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.statistics.AssetStat
import com.xingbaogu.core.model.statistics.CalendarMonth
import com.xingbaogu.core.model.statistics.CategoryStat
import com.xingbaogu.core.model.statistics.DailyTotals
import com.xingbaogu.core.model.statistics.LedgerSummary
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsDimension
import com.xingbaogu.core.model.statistics.StatisticsQuery
import com.xingbaogu.core.model.statistics.StatisticsSetting
import com.xingbaogu.core.model.statistics.TrendPoint
import com.xingbaogu.domain.repository.StatisticsRepository
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters.previousOrSame
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

internal class RoomStatisticsRepository(
    private val db: XingbaoguDatabase,
    cache: StatisticsCache? = null,
) : StatisticsRepository {
    private val statistics = db.statisticsDao()
    private val settings = db.statisticsSettingDao()
    private val cache by lazy { cache ?: StatisticsCache(db.invalidationTracker) }

    override fun observeStatistics(query: StatisticsQuery): Flow<Result<StatisticsData>> = flow {
        emitAll(cache.revisions.map { Result.Success(cache.getOrLoad(query) { loadStatistics(query) }) })
    }.distinctUntilChanged()

    override fun observeLedgerSummary(bookId: Long): Flow<Result<LedgerSummary>> =
        db.invalidationTrackerFlow("bill").map {
            val row = statistics.billSummary(bookId)
            Result.Success(LedgerSummary(billCount = row.billCount, firstBillTime = row.firstBillTime))
        }.distinctUntilChanged()

    override fun observeCalendarMonth(bookId: Long, month: String, zoneId: String): Flow<Result<CalendarMonth>> =
        db.invalidationTrackerFlow("bill", "transfer").map {
            val firstDay = YearMonth.parse(month).atDay(1)
            val zone = ZoneId.of(zoneId)
            val buckets = generateSequence(firstDay) { it.plusDays(1) }
                .take(firstDay.lengthOfMonth())
                .map { day ->
                    StatisticsBucket(day.toString(), day.startMillis(zone), day.plusDays(1).startMillis(zone))
                }.toList()
            val days = statistics.bucketTotals(buckets, bookId, includeHiddenAssets = true, includeTransfers = true)
                .map { DailyTotals(it.date, it.expense, it.income, it.hasEntries) }
            Result.Success(CalendarMonth(bookId, month, zoneId, days))
        }.distinctUntilChanged()

    override fun observeSettings(): Flow<Result<StatisticsSetting>> = settings.observe().map { row ->
        Result.Success(row?.toModel() ?: StatisticsSetting(updateTime = 0L))
    }.distinctUntilChanged()

    override suspend fun saveSettings(settings: StatisticsSetting): Result<Unit> {
        if (settings.id != 1L || settings.defaultRange !in 1..3 || settings.startDayOfMonth !in 1..31) {
            return Result.Failure(AppError.VALIDATION)
        }
        this.settings.save(settings.toEntity())
        return Result.Success(Unit)
    }

    private suspend fun loadStatistics(query: StatisticsQuery): StatisticsData {
        val plan = trendPlan(query.range, ZoneId.of(query.zoneId))
        val (start, end) = query.range
        val (bookId, _, _, dimension, includeHidden, parentId) = query
        // All projections (including the current account balances) share one Room snapshot.
        return db.withTransaction {
            val totals = statistics.billTotals(bookId, start, end, includeHidden, parentId)
            val categories = if (dimension == StatisticsDimension.ASSET) emptyList() else {
                val type = if (dimension == StatisticsDimension.EXPENSE) BillType.EXPENSE.code else BillType.INCOME.code
                val rows = if (parentId == null) {
                    statistics.parentCategoryTotals(bookId, start, end, type, includeHidden)
                } else {
                    statistics.childCategoryTotals(bookId, start, end, type, includeHidden, parentId)
                }
                categorySlices(rows)
            }
            val trend = statistics.bucketTotals(plan.buckets, bookId, includeHidden, parentId)
                .map { TrendPoint(it.date, it.expense, it.income) }
            StatisticsData(
                totalExpense = totals.expense,
                totalIncome = totals.income,
                balance = totals.income - totals.expense,
                dailyAverage = if (plan.dayCount == 0L) 0.0 else totals.expense / plan.dayCount,
                categories = categories,
                assets = if (dimension == StatisticsDimension.ASSET) assetStats(query) else emptyList(),
                trend = trend,
            )
        }
    }

    private suspend fun assetStats(query: StatisticsQuery): List<AssetStat> {
        val bookId = query.bookId
        val includeHidden = query.includeHiddenAssets
        val (start, end) = query.range
        val accounts = db.assetDao().list(bookId, includeHidden).associateBy { it.id }
        val later = statistics.assetFlowsFrom(bookId, end, includeHidden).associateBy { it.assetId }
        // Account balances reflect all movements, including transfers, fees and bills excluded from totals.
        return statistics.assetFlows(bookId, start, end, includeHidden).map { period ->
            val account = accounts.getValue(period.assetId)
            val after = later.getValue(period.assetId)
            val closing = account.balance - after.inflow + after.outflow
            val opening = closing - period.inflow + period.outflow
            AssetStat(account.id, account.name, opening, period.inflow, period.outflow, closing)
        }
    }
}

private data class TrendPlan(val dayCount: Long, val buckets: List<StatisticsBucket>)

private fun trendPlan(range: TimeRange, zone: ZoneId): TrendPlan {
    val (start, end) = range
    if (start == end) return TrendPlan(0L, emptyList())
    val firstDay = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    val lastDay = Instant.ofEpochMilli(end - 1).atZone(zone).toLocalDate()
    val dayCount = ChronoUnit.DAYS.between(firstDay, lastDay) + 1
    val unit = when {
        dayCount <= 60 -> ChronoUnit.DAYS
        dayCount <= 365 -> ChronoUnit.WEEKS
        else -> ChronoUnit.MONTHS
    }
    val firstBucket = when (unit) {
        ChronoUnit.WEEKS -> firstDay.with(previousOrSame(DayOfWeek.MONDAY))
        ChronoUnit.MONTHS -> firstDay.withDayOfMonth(1)
        else -> firstDay
    }
    val buckets = generateSequence(firstBucket) { it.plus(1, unit) }
        .takeWhile { it <= lastDay }
        .map { date ->
            StatisticsBucket(
                date.toString(),
                maxOf(start, date.startMillis(zone)),
                minOf(end, date.plus(1, unit).startMillis(zone)),
            )
        }.toList()
    return TrendPlan(dayCount, buckets)
}

internal fun LocalDate.startMillis(zone: ZoneId): Long = atStartOfDay(zone).toInstant().toEpochMilli()

private fun categorySlices(rows: List<CategoryTotal>): List<CategoryStat> {
    val total = rows.sumOf { it.total }
    if (total == 0.0) return emptyList()
    val slices = rows.map { row ->
        CategoryStat(row.categoryId, row.name, row.total, Math.toIntExact(row.count), row.total / total * 100)
    }
    val (visible, small) = slices.partition { it.percentage >= 3.0 }
    if (small.isEmpty()) return visible
    val otherTotal = small.sumOf { it.total }
    return visible + CategoryStat(
        categoryId = null,
        name = "其他",
        total = otherTotal,
        count = Math.toIntExact(small.sumOf { it.count.toLong() }),
        percentage = otherTotal / total * 100,
    )
}
