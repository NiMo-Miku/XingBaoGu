package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.habit.CategoryAccountHabit
import com.xingbaogu.core.model.habit.HabitEntry
import com.xingbaogu.core.model.habit.TransferHabit
import kotlinx.coroutines.flow.Flow

/** Stores cross-book history. Ranking by current time and account eligibility belongs to the use case. */
public interface HabitRepository {
    public suspend fun listCategoryHabits(childCategoryId: Long): Result<List<CategoryAccountHabit>>
    public suspend fun listTransferHabits(fromAssetId: Long?): Result<List<TransferHabit>>
    public fun observeHabits(): Flow<Result<List<HabitEntry>>>
    public suspend fun deleteCategoryHabit(categoryId: Long, assetId: Long): Result<Unit>
    public suspend fun deleteTransferHabit(fromAssetId: Long, toAssetId: Long): Result<Unit>
}
