package com.xingbaogu.core.database.repository

import androidx.room.invalidationTrackerFlow
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.mapper.toEntity
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.Budget
import com.xingbaogu.core.model.statistics.BudgetProgress
import com.xingbaogu.domain.repository.BudgetRepository
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class RoomBudgetRepository(private val db: XingbaoguDatabase) : BudgetRepository {
    private val budgets = db.budgetDao()

    override fun observeProgress(bookId: Long, month: String, zoneId: String): Flow<Result<List<BudgetProgress>>> =
        db.invalidationTrackerFlow("budget", "bill").map {
            val yearMonth = YearMonth.parse(month)
            val zone = ZoneId.of(zoneId)
            val start = yearMonth.atDay(1).startMillis(zone)
            val end = yearMonth.plusMonths(1).atDay(1).startMillis(zone)
            val progress = budgets.monthUsage(bookId, month, start, end).map { row ->
                val budget = row.budget.toModel()
                BudgetProgress(budget, row.used, budget.amount - row.used, row.used > budget.amount)
            }
            Result.Success(progress)
        }.distinctUntilChanged()

    override suspend fun save(budget: Budget): Result<Long> {
        val row = budget.toEntity()
        if (row.id == 0L) return Result.Success(budgets.insert(row))
        return if (budgets.update(row) == 1) Result.Success(row.id) else Result.Failure(AppError.CONFLICT)
    }

    override suspend fun delete(id: Long): Result<Unit> {
        if (id <= 0) return Result.Failure(AppError.VALIDATION)
        budgets.deleteById(id)
        return Result.Success(Unit)
    }
}
