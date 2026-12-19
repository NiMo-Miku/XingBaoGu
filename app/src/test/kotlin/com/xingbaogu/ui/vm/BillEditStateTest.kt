package com.xingbaogu.ui.vm

import com.xingbaogu.core.model.enums.BillType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BillEditStateTest {
    @Test fun switchClearsOnlyTypeSpecificFields() {
        val expense = BillEditViewModel.UiState(bookId = 1, amountText = "15", assetId = 2,
            categoryId = 4, parentId = 3, reimbursable = true, remark = "备注", error = "旧错误")
        assertSame(expense, expense.switchTo(BillType.EXPENSE))
        val income = expense.switchTo(BillType.INCOME)
        assertFalse(income.expenseOptions)
        assertFalse(income.reimbursable)
        assertNull(income.categoryId)
        assertNull(income.parentId)
        assertNull(income.error)
        assertEquals(2L, income.assetId)
        assertEquals(expense.time, income.time)
        assertEquals("15", income.amountText)
        assertEquals("备注", income.remark)
        assertTrue(income.switchTo(BillType.EXPENSE).expenseOptions)
        assertNull(expense.copy(habitHint = "推荐").switchTo(BillType.INCOME).assetId)
    }

    @Test fun calculatorRejectsNonFiniteValues() {
        assertNull(SafeExpr.eval("1÷0"))
        assertNull(SafeExpr.eval("0÷0"))
        assertEquals(7.0, SafeExpr.eval("1+2×3"))
    }

    @Test fun transferModeIsNotExpenseOptions() {
        val transfer = BillEditViewModel.UiState(bookId = 1, tab = BillEditViewModel.EntryTab.TRANSFER,
            assetId = 1, toAssetId = 2, amountText = "10", feeText = "1")
        assertFalse(transfer.expenseOptions)
        assertTrue(transfer.copy(tab = BillEditViewModel.EntryTab.EXPENSE).expenseOptions)
        assertEquals("1", transfer.feeText)
        assertEquals(1L, transfer.assetId)
        assertEquals(2L, transfer.toAssetId)
    }
}
