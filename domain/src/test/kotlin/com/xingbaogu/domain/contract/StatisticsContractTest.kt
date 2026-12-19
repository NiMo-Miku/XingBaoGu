package com.xingbaogu.domain.contract

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.statistics.CalendarMonth
import com.xingbaogu.core.model.statistics.LedgerSummary
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsDimension
import com.xingbaogu.core.model.statistics.StatisticsQuery
import com.xingbaogu.core.model.statistics.StatisticsSetting
import com.xingbaogu.core.model.statistics.TrendPoint
import com.xingbaogu.domain.repository.StatisticsRepository
import com.xingbaogu.domain.usecase.statistics.GetStatisticsUseCase
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class StatisticsContractTest {
    private val query = StatisticsQuery(3, "Asia/Shanghai", TimeRange(12L, 34L), StatisticsDimension.INCOME,
        includeHiddenAssets = true, parentCategoryId = 4)
    private val empty = StatisticsData(0.0, 0.0, 0.0, 0.0)

    @Test
    fun `the exact query is forwarded and updates from the SQL port reach the caller`() = runTest {
        val totals = StatisticsData(11.0, 20.0, 9.0, 5.5, trend = listOf(TrendPoint("2026-11-01", 11.0, 20.0)))
        val repo = object : StatisticsRepositoryStub() {
            override fun observeStatistics(query: StatisticsQuery): Flow<Result<StatisticsData>> {
                assertEquals(this@StatisticsContractTest.query, query)
                return flowOf(Result.Success(empty), Result.Success(totals), Result.Failure(AppError.CONFLICT))
            }
        }
        val useCase = GetStatisticsUseCase(repo, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        assertEquals(listOf(Result.Success(empty), Result.Success(totals), Result.Failure(AppError.CONFLICT)),
            useCase(query).toList())
    }

    @Test
    fun `empty ranges are legal and reversed ranges and invalid IDs are rejected before SQL`() = runTest {
        val repo = object : StatisticsRepositoryStub() {
            override fun observeStatistics(query: StatisticsQuery): Flow<Result<StatisticsData>> {
                assertEquals(TimeRange(12L, 12L), query.range)
                return flowOf(Result.Success(empty))
            }
        }
        val useCase = GetStatisticsUseCase(repo)
        for (invalid in listOf(query.copy(bookId = 0), query.copy(parentCategoryId = -1),
            query.copy(range = TimeRange(34L, 12L)), query.copy(zoneId = "wrong/zone"))) {
            assertEquals(Result.Failure(AppError.VALIDATION), useCase(invalid).first())
        }
        assertEquals(Result.Success(empty), useCase(query.copy(range = TimeRange(12L, 12L), parentCategoryId = null)).first())
    }

    @Test
    fun `exceptions while opening or collecting the source become storage failures`() = runTest {
        val opening = object : StatisticsRepositoryStub() {
            override fun observeStatistics(query: StatisticsQuery): Flow<Result<StatisticsData>> = throw IOException()
        }
        val collecting = object : StatisticsRepositoryStub() {
            override fun observeStatistics(query: StatisticsQuery): Flow<Result<StatisticsData>> = flow {
                emit(Result.Success(empty))
                throw IOException()
            }
        }
        assertEquals(Result.Failure(AppError.STORAGE), GetStatisticsUseCase(opening)(query).first())
        assertEquals(listOf(Result.Success(empty), Result.Failure(AppError.STORAGE)),
            GetStatisticsUseCase(collecting)(query).toList())
    }

    @Test
    fun `cancellation and fatal failures propagate`() = runTest {
        for (expected in listOf(CancellationException("cancel"), AssertionError("fatal"))) {
            val repo = object : StatisticsRepositoryStub() {
                override fun observeStatistics(query: StatisticsQuery): Flow<Result<StatisticsData>> = flow { throw expected }
            }
            val thrown = runCatching { GetStatisticsUseCase(repo)(query).toList() }.exceptionOrNull()
            assertEquals(expected.javaClass, thrown?.javaClass)
            assertEquals(expected.message, thrown?.message)
        }
    }
}

internal abstract class StatisticsRepositoryStub : StatisticsRepository {
    override fun observeStatistics(query: StatisticsQuery): Flow<Result<StatisticsData>> = error("Unexpected statistics query")
    override fun observeLedgerSummary(bookId: Long): Flow<Result<LedgerSummary>> = error("Unexpected ledger summary query")
    override fun observeCalendarMonth(bookId: Long, month: String, zoneId: String): Flow<Result<CalendarMonth>> =
        error("Unexpected calendar query")
    override fun observeSettings(): Flow<Result<StatisticsSetting>> = error("Unexpected settings query")
    override suspend fun saveSettings(settings: StatisticsSetting): Result<Unit> = error("Unexpected settings write")
}
