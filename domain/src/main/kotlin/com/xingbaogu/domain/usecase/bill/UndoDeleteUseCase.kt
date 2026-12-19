package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.UndoToken
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict

public class UndoDeleteUseCase(
    private val ledger: LedgerWriteRepository,
    private val undo: LedgerUndoStore,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(token: UndoToken): Result<Unit> = dispatchers.ledgerCall {
        undo.restore(token) { snapshot ->
            ledger.inTransaction {
                undo.requireActive(token)
                when (snapshot) {
                    is LedgerUndoStore.Snapshot.BillEntry -> {
                        val (bill) = snapshot
                        if (findBill(bill.id) != null) ledgerConflict()
                        validateReferences(bill, restore = true)
                        insertBill(bill)
                        applyBalance(bill, now())
                    }
                    is LedgerUndoStore.Snapshot.ReimbursementEntry -> {
                        val timestamp = now()
                        if (findBill(snapshot.income.id) != null) ledgerConflict()
                        validateReferences(snapshot.income, restore = true)
                        if (snapshot.expensesDeleted) {
                            snapshot.expenses.forEach { expense ->
                                if (findBill(expense.id) != null) ledgerConflict()
                                validateReferences(expense, restore = true)
                            }
                            validateReimbursementLink(snapshot.expenses.single(), snapshot.income)
                            insertBill(snapshot.income)
                            applyBalance(snapshot.income, timestamp)
                            snapshot.expenses.forEach { expense ->
                                insertBill(expense)
                                applyBalance(expense, timestamp)
                            }
                        } else {
                            val expense = snapshot.expenses.single()
                            val cleared = snapshot.clearedExpenses.single()
                            if (findBill(expense.id) != cleared) ledgerConflict()
                            validateReferences(expense, previous = cleared, restore = true)
                            validateReimbursementLink(expense, snapshot.income)
                            updateBill(expense)
                            insertBill(snapshot.income)
                            applyBalance(snapshot.income, timestamp)
                        }
                    }
                    is LedgerUndoStore.Snapshot.RefundEntry -> {
                        val timestamp = now()
                        if (snapshot.expenseDeleted) {
                            if (findBill(snapshot.expense.id) != null) ledgerConflict()
                            snapshot.refunds.forEach {
                                if (findBill(it.id) != null) ledgerConflict()
                                validateReferences(it, restore = true)
                            }
                            snapshot.refunds.forEach { insertBill(it); applyBalance(it, timestamp) }
                            validateReferences(snapshot.expense, restore = true)
                            insertBill(snapshot.expense)
                            applyBalance(snapshot.expense, timestamp)
                        } else {
                            val expense = snapshot.expense
                            if (findBill(expense.id) != snapshot.clearedExpense) ledgerConflict()
                            val income = snapshot.refunds.single()
                            if (findBill(income.id) != null) ledgerConflict()
                            validateReferences(income, restore = true)
                            updateBill(expense)
                            insertBill(income)
                            applyBalance(income, timestamp)
                        }
                    }
                    is LedgerUndoStore.Snapshot.TransferEntry -> {
                        val (transfer) = snapshot
                        if (findTransfer(transfer.id) != null) ledgerConflict()
                        validateReferences(transfer, restore = true)
                        insertTransfer(transfer)
                        applyBalance(transfer, now())
                    }
                }
            }
        }
    }
}
