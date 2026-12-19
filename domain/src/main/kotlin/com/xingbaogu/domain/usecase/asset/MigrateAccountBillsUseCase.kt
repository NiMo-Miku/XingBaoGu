package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.bill.validateReferences
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict

/** 一次账户迁移改挂了多少账单与转账。 */
public data class AccountMigrationReport(
    public val bills: Int,
    public val transfers: Int,
)

/**
 * 把 [fromAssetId] 名下的账单与转账整体改挂到同一账本的 [toAssetId]，并在同一事务内把余额影响一并搬过去。
 * 账户本身不删除、不改名；计息账户与目标账户之间存在转账时拒绝迁移。
 */
public class MigrateAccountBillsUseCase(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(fromAssetId: Long, toAssetId: Long): Result<AccountMigrationReport> =
        dispatchers.ledgerCall {
            require(fromAssetId > 0 && toAssetId > 0 && fromAssetId != toAssetId)
            ledger.inTransaction { migrate(fromAssetId, toAssetId) }
        }

    private suspend fun LedgerWriteScope.migrate(fromAssetId: Long, toAssetId: Long): AccountMigrationReport {
        val from = findAsset(fromAssetId) ?: ledgerConflict()
        val to = findAsset(toAssetId) ?: ledgerConflict()
        if (from.bookId != to.bookId || to.hide) throw LedgerFailure(AppError.VALIDATION)
        // 收益记录与基金绑定仍挂在原账户上，迁移账单会让两者对不上，先让用户关闭收益同步。
        if (from.isInterestBearing || findIncomeBinding(from.id) != null) throw LedgerFailure(AppError.CONFLICT)
        val bills = listBillsByAsset(from.id)
        // 借贷与还款账单记着借贷记录上的账户，改挂后会对不上，先让用户在借贷页处理。
        if (isDebtLinkedBill(bills.map { it.id })) throw LedgerFailure(AppError.CONFLICT)
        val transfers = listTransfersByAsset(from.id)
        // 两账户之间已有的转账改挂后会变成自己转自己，直接拒绝而不是悄悄丢掉。
        if (transfers.any { it.fromAssetId in setOf(from.id, to.id) && it.toAssetId in setOf(from.id, to.id) }) {
            throw LedgerFailure(AppError.CONFLICT)
        }
        val timestamp = now()
        for (bill in bills) {
            val parts = bill.paymentParts.ifEmpty { mapOf(bill.assetId to bill.amount) }
            val renamed = linkedMapOf<Long, Double>()
            for ((id, amount) in parts) {
                val target = if (id == from.id) to.id else id
                renamed[target] = (renamed[target] ?: 0.0) + amount
            }
            val updated = bill.copy(
                assetId = if (bill.assetId == from.id) to.id else bill.assetId,
                paymentParts = if (bill.paymentParts.isEmpty()) emptyMap() else renamed,
                reimbursementAssetId = if (bill.reimbursementAssetId == from.id) to.id else bill.reimbursementAssetId,
                updateTime = timestamp,
            )
            validateReferences(updated, bill)
            updateBill(updated)
            val moved = parts[from.id] ?: 0.0
            if (moved > 0.0) moveBalance(from.id, to.id, bill.type == BillType.EXPENSE, moved, timestamp)
        }
        for (transfer in transfers) {
            val outbound = transfer.fromAssetId == from.id
            val updated = if (outbound) transfer.copy(fromAssetId = to.id, updateTime = timestamp)
            else transfer.copy(toAssetId = to.id, updateTime = timestamp)
            validateReferences(updated, transfer)
            updateTransfer(updated)
            if (outbound) {
                val amount = transfer.fromAmount + transfer.serviceCharge
                adjustBalance(from.id, amount, timestamp)
                adjustBalance(to.id, -amount, timestamp)
            } else {
                adjustBalance(from.id, -transfer.toAmount, timestamp)
                adjustBalance(to.id, transfer.toAmount, timestamp)
            }
        }
        return AccountMigrationReport(bills.size, transfers.size)
    }

    /** 支出原本从原账户扣、收入加到原账户；迁移时先抹平原账户再记到目标账户。 */
    private suspend fun LedgerWriteScope.moveBalance(
        fromId: Long, toId: Long, expense: Boolean, amount: Double, timestamp: Long,
    ) {
        val sign = if (expense) -1.0 else 1.0
        adjustBalance(fromId, -sign * amount, timestamp)
        adjustBalance(toId, sign * amount, timestamp)
    }
}
