package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.statistics.CalendarMonth
import com.xingbaogu.core.model.statistics.LedgerSummary
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsQuery
import com.xingbaogu.core.model.statistics.StatisticsSetting
import kotlinx.coroutines.flow.Flow

/** Aggregates at the data source. Transfers and entries excluded from totals do not count as income or expense. */
public interface StatisticsRepository {
    public fun observeStatistics(query: StatisticsQuery): Flow<Result<StatisticsData>>

    /** 全账本累计的已记账笔数与首笔账单时间（「我的」页统计）。 */
    public fun observeLedgerSummary(bookId: Long): Flow<Result<LedgerSummary>>

    /** Returns every date in the ISO month, including zero totals and an independent entry-presence flag. */
    public fun observeCalendarMonth(bookId: Long, month: String, zoneId: String): Flow<Result<CalendarMonth>>

    public fun observeSettings(): Flow<Result<StatisticsSetting>>
    public suspend fun saveSettings(settings: StatisticsSetting): Result<Unit>
}
