package com.xingbaogu.domain.prediction

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Budget
import com.xingbaogu.core.model.statistics.BudgetProgress
import com.xingbaogu.domain.repository.BudgetRepository
import com.xingbaogu.domain.usecase.statistics.ManageBudgetUseCase
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class BudgetForecasterTest {
    private val budget = Budget(bookId = 1, type = 1, amount = 3_000.0, month = "2026-04", updateTime = 1L)

    @Test
    fun `mid-month at exactly the expected pace does not exceed the budget`() {
        val forecast = BudgetForecaster.forecast(budget.amount, 1_500.0, LocalDate.of(2026, 4, 15))
        assertEquals(100.0, forecast.dailyAvg)
        assertEquals(3_000.0, forecast.projectedTotal)
        assertEquals(0.0, forecast.projectedExceed)
        assertFalse(forecast.willExceed)
    }

    @Test
    fun `monthly projection consumes eligible spending from budget progress`() {
        val progress = BudgetProgress(budget, used = 2_000.0, remaining = 1_000.0, isOverspent = false)
        val forecast = BudgetForecaster.forecast(progress, LocalDate.of(2026, 4, 15))
        assertEquals(2_000.0, forecast.spent)
        assertEquals(1_000.0, forecast.remaining)
        assertEquals(4_000.0, forecast.projectedTotal)
        assertEquals(1_000.0, forecast.projectedExceed)
        assertTrue(forecast.willExceed)
    }

    @Test
    fun `month length honors the leap day and month-end totals are already final`() {
        val leap = BudgetForecaster.forecast(500.0, 290.0, LocalDate.of(2024, 2, 29))
        assertEquals(29, leap.daysInMonth)
        assertEquals(29, leap.dayOfMonth)
        assertEquals(290.0, leap.projectedTotal)
        val firstDay = BudgetForecaster.forecast(0.0, 0.0, LocalDate.of(2025, 2, 1))
        assertEquals(28, firstDay.daysInMonth)
        assertEquals(0.0, firstDay.dailyAvg)
    }

    @Test
    fun `forecasts require valid amounts and matching period`() {
        val now = LocalDate.of(2024, 2, 3)
        assertThrows(IllegalArgumentException::class.java) { BudgetForecaster.forecast(Double.NaN, 0.0, now) }
        assertThrows(IllegalArgumentException::class.java) { BudgetForecaster.forecast(-1.0, 0.0, now) }
        assertThrows(IllegalArgumentException::class.java) { BudgetForecaster.forecast(0.0, Double.POSITIVE_INFINITY, now) }
        val progress = BudgetProgress(budget, 0.0, budget.amount, false)
        assertThrows(IllegalArgumentException::class.java) { BudgetForecaster.forecast(progress, now) }
    }

    @Test
    fun `budget save and progress preserve port results`() = runTest {
        val progress = BudgetProgress(budget.copy(id = 3L), 3_500.0, -500.0, true)
        val repository = object : BudgetRepositoryStub() {
            override suspend fun save(budget: Budget): Result<Long> {
                assertEquals(this@BudgetForecasterTest.budget, budget)
                return Result.Success(3L)
            }
            override fun observeProgress(bookId: Long, month: String, zoneId: String): Flow<Result<List<BudgetProgress>>> {
                assertEquals(Triple(1L, budget.month, "UTC"), Triple(bookId, month, zoneId))
                return flowOf(Result.Success(emptyList()), Result.Success(listOf(progress)))
            }
        }
        val useCase = ManageBudgetUseCase(repository, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        assertEquals(Result.Success(3L), useCase.save(budget))
        assertEquals(listOf(Result.Success(emptyList()), Result.Success(listOf(progress))),
            useCase.observeProgress(1, budget.month, "UTC").toList())
    }

    @Test
    fun `budget validation and storage failures are observable`() = runTest {
        val repository = object : BudgetRepositoryStub() {
            override suspend fun save(budget: Budget): Result<Long> = when (budget.type) {
                2 -> Result.Failure(AppError.CONFLICT)
                else -> throw IOException()
            }
        }
        val useCase = ManageBudgetUseCase(repository)
        val invalid = Result.Failure(AppError.VALIDATION)
        for (entry in listOf(budget.copy(id = -1), budget.copy(bookId = 0), budget.copy(amount = -1.0),
            budget.copy(month = "April"), budget.copy(categoryId = 3L), budget.copy(type = 2),
            budget.copy(type = 2, categoryId = 0L), budget.copy(type = 3))) {
            assertEquals(invalid, useCase.save(entry))
        }
        assertEquals(invalid, useCase.observeProgress(0, budget.month, "UTC").first())
        assertEquals(Result.Failure(AppError.STORAGE), useCase.save(budget))
        assertEquals(Result.Failure(AppError.CONFLICT), useCase.save(budget.copy(type = 2, categoryId = 3)))
    }
}

private abstract class BudgetRepositoryStub : BudgetRepository {
    override suspend fun save(budget: Budget): Result<Long> = error("Unexpected budget write")
    override fun observeProgress(bookId: Long, month: String, zoneId: String): Flow<Result<List<BudgetProgress>>> =
        error("Unexpected budget progress query")
    override suspend fun delete(id: Long): Result<Unit> = error("Unexpected budget delete")
}
