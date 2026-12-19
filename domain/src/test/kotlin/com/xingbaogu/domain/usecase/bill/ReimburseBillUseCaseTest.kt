package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class ReimburseBillUseCaseTest {
    private val ledger = LedgerFixture()
    private val undoStore = ledger.undoStore()
    private val reimburse = ReimburseBillUseCase(ledger, now = { ledger.clock })
    private val delete = DeleteBillUseCase(ledger, undoStore, now = { ledger.clock })
    private val undo = UndoDeleteUseCase(ledger, undoStore, now = { ledger.clock })

    @Test
    fun `reimbursement credits a same-book account and links both bills`() = runTest {
        val expenseId = ledger.saveBill()(ledger.bill().copy(reimbursable = true, remark = "工作餐")).success()
        addSystemCategory()

        val incomeId = reimburse(expenseId, 4.0, 2, 3, 4).success()
        val expense = ledger.state.bills.getValue(expenseId)
        val income = ledger.state.bills.getValue(incomeId)

        assertEquals(94.5, ledger.balance(1))
        assertEquals(54.0, ledger.balance(2))
        assertTrue(expense.reimbursed)
        assertEquals(4.0, expense.reimbursementAmount)
        assertEquals(2L, expense.reimbursementAssetId)
        assertEquals(incomeId, expense.reimbursementBillId)
        assertEquals(BillType.INCOME, income.type)
        assertEquals(4.0, income.amount)
        assertEquals("报销：工作餐", income.remark)
    }

    @Test
    fun `rejects non-reimbursable expense foreign hidden asset and invalid category`() = runTest {
        val expenseId = ledger.saveBill()(ledger.bill()).success()
        addSystemCategory()
        val invalid = Result.Failure(AppError.VALIDATION)

        assertEquals(invalid, reimburse(expenseId, 1.0, 2, 3, 4))
        ledger.state.bills[expenseId] = ledger.state.bills.getValue(expenseId).copy(reimbursable = true)
        ledger.state.assets[3] = LedgerFixture.asset(3, bookId = 2)
        assertEquals(invalid, reimburse(expenseId, 1.0, 3, 3, 4))
        ledger.state.assets[2] = ledger.state.assets.getValue(2).copy(hide = true)
        assertEquals(invalid, reimburse(expenseId, 1.0, 2, 3, 4))
        ledger.state.assets[2] = ledger.state.assets.getValue(2).copy(hide = false)
        ledger.children[4] = ledger.children.getValue(4).copy(name = "工资")
        assertEquals(invalid, reimburse(expenseId, 1.0, 2, 3, 4))
        assertEquals(94.5, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))
        assertFalse(ledger.state.bills.getValue(expenseId).reimbursed)
    }

    @Test
    fun `reimbursement transaction failure leaves source bill and balances unchanged`() = runTest {
        val expenseId = ledger.saveBill()(ledger.bill().copy(reimbursable = true)).success()
        addSystemCategory()
        ledger.failOn = "updateBill"

        assertEquals(Result.Failure(AppError.STORAGE), reimburse(expenseId, 4.0, 2, 3, 4))
        assertEquals(94.5, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))
        assertEquals(1, ledger.state.bills.size)
        assertFalse(ledger.state.bills.getValue(expenseId).reimbursed)
    }

    @Test
    fun `reimbursement above the bill amount is allowed`() = runTest {
        val expenseId = ledger.saveBill()(ledger.bill().copy(reimbursable = true)).success()
        addSystemCategory()

        val incomeId = reimburse(expenseId, 6.0, 2, 3, 4).success()
        val expense = ledger.state.bills.getValue(expenseId)
        val income = ledger.state.bills.getValue(incomeId)

        assertEquals(6.0, expense.reimbursementAmount)
        assertEquals(6.0, income.amount)
        assertEquals(56.0, ledger.balance(2))
        delete(LedgerEntryId(LedgerEntryKind.BILL, expenseId)).success()
        assertNull(ledger.state.bills[expenseId])
    }

    @Test
    fun `deleting reimbursed expense and undo restores both rows and balances`() = runTest {
        val expenseId = makeReimbursedExpense()
        val expense = ledger.state.bills.getValue(expenseId)
        val incomeId = checkNotNull(expense.reimbursementBillId)
        val income = ledger.state.bills.getValue(incomeId)

        val token = delete(LedgerEntryId(LedgerEntryKind.BILL, expenseId)).success()
        assertNull(ledger.state.bills[expenseId])
        assertNull(ledger.state.bills[incomeId])
        assertEquals(100.0, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))

        undo(token).success()
        assertEquals(expense, ledger.state.bills[expenseId])
        assertEquals(income, ledger.state.bills[incomeId])
        assertEquals(94.5, ledger.balance(1))
        assertEquals(54.0, ledger.balance(2))
    }

    @Test
    fun `deleting reimbursement income clears source and undo restores link`() = runTest {
        val expenseId = makeReimbursedExpense()
        val expense = ledger.state.bills.getValue(expenseId)
        val incomeId = checkNotNull(expense.reimbursementBillId)
        val income = ledger.state.bills.getValue(incomeId)

        val token = delete(LedgerEntryId(LedgerEntryKind.BILL, incomeId)).success()
        val cleared = ledger.state.bills.getValue(expenseId)
        assertFalse(cleared.reimbursed)
        assertNull(cleared.reimbursementAmount)
        assertNull(cleared.reimbursementBillId)
        assertEquals(94.5, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))

        undo(token).success()
        assertEquals(expense, ledger.state.bills[expenseId])
        assertEquals(income, ledger.state.bills[incomeId])
        assertEquals(94.5, ledger.balance(1))
        assertEquals(54.0, ledger.balance(2))
    }

    @Test
    fun `editing either side of an active reimbursement is rejected`() = runTest {
        val expenseId = makeReimbursedExpense()
        val expense = ledger.state.bills.getValue(expenseId)
        val incomeId = checkNotNull(expense.reimbursementBillId)
        val invalid = Result.Failure(AppError.CONFLICT)

        assertEquals(invalid, ledger.saveBill()(ledger.bill().copy(id = expenseId, amount = 6.0)))
        assertEquals(invalid, ledger.saveBill()(ledger.bill().copy(id = incomeId, amount = 6.0)))
        assertEquals(94.5, ledger.balance(1))
        assertEquals(54.0, ledger.balance(2))
    }

    private suspend fun makeReimbursedExpense(): Long {
        val expenseId = ledger.saveBill()(ledger.bill().copy(reimbursable = true)).success()
        addSystemCategory()
        reimburse(expenseId, 4.0, 2, 3, 4).success()
        return expenseId
    }

    private fun addSystemCategory() {
        ledger.parents[3] = ParentCategory(
            id = 3, name = REIMBURSEMENT_CATEGORY_NAME, type = CategoryType.INCOME, hide = true, updateTime = 0,
        )
        ledger.children[4] = ChildCategory(
            id = 4, parentId = 3, name = REIMBURSEMENT_CATEGORY_CHILD_NAME,
            type = CategoryType.INCOME, hide = true, updateTime = 0,
        )
    }
}
