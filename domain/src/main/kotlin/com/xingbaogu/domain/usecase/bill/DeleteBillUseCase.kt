package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.bill.UndoToken
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict

public class DeleteBillUseCase(
    private val ledger: LedgerWriteRepository,
    private val undo: LedgerUndoStore,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(id: LedgerEntryId): Result<UndoToken> = dispatchers.ledgerCall {
        require(id.id > 0)
        val deleted = ledger.inTransaction {
            when (id.kind) {
                LedgerEntryKind.BILL -> {
                    val bill = findBill(id.id) ?: ledgerConflict()
                    val timestamp = now()
                    require(!isDebtLinkedBill(listOf(bill.id) + listOfNotNull(bill.refundSourceBillId))) {
                        "该账单关联借贷记录，请从借贷页删除"
                    }
                    val refundSourceId = bill.refundSourceBillId
                    if (refundSourceId != null) {
                        // 删掉一笔退款入账：原账单的累计退款额随之回退。
                        val expense = findBill(refundSourceId) ?: ledgerConflict()
                        val refunded = expense.refundAmount ?: ledgerConflict()
                        require(refunded >= bill.amount) { "退款关联状态无效" }
                        val remaining = refundRemaining(expense) + bill.amount
                        val cleared = expense.copy(
                            refundAmount = if (remaining >= expense.amount) null else expense.amount - remaining,
                            updateTime = timestamp,
                        )
                        updateBill(cleared)
                        deleteBill(bill.id)
                        applyBalance(bill, timestamp, reverse = true)
                        LedgerUndoStore.Snapshot.RefundEntry(expense, listOf(bill), expenseDeleted = false, clearedExpense = cleared)
                    } else if ((bill.refundAmount ?: 0.0) > 0.0) {
                        // 删掉已退款的支出：退款入账一并删除，避免留下指向不存在账单的入账。
                        val refunds = listRefundIncomes(bill.id)
                        require(refunds.sumOf { it.amount } <= bill.refundAmount!! + 1e-6) { "退款关联状态无效" }
                        refunds.forEach { deleteBill(it.id); applyBalance(it, timestamp, reverse = true) }
                        deleteBill(bill.id)
                        applyBalance(bill, timestamp, reverse = true)
                        LedgerUndoStore.Snapshot.RefundEntry(bill, refunds, expenseDeleted = true)
                    } else if (bill.reimbursed || bill.reimbursementBillId != null) {
                        require(bill.reimbursed) { "报销关联状态无效" }
                        val incomeId = bill.reimbursementBillId ?: ledgerConflict()
                        val income = findBill(incomeId) ?: ledgerConflict()
                        validateReimbursementLink(bill, income)
                        val sources = findReimbursementExpenses(income.id)
                        require(sources.size == 1 && sources.single() == bill)
                        deleteBill(income.id)
                        applyBalance(income, timestamp, reverse = true)
                        deleteBill(bill.id)
                        applyBalance(bill, timestamp, reverse = true)
                        LedgerUndoStore.Snapshot.ReimbursementEntry(listOf(bill), income, expensesDeleted = true)
                    } else if (bill.type == BillType.INCOME) {
                        val expenses = findReimbursementExpenses(bill.id)
                        if (expenses.isEmpty()) {
                            deleteBill(bill.id)
                            applyBalance(bill, timestamp, reverse = true)
                            LedgerUndoStore.Snapshot.BillEntry(bill)
                        } else {
                            require(expenses.size == 1)
                            val expense = expenses.single()
                            validateReimbursementLink(expense, bill)
                            val cleared = expense.copy(
                                reimbursed = false,
                                reimbursementAmount = null,
                                reimbursementAssetId = null,
                                reimbursementBillId = null,
                                reimbursedAt = null,
                                updateTime = timestamp,
                            )
                            updateBill(cleared)
                            deleteBill(bill.id)
                            applyBalance(bill, timestamp, reverse = true)
                            LedgerUndoStore.Snapshot.ReimbursementEntry(
                                listOf(expense), bill, expensesDeleted = false, clearedExpenses = listOf(cleared),
                            )
                        }
                    } else {
                        deleteBill(bill.id)
                        applyBalance(bill, timestamp, reverse = true)
                        LedgerUndoStore.Snapshot.BillEntry(bill)
                    }
                }
                LedgerEntryKind.TRANSFER -> {
                    val transfer = findTransfer(id.id) ?: ledgerConflict()
                    deleteTransfer(id.id)
                    applyBalance(transfer, now(), reverse = true)
                    LedgerUndoStore.Snapshot.TransferEntry(transfer)
                }
            }
        }
        undo.record(deleted)
    }
}
