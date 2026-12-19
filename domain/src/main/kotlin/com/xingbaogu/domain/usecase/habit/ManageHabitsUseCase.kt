package com.xingbaogu.domain.usecase.habit

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.habit.HabitEntry
import com.xingbaogu.domain.repository.HabitRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerFlow
import com.xingbaogu.domain.usecase.requireValue
import kotlinx.coroutines.flow.Flow

public class ManageHabitsUseCase(
    private val habits: HabitRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public fun observe(): Flow<Result<List<HabitEntry>>> = dispatchers.ledgerFlow(habits::observeHabits)

    public suspend fun delete(entry: HabitEntry): Result<Unit> = dispatchers.ledgerCall {
        when (entry) {
            is HabitEntry.CategoryAccount -> habits.deleteCategoryHabit(entry.habit.categoryId, entry.habit.assetId)
            is HabitEntry.Transfer -> habits.deleteTransferHabit(entry.habit.fromAssetId, entry.habit.toAssetId)
        }.requireValue()
    }
}
