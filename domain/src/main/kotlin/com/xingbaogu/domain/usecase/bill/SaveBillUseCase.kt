package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.habit.CategoryAccountHabit
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.usecase.habit.HabitScorer
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict
import com.xingbaogu.domain.usecase.requireValue

public class SaveBillUseCase(
    private val ledger: LedgerWriteRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(draft: BillDraft): Result<Long> = dispatchers.ledgerCall {
        require(draft.id >= 0 && draft.amount > 0)
        require(draft.currencyRate?.let { it > 0 } != false)
        ledger.inTransaction {
            val previous = if (draft.id == 0L) null else findBill(draft.id) ?: ledgerConflict()
            if (previous != null && (previous.reimbursed || previous.reimbursementBillId != null ||
                    findReimbursementExpenses(previous.id).isNotEmpty())
            ) ledgerConflict()
            require(previous == null || !isDebtLinkedBill(listOf(previous.id))) { "该账单关联借贷记录，请从借贷页操作" }
            val timestamp = now()
            val bill = draft.toRecord(timestamp, previous)
            // 退款关联的两侧不能改动金额；退款入账还不能换账户。备注、时间等仍可就地修改。
            if (previous != null) {
                if ((previous.refundAmount ?: 0.0) > 0.0) require(bill.amount >= previous.refundAmount!!) { "退款后的金额不能低于已退款金额" }
                if (previous.refundSourceBillId != null) {
                    require(bill.amount == previous.amount && bill.assetId == previous.assetId && bill.type == previous.type) {
                        "退款入账账单不能修改金额或账户，请删除后重新退款"
                    }
                }
            }
            validateReferences(bill, previous)
            val id = if (previous == null) insertBill(bill) else {
                updateBill(bill)
                applyBalance(previous, timestamp, reverse = true)
                previous.id
            }
            applyBalance(bill, timestamp)
            if (previous == null && config.get().requireValue().enableHabitMemory) {
                bill.childCategoryId?.let { childId ->
                    val count = (findCategoryHabit(childId, bill.assetId)?.useCount ?: 0).nextHabitCount()
                    upsertCategoryHabit(CategoryAccountHabit(
                        childId, bill.assetId, count, timestamp,
                        HabitScorer.score(count, timestamp, timestamp), timestamp,
                    ))
                }
            }
            id
        }
    }
}

private fun BillDraft.toRecord(now: Long, previous: Bill?): Bill = Bill(
    id = id, bookId = bookId, type = type, amount = amount, assetId = assetId, paymentParts = paymentParts,
    parentCategoryId = parentCategoryId, childCategoryId = childCategoryId, time = time,
    remark = remark, tagIds = tagIds.distinct(), imagePath = imagePath, currencyInfo = currencyInfo,
    currencyAmount = currencyAmount, currencyRate = currencyRate, excludeFromBudget = excludeFromBudget,
    excludeFromTotal = excludeFromTotal, reimbursable = type == BillType.EXPENSE && reimbursable,
    reimbursed = previous?.reimbursed ?: false,
    reimbursementAmount = previous?.reimbursementAmount,
    reimbursementAssetId = previous?.reimbursementAssetId,
    reimbursementBillId = previous?.reimbursementBillId,
    reimbursedAt = previous?.reimbursedAt,
    refundAmount = previous?.refundAmount, refundSourceBillId = previous?.refundSourceBillId,
    poiAddress = poiAddress, createTime = previous?.createTime ?: now,
    updateTime = now, legacyBillId = previous?.legacyBillId,
)

internal fun Int.nextHabitCount(): Int = if (this == Int.MAX_VALUE) this else this + 1
