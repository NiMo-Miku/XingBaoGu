package com.xingbaogu.domain.contract

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.statistics.CalendarMonth
import com.xingbaogu.core.model.statistics.DailyTotals
import com.xingbaogu.domain.usecase.statistics.GetCalendarMonthUseCase
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class CalendarContractTest {
    @Test
    fun `leap day and zero amounts without or with entries are distinct in the observed month`() = runTest {
        val month = YearMonth.of(2024, 2)
        val days = (1..month.lengthOfMonth()).map { DailyTotals(month.atDay(it).toString()) }
        val empty = CalendarMonth(8L, month.toString(), "America/New_York", days)
        val updated = empty.copy(days = days.dropLast(1) + days.last().copy(hasEntries = true))
        val repository = object : StatisticsRepositoryStub() {
            override fun observeCalendarMonth(bookId: Long, month: String, zoneId: String): Flow<Result<CalendarMonth>> {
                assertEquals(empty.bookId, bookId)
                assertEquals(empty.month, month)
                assertEquals(empty.zoneId, zoneId)
                return flowOf(Result.Success(empty), Result.Success(updated))
            }
        }
        val useCase = GetCalendarMonthUseCase(repository)
        assertEquals(listOf(Result.Success(empty), Result.Success(updated)),
            useCase(empty.bookId, empty.month, empty.zoneId).toList())
    }

    @Test
    fun `invalid calendar arguments never open a repository stream`() = runTest {
        val useCase = GetCalendarMonthUseCase(object : StatisticsRepositoryStub() {})
        val expected = Result.Failure(AppError.VALIDATION)
        assertEquals(expected, useCase(0, "2026-12", "UTC").first())
        assertEquals(expected, useCase(1, "2026-13", "UTC").first())
        assertEquals(expected, useCase(1, "-0001-12", "UTC+99").first())
        assertEquals(expected, useCase(1, "2026-12", "Mars/Olympus").first())
    }
}
