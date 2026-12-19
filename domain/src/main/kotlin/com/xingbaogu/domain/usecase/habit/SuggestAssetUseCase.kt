package com.xingbaogu.domain.usecase.habit

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.habit.CategoryAccountHabit
import com.xingbaogu.core.model.habit.HabitSuggestion
import com.xingbaogu.domain.repository.AssetRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.HabitRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue

public class SuggestAssetUseCase(
    private val habits: HabitRepository,
    private val assets: AssetRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Set [isNew] to false for edits, and [userSelectedAsset] when the user explicitly cleared the account. */
    public suspend operator fun invoke(
        childCategoryId: Long,
        bookId: Long,
        manualAssetId: Long? = null,
        isNew: Boolean = true,
        userSelectedAsset: Boolean = manualAssetId != null,
    ): Result<HabitSuggestion?> = dispatchers.ledgerCall {
        if (!isNew || manualAssetId != null || userSelectedAsset) return@ledgerCall null
        require(childCategoryId > 0 && bookId > 0)
        if (!config.get().requireValue().enableHabitMemory) return@ledgerCall null
        val available = assets.listAssets(bookId).requireValue()
            .filter { it.bookId == bookId && !it.hide }.mapTo(hashSetOf()) { it.id }
        val candidates = habits.listCategoryHabits(childCategoryId).requireValue()
            .filter { it.categoryId == childCategoryId && it.assetId in available }
        val (habit, hint) = recommendHabit(
            candidates, now(), CategoryAccountHabit::useCount, CategoryAccountHabit::lastUsedAt,
            compareBy { it.assetId },
        ) ?: return@ledgerCall null
        HabitSuggestion.CategoryAccount(habit.assetId, habit.useCount, habit.lastUsedAt, hint)
    }
}
