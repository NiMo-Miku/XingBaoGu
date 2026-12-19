package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.usecase.bill.LedgerFixture
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class MigrateCategoryUseCaseTest {
    private val ledger = LedgerFixture()
    private val migrate = MigrateCategoryUseCase(ledger)
    private val save = ledger.saveBill()

    private fun <T> Result<T>.success(): T = (this as Result.Success).value

    @Test
    fun `moves bills of a child category onto another child`() = runTest {
        val billId = save(ledger.bill()).success()
        ledger.parents[5] = ParentCategory(id = 5, name = "购物", type = CategoryType.EXPENSE, updateTime = 0)
        ledger.children[6] = ChildCategory(id = 6, parentId = 5, name = "衣服", type = CategoryType.EXPENSE, updateTime = 0)

        migrate(1, 2, 5, 6).success()

        val bill = ledger.state.bills.getValue(billId)
        assertEquals(5L, bill.parentCategoryId)
        assertEquals(6L, bill.childCategoryId)
    }

    @Test
    fun `rejects hidden targets type mismatch and unknown children`() = runTest {
        val invalid = Result.Failure(AppError.VALIDATION)
        ledger.parents[5] = ParentCategory(id = 5, name = "收入", type = CategoryType.INCOME, updateTime = 0)
        ledger.parents[6] = ParentCategory(id = 6, name = "隐藏", type = CategoryType.EXPENSE, hide = true, updateTime = 0)
        ledger.children[7] = ChildCategory(id = 7, parentId = 6, name = "x", type = CategoryType.EXPENSE, updateTime = 0)

        assertEquals(invalid, migrate(1, null, 5, null))
        assertEquals(invalid, migrate(1, null, 6, 7))
        assertEquals(invalid, migrate(1, 7, 1, 2))
        assertEquals(invalid, migrate(1, 2, 1, 2))
    }
}
