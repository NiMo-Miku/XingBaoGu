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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class RefundBillUseCaseTest {
    private val ledger = LedgerFixture()
    private val undoStore = ledger.undoStore()
    private val refund = RefundBillUseCase(ledger, now = { ledger.clock })
    private val save = ledger.saveBill()
    private val delete = DeleteBillUseCase(ledger, undoStore, now = { ledger.clock })
    private val undo = UndoDeleteUseCase(ledger, undoStore, now = { ledger.clock })

    @Test
    fun `full refund credits the account and marks the expense fully refunded`() = runTest {
        val expenseId = save(ledger.bill().copy(amount = 5.5, remark = "外卖")).success()
        addSystemCategory()

        val incomeId = refund(expenseId, 5.5, null, 3, 4).success()
        val expense = ledger.state.bills.getValue(expenseId)
        val income = ledger.state.bills.getValue(incomeId)

        assertEquals(100.0, ledger.balance(1))
        assertEquals(5.5, expense.refundAmount)
        assertEquals(BillType.INCOME, income.type)
        assertEquals(5.5, income.amount)
        assertEquals(expenseId, income.refundSourceBillId)
        assertTrue(income.excludeFromTotal)
        assertEquals("退款：外卖", income.remark)
        assertEquals(0.0, refundRemaining(expense))
    }

    @Test
    fun `partial refunds accumulate and stop at the bill amount`() = runTest {
        val expenseId = save(ledger.bill().copy(amount = 10.0)).success()
        addSystemCategory()

        refund(expenseId, 3.0, null, 3, 4).success()
        val second = refund(expenseId, 2.5, 2, 3, 4).success()

        assertEquals(5.5, ledger.state.bills.getValue(expenseId).refundAmount)
        assertEquals(2L, ledger.state.bills.getValue(second).assetId)
        assertEquals(93.0, ledger.balance(1))
        assertEquals(52.5, ledger.balance(2))
        assertEquals(Result.Failure(AppError.VALIDATION), refund(expenseId, 4.51, null, 3, 4))
        assertEquals(2, listRefundIncomesFor(expenseId))
    }

    @Test
    fun `rejects reimbursable expenses foreign accounts and invalid categories`() = runTest {
        val expenseId = save(ledger.bill().copy(amount = 10.0, reimbursable = true)).success()
        addSystemCategory()
        val invalid = Result.Failure(AppError.VALIDATION)

        assertEquals(invalid, refund(expenseId, 1.0, null, 3, 4))
        ledger.state.bills[expenseId] = ledger.state.bills.getValue(expenseId).copy(reimbursable = false)
        val second = ledger.state.assets.getValue(2)
        ledger.state.assets[2] = LedgerFixture.asset(2, bookId = 2)
        assertEquals(invalid, refund(expenseId, 1.0, 2, 3, 4))
        ledger.state.assets[2] = second
        ledger.children[4] = ledger.children.getValue(4).copy(name = "工资")
        assertEquals(invalid, refund(expenseId, 1.0, 2, 3, 4))
        assertEquals(90.0, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))
        assertNull(ledger.state.bills.getValue(expenseId).refundAmount)
    }

    @Test
    fun `deleting one refund rolls the refunded amount back and undo restores it`() = runTest {
        val expenseId = save(ledger.bill().copy(amount = 10.0)).success()
        addSystemCategory()
        val first = refund(expenseId, 3.0, null, 3, 4).success()
        val second = refund(expenseId, 2.0, null, 3, 4).success()

        val token = delete(LedgerEntryId(LedgerEntryKind.BILL, second)).success()
        assertEquals(3.0, ledger.state.bills.getValue(expenseId).refundAmount)
        assertEquals(93.0, ledger.balance(1))
        undo(token).success()
        assertEquals(5.0, ledger.state.bills.getValue(expenseId).refundAmount)
        assertEquals(95.0, ledger.balance(1))
        assertEquals(2, listRefundIncomesFor(expenseId))
    }

    @Test
    fun `deleting the expense removes its refunds together`() = runTest {
        val expenseId = save(ledger.bill().copy(amount = 10.0)).success()
        addSystemCategory()
        refund(expenseId, 4.0, null, 3, 4).success()

        val token = delete(LedgerEntryId(LedgerEntryKind.BILL, expenseId)).success()
        assertTrue(ledger.state.bills.isEmpty())
        assertEquals(100.0, ledger.balance(1))
        undo(token).success()
        assertEquals(2, ledger.state.bills.size)
        assertEquals(94.0, ledger.balance(1))
        assertEquals(4.0, ledger.state.bills.getValue(expenseId).refundAmount)
    }

    @Test
    fun `editing keeps refund fields and guards the amounts`() = runTest {
        val expenseId = save(ledger.bill().copy(amount = 10.0)).success()
        addSystemCategory()
        val incomeId = refund(expenseId, 4.0, null, 3, 4).success()
        val expense = ledger.state.bills.getValue(expenseId)
        val income = ledger.state.bills.getValue(incomeId)

        val incomeDraft = com.xingbaogu.core.model.bill.BillDraft(
            id = incomeId, bookId = 1, type = BillType.INCOME, amount = 4.0, assetId = 1,
            parentCategoryId = 3, childCategoryId = 4, time = income.time, excludeFromTotal = true,
        )
        save(ledger.bill().copy(id = expenseId, amount = 10.0, remark = "改备注")).success()
        assertEquals(4.0, ledger.state.bills.getValue(expenseId).refundAmount)
        assertEquals(Result.Failure(AppError.VALIDATION), save(ledger.bill().copy(id = expenseId, amount = 3.0)))
        assertEquals(Result.Failure(AppError.VALIDATION), save(incomeDraft.copy(amount = 5.0)))
    }

    private fun addSystemCategory() {
        ledger.parents[3] = ParentCategory(id = 3, name = REFUND_CATEGORY_NAME, type = CategoryType.INCOME, hide = true, updateTime = 0)
        ledger.children[4] = ChildCategory(id = 4, parentId = 3, name = REFUND_CATEGORY_CHILD_NAME, type = CategoryType.INCOME, hide = true, updateTime = 0)
    }

    private fun listRefundIncomesFor(id: Long) = ledger.state.bills.values.count { it.refundSourceBillId == id }
}
