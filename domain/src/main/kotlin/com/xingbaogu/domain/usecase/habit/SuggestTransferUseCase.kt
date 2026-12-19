package com.xingbaogu.domain.usecase.habit

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.habit.HabitSuggestion
import com.xingbaogu.core.model.habit.TransferHabit
import com.xingbaogu.domain.repository.AssetRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.HabitRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue

public class SuggestTransferUseCase(
    private val habits: HabitRepository,
    private val assets: AssetRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** A selected source is preserved. Set [userSelectedToAsset] when the user explicitly cleared the target. */
    public suspend operator fun invoke(
        fromAssetId: Long?,
        bookId: Long,
        manualToAssetId: Long? = null,
        isNew: Boolean = true,
        userSelectedToAsset: Boolean = manualToAssetId != null,
    ): Result<HabitSuggestion?> = dispatchers.ledgerCall {
        if (!isNew || manualToAssetId != null || userSelectedToAsset) return@ledgerCall null
        require(bookId > 0)
        if (!config.get().requireValue().enableHabitMemory) return@ledgerCall null
        val available = assets.listAssets(bookId).requireValue()
            .filter { it.bookId == bookId && !it.hide }.mapTo(hashSetOf()) { it.id }
        if (available.size < 2 || (fromAssetId != null && fromAssetId !in available)) return@ledgerCall null
        val candidates = habits.listTransferHabits(fromAssetId).requireValue().filter {
            it.fromAssetId != it.toAssetId && it.fromAssetId in available && it.toAssetId in available &&
                (fromAssetId == null || it.fromAssetId == fromAssetId)
        }
        val (habit, hint) = recommendHabit(
            candidates, now(), TransferHabit::useCount, TransferHabit::lastUsedAt,
            compareBy(TransferHabit::fromAssetId, TransferHabit::toAssetId),
        ) ?: return@ledgerCall null
        HabitSuggestion.Transfer(habit.fromAssetId, habit.toAssetId, habit.useCount, habit.lastUsedAt, hint)
    }
}
