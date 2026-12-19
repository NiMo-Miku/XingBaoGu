package com.xingbaogu.domain.usecase.statistics

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.flatMap
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.core.model.Budget
import com.xingbaogu.core.model.statistics.BudgetProgress
import com.xingbaogu.domain.repository.BudgetRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

public class ManageBudgetUseCase public constructor(
    private val repository: BudgetRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public fun observeProgress(bookId: Long, month: String, zoneId: String): Flow<Result<List<BudgetProgress>>> =
        observeOnIo(dispatchers) {
            require(bookId > 0)
            requireValidMonth(month)
            requireValidZone(zoneId)
            repository.observeProgress(bookId, month, zoneId)
        }

    public suspend fun save(budget: Budget): Result<Long> = withContext(dispatchers.io) {
        resultOf(::statisticsError) {
            require(budget.id >= 0 && budget.bookId > 0 && budget.amount >= 0.0)
            requireValidMonth(budget.month)
            val categoryId = budget.categoryId
            require(when (budget.type) {
                1 -> categoryId == null
                2 -> categoryId != null && categoryId > 0
                else -> false
            }) { "A category budget requires a parent category and a total budget has none" }
            repository.save(budget)
        }.flatMap { it }
    }
}
