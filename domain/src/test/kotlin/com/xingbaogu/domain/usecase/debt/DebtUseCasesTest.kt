package com.xingbaogu.domain.usecase.debt

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.DebtKind
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.usecase.bill.DEBT_BORROW_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_BORROW_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_LEND_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_LEND_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_IN_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_IN_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_OUT_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_OUT_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DeleteBillUseCase
import com.xingbaogu.domain.usecase.bill.LedgerFixture
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class DebtUseCasesTest {
    private val ledger = LedgerFixture()
    private val save = SaveDebtUseCase(ledger, now = { ledger.clock })
    private val repay = RecordDebtRepaymentUseCase(ledger, now = { ledger.clock })
    private val delete = DeleteDebtUseCase(ledger, now = { ledger.clock })
    private val deleteBill = DeleteBillUseCase(ledger, ledger.undoStore(), now = { ledger.clock })

    private fun addCategories() {
        var id = 10L
        listOf(
            Triple(CategoryType.EXPENSE, DEBT_LEND_CATEGORY_NAME, DEBT_LEND_CATEGORY_CHILD_NAME),
            Triple(CategoryType.INCOME, DEBT_BORROW_CATEGORY_NAME, DEBT_BORROW_CATEGORY_CHILD_NAME),
            Triple(CategoryType.INCOME, DEBT_REPAY_IN_CATEGORY_NAME, DEBT_REPAY_IN_CATEGORY_CHILD_NAME),
            Triple(CategoryType.EXPENSE, DEBT_REPAY_OUT_CATEGORY_NAME, DEBT_REPAY_OUT_CATEGORY_CHILD_NAME),
        ).forEach { (type, parent, child) ->
            ledger.parents[id] = ParentCategory(id = id, name = parent, type = type, hide = true, updateTime = 0)
            ledger.children[id + 1] = ChildCategory(id = id + 1, parentId = id, name = child, type = type, hide = true, updateTime = 0)
            id += 2
        }
    }

    private fun <T> Result<T>.success(): T = (this as Result.Success).value

    @Test
    fun `lending moves money out and repayments move it back`() = runTest {
        addCategories()
        val debtId = save(DebtDraft(1, DebtKind.LEND, "张三", 100.0, 20, null, 1)).success()

        val debt = ledger.debts.getValue(debtId)
        assertEquals(0.0, ledger.balance(1))
        assertEquals(DebtKind.LEND, debt.kind)
        val bill = ledger.state.bills.getValue(debt.billId)
        assertEquals(BillType.EXPENSE, bill.type)
        assertTrue(bill.excludeFromTotal)
        assertEquals(100.0, debt.remaining)

        repay(debtId, 60.0, 30, 1).success()
        assertEquals(60.0, ledger.balance(1))
        assertEquals(40.0, ledger.debts.getValue(debtId).remaining)
        assertEquals(Result.Failure(AppError.VALIDATION), repay(debtId, 40.01, 30, 1))
    }

    @Test
    fun `borrowing adds money and paying it back removes it`() = runTest {
        addCategories()
        val debtId = save(DebtDraft(1, DebtKind.BORROW, "李四", 50.0, 20, 99, 2)).success()

        assertEquals(100.0, ledger.balance(2))
        repay(debtId, 50.0, 30, 2).success()
        assertEquals(50.0, ledger.balance(2))
        assertTrue(ledger.debts.getValue(debtId).settled)
    }

    @Test
    fun `deleting a debt removes its bills and restores balances`() = runTest {
        addCategories()
        val debtId = save(DebtDraft(1, DebtKind.LEND, "张三", 100.0, 20, null, 1)).success()
        val debt = ledger.debts.getValue(debtId)
        repay(debtId, 40.0, 30, 1).success()
        val billsBefore = ledger.state.bills.size

        assertEquals(Result.Failure(AppError.VALIDATION), deleteBill(LedgerEntryId(LedgerEntryKind.BILL, debt.billId)))
        delete(debtId).success()

        assertEquals(billsBefore - 2, ledger.state.bills.size)
        assertEquals(100.0, ledger.balance(1))
        assertTrue(ledger.debts.isEmpty())
    }

    @Test
    fun `debt principal and repayment expenses cannot be refunded`() = runTest {
        addCategories()
        ledger.parents[20] = ParentCategory(20, "退款", CategoryType.INCOME, hide = true, updateTime = 0)
        ledger.children[21] = ChildCategory(21, 20, "退款入账", CategoryType.INCOME, hide = true, updateTime = 0)
        val refund = com.xingbaogu.domain.usecase.bill.RefundBillUseCase(ledger)
        val lend = save(DebtDraft(1, DebtKind.LEND, "张三", 100.0, 20, null, 1)).success()
        assertEquals(Result.Failure(AppError.VALIDATION), refund(ledger.debts.getValue(lend).billId, 100.0, null, 20, 21))
        val borrow = save(DebtDraft(1, DebtKind.BORROW, "李四", 50.0, 20, null, 2)).success()
        repay(borrow, 10.0, 30, 2).success()
        assertEquals(Result.Failure(AppError.VALIDATION), refund(ledger.repayments.single().billId, 10.0, null, 20, 21))
        delete(lend).success()
        delete(borrow).success()
        assertEquals(100.0, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))
        assertTrue(ledger.state.bills.isEmpty())
    }

    @Test
    fun `rejects blank counterparty non-positive amounts and foreign accounts`() = runTest {
        addCategories()
        val invalid = Result.Failure(AppError.VALIDATION)
        assertEquals(invalid, save(DebtDraft(1, DebtKind.LEND, " ", 10.0, 20, null, 1)))
        assertEquals(invalid, save(DebtDraft(1, DebtKind.LEND, "张三", 0.0, 20, null, 1)))
        assertEquals(invalid, save(DebtDraft(1, DebtKind.LEND, "张三", 10.0, 20, 10, 1)))
        ledger.state.assets[2] = LedgerFixture.asset(2, bookId = 2)
        assertEquals(invalid, save(DebtDraft(1, DebtKind.LEND, "张三", 10.0, 20, null, 2)))
    }
}
