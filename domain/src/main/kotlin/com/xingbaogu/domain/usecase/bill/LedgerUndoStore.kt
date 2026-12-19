package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.bill.UndoToken
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.ledgerConflict
import java.util.UUID

/** Share one instance between delete and undo for a ledger session. Tokens are process-local. */
public class LedgerUndoStore(
    private val now: () -> Long = System::currentTimeMillis,
    private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    internal sealed interface Snapshot {
        data class BillEntry(val bill: Bill) : Snapshot
        data class ReimbursementEntry(
            val expenses: List<Bill>,
            val income: Bill,
            val expensesDeleted: Boolean,
            val clearedExpenses: List<Bill> = emptyList(),
        ) : Snapshot
        /** 删除退款入账或已退款的支出：[clearedExpense] 为删单笔退款后回退了累计退款额的原账单。 */
        data class RefundEntry(
            val expense: Bill,
            val refunds: List<Bill>,
            val expenseDeleted: Boolean,
            val clearedExpense: Bill? = null,
        ) : Snapshot
        data class TransferEntry(val transfer: Transfer) : Snapshot
    }

    private data class Pending(
        val token: UndoToken,
        val snapshot: Snapshot,
        val started: Long,
        var restoring: Boolean = false,
    )

    private val pending = mutableMapOf<String, Pending>()

    internal fun record(snapshot: Snapshot): UndoToken = synchronized(pending) {
        pending.values.removeAll { !it.restoring && expired(it) }
        val token = UndoToken(UUID.randomUUID().toString(), now() + WINDOW_MILLIS)
        pending[token.id] = Pending(token, snapshot, monotonicMillis())
        token
    }

    internal fun requireActive(token: UndoToken): Unit = synchronized(pending) {
        val item = pending[token.id]?.takeIf { it.token == token } ?: ledgerConflict()
        if (expired(item)) throw LedgerFailure(AppError.TIMEOUT)
    }

    internal suspend fun restore(token: UndoToken, block: suspend (Snapshot) -> Unit) {
        val entry = synchronized(pending) {
            // An expired token can also have been pruned by a later delete.
            if (pending[token.id] == null && now() >= token.expiresAt) throw LedgerFailure(AppError.TIMEOUT)
            requireActive(token)
            val item = pending.getValue(token.id)
            if (item.restoring) ledgerConflict()
            item.restoring = true
            item
        }
        var committed = false
        try {
            block(entry.snapshot)
            committed = true
        } finally {
            synchronized(pending) {
                if (committed || expired(entry)) pending.remove(token.id) else entry.restoring = false
            }
        }
    }

    private fun expired(item: Pending): Boolean = monotonicMillis() - item.started >= WINDOW_MILLIS

    private companion object {
        const val WINDOW_MILLIS = 3_000L
    }
}
