package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Budget
import com.xingbaogu.core.model.statistics.BudgetProgress
import kotlinx.coroutines.flow.Flow

public interface BudgetRepository {
    /** Computes budget usage with the independent exclude-from-budget flag. */
    public fun observeProgress(bookId: Long, month: String, zoneId: String): Flow<Result<List<BudgetProgress>>>

    public suspend fun save(budget: Budget): Result<Long>
    public suspend fun delete(id: Long): Result<Unit>
}
