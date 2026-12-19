package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.bill.TransferDraft
import com.xingbaogu.core.model.habit.TransferHabit
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.usecase.habit.HabitScorer
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict
import com.xingbaogu.domain.usecase.requireValue

public class SaveTransferUseCase(
    private val ledger: LedgerWriteRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(draft: TransferDraft): Result<Long> = dispatchers.ledgerCall {
        require(draft.id >= 0 && draft.fromAssetId != draft.toAssetId)
        require(draft.fromAmount > 0 && draft.toAmount > 0 && draft.serviceCharge >= 0)
        ledger.inTransaction {
            val previous = if (draft.id == 0L) null else findTransfer(draft.id) ?: ledgerConflict()
            val timestamp = now()
            val transfer = draft.toRecord(timestamp, previous)
            validateReferences(transfer, previous)
            val id = if (previous == null) insertTransfer(transfer) else {
                updateTransfer(transfer)
                applyBalance(previous, timestamp, reverse = true)
                previous.id
            }
            applyBalance(transfer, timestamp)
            if (previous == null && config.get().requireValue().enableHabitMemory) {
                val count = (findTransferHabit(transfer.fromAssetId, transfer.toAssetId)?.useCount ?: 0).nextHabitCount()
                upsertTransferHabit(TransferHabit(
                    transfer.fromAssetId, transfer.toAssetId, count, timestamp,
                    HabitScorer.score(count, timestamp, timestamp), timestamp,
                ))
            }
            id
        }
    }
}

private fun TransferDraft.toRecord(now: Long, previous: Transfer?): Transfer = Transfer(
    id = id, bookId = bookId, fromAssetId = fromAssetId, toAssetId = toAssetId,
    fromAmount = fromAmount, toAmount = toAmount, serviceCharge = serviceCharge,
    time = time, remark = remark, tagIds = tagIds.distinct(), createTime = previous?.createTime ?: now,
    updateTime = now,
)
