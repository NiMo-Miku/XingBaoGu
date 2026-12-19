package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class SaveBillUseCaseTest {
    private val ledger = LedgerFixture()

    @Test
    fun `new bills commit the entry and balance before learning with save time`() = runTest {
        val save = ledger.saveBill()
        val draft = ledger.bill().copy(tagIds = listOf(1, 1), excludeFromTotal = true, excludeFromBudget = true)
        val id = save(draft).success()
        assertEquals(listOf("insertBill", "balance:1", "learnBill", "commit"), ledger.operations)
        assertEquals(94.5, ledger.balance(1))
        assertEquals(listOf(1L), ledger.state.bills.getValue(id).tagIds)
        ledger.clock = 2_000
        save(draft).success()
        val habit = ledger.state.categoryHabits.getValue(2L to 1L)
        assertEquals(2, habit.useCount)
        assertEquals(2_000L, habit.lastUsedAt)
        assertEquals(89.0, ledger.balance(1))
    }

    @Test
    fun `editing reverses prior expense and credits the new account without learning again`() = runTest {
        val save = ledger.saveBill()
        val id = save(ledger.bill()).success()
        ledger.state.bills[id] = ledger.state.bills.getValue(id).copy(legacyBillId = 19)
        ledger.parents[3] = ledger.parents.getValue(1).copy(id = 3, type = CategoryType.INCOME)
        ledger.children[4] = ledger.children.getValue(2).copy(id = 4, parentId = 3, type = CategoryType.INCOME)
        ledger.state.assets[1] = ledger.state.assets.getValue(1).copy(hide = true)
        ledger.clock = 2_000
        val edited = ledger.bill().copy(id = id, type = BillType.INCOME, assetId = 2, parentCategoryId = 3, childCategoryId = 4)
        assertEquals(id, save(edited).success())
        assertEquals(100.0, ledger.balance(1))
        assertEquals(55.5, ledger.balance(2))
        assertEquals(1, ledger.state.categoryHabits.values.single().useCount)
        val record = ledger.state.bills.getValue(id)
        assertEquals(1_000L, record.createTime)
        assertEquals(2_000L, record.updateTime)
        assertEquals(19, record.legacyBillId)
    }

    @Test
    fun `default income categories may use their hidden same-name carrier child`() = runTest {
        ledger.parents[3] = com.xingbaogu.core.model.ParentCategory(
            id = 3, name = "工资", type = CategoryType.INCOME, updateTime = 0,
        )
        ledger.children[4] = com.xingbaogu.core.model.ChildCategory(
            id = 4, parentId = 3, name = "工资", type = CategoryType.INCOME, hide = true, updateTime = 0,
        )

        val result = ledger.saveBill()(ledger.bill().copy(
            type = BillType.INCOME, amount = 1_000.0, parentCategoryId = 3, childCategoryId = 4, reimbursable = true,
        ))

        assertEquals(1L, result.success())
        assertEquals(1_100.0, ledger.balance(1))
        assertEquals(false, ledger.state.bills.getValue(1L).reimbursable)
    }

    @Test
    fun `parent category bills save without assigning a child`() = runTest {
        val result = ledger.saveBill()(ledger.bill().copy(childCategoryId = null))
        assertEquals(1L, result.success())
        assertNull(ledger.state.bills.getValue(1L).childCategoryId)
        assertTrue(ledger.state.categoryHabits.isEmpty())
    }

    @Test
    fun `rejects non carrier hidden categories and hidden parents`() = runTest {
        val draft = ledger.bill().copy(type = BillType.INCOME)
        val invalid = Result.Failure(AppError.VALIDATION)
        val parent = ledger.parents.getValue(1).copy(name = "工资", type = CategoryType.INCOME)
        val child = ledger.children.getValue(2).copy(type = CategoryType.INCOME, hide = true)
        ledger.parents[1] = parent
        ledger.children[2] = child
        assertEquals(invalid, ledger.saveBill()(draft))
        ledger.parents[1] = parent.copy(hide = true)
        ledger.children[2] = child.copy(name = parent.name)
        assertEquals(invalid, ledger.saveBill()(draft))
        ledger.parents[1] = parent.copy(name = "自定义")
        ledger.children[2] = child.copy(name = "自定义")
        assertEquals(invalid, ledger.saveBill()(draft))
        assertUnchanged()
    }

    @Test
    fun `balance habit config and commit failures leave no partial changes`() = runTest {
        val save = ledger.saveBill()
        val draft = ledger.bill()
        for (step in listOf("balance:1", "learnBill", "commit")) {
            ledger.failOn = step
            assertEquals(Result.Failure(AppError.STORAGE), save(draft))
            assertUnchanged()
        }
        ledger.failOn = null
        ledger.setting = Result.Failure(AppError.CORRUPT_DATA)
        assertEquals(ledger.setting, save(draft))
        assertUnchanged()
    }

    @Test
    fun `cancellation escapes a failed save and leaves all writes rolled back`() = runTest {
        ledger.failOn = "learnBill"
        val failure = CancellationException("cancelled")
        ledger.failWith = failure
        val thrown = assertInstanceOf(
            CancellationException::class.java,
            runCatching { ledger.saveBill()(ledger.bill()) }.exceptionOrNull(),
        )
        assertEquals(failure.message, thrown.message)
        // Coroutine stack trace recovery can copy the exception and keep the original as its cause.
        assertSame(failure, thrown.cause ?: thrown)
        assertUnchanged()
    }

    @Test
    fun `rejects stale references mismatched categories hidden and foreign accounts and invalid amounts`() = runTest {
        val save = ledger.saveBill()
        val draft = ledger.bill()
        val conflict = Result.Failure(AppError.CONFLICT)
        val invalid = Result.Failure(AppError.VALIDATION)
        assertEquals(conflict, save(draft.copy(id = 20)))
        assertEquals(conflict, save(draft.copy(tagIds = listOf(31))))
        assertEquals(conflict, save(draft.copy(bookId = 31)))
        assertEquals(conflict, save(draft.copy(assetId = 31)))
        assertEquals(conflict, save(draft.copy(parentCategoryId = 31)))
        assertEquals(conflict, save(draft.copy(childCategoryId = 31)))
        assertEquals(invalid, save(draft.copy(type = BillType.INCOME)))
        assertEquals(invalid, save(draft.copy(amount = 0.0)))
        assertEquals(invalid, save(draft.copy(currencyRate = 0.0)))
        ledger.state.assets[2] = LedgerFixture.asset(2, 50.0, bookId = 2)
        assertEquals(invalid, save(draft.copy(assetId = 2)))
        ledger.state.assets[2] = LedgerFixture.asset(2, 50.0, hidden = true)
        assertEquals(invalid, save(draft.copy(assetId = 2)))
        ledger.children[2] = ledger.children.getValue(2).copy(hide = true)
        assertEquals(invalid, save(draft))
        assertUnchanged()
    }

    @Test
    fun `combined payment updates every account on create edit and delete`() = runTest {
        val save = ledger.saveBill()
        val draft = ledger.bill().copy(amount = 30.0, paymentParts = mapOf(1L to 12.0, 2L to 18.0))
        val id = save(draft).success()
        assertEquals(88.0, ledger.balance(1))
        assertEquals(32.0, ledger.balance(2))

        val edited = draft.copy(id = id, amount = 20.0, assetId = 2L, paymentParts = mapOf(1L to 5.0, 2L to 15.0))
        assertEquals(id, save(edited).success())
        assertEquals(95.0, ledger.balance(1))
        assertEquals(35.0, ledger.balance(2))

        val delete = DeleteBillUseCase(ledger, ledger.undoStore(), now = { ledger.clock })
        delete(com.xingbaogu.core.model.bill.LedgerEntryId(com.xingbaogu.core.model.bill.LedgerEntryKind.BILL, id)).success()
        assertEquals(100.0, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))
    }

    @Test
    fun `switch gates learning and existing hidden references can be retained`() = runTest {
        ledger.setting = Result.Success(Config(enableHabitMemory = false, firstLaunchTime = 0, updateTime = 0))
        val save = ledger.saveBill()
        val id = save(ledger.bill()).success()
        ledger.books[1] = ledger.books.getValue(1).copy(hide = true)
        ledger.state.assets[1] = ledger.state.assets.getValue(1).copy(hide = true)
        ledger.children[2] = ledger.children.getValue(2).copy(hide = true)
        assertEquals(id, save(ledger.bill().copy(id = id, remark = "edit")).success())
        assertEquals(94.5, ledger.balance(1))
        assertTrue(ledger.state.categoryHabits.isEmpty())
    }

    @Test
    fun `transfer handles differing amounts fees edits and rollback on the second account`() = runTest {
        val save = ledger.saveTransfer()
        val transfer = ledger.transfer()
        ledger.failOn = "balance:2"
        assertEquals(Result.Failure(AppError.STORAGE), save(transfer))
        assertUnchanged()
        ledger.failOn = null
        val id = save(transfer).success()
        assertEquals(88.5, ledger.balance(1))
        assertEquals(56.0, ledger.balance(2))
        assertEquals(1, ledger.state.transferHabits.getValue(1L to 2L).useCount)
        ledger.clock = 3_000
        val reversed = transfer.copy(id = id, fromAssetId = 2, toAssetId = 1, fromAmount = 4.0, toAmount = 11.0)
        assertEquals(id, save(reversed).success())
        assertEquals(111.0, ledger.balance(1))
        assertEquals(44.5, ledger.balance(2))
        assertEquals(1_000L, ledger.state.transfers.getValue(id).createTime)
        assertNull(ledger.state.transferHabits[2L to 1L])
    }

    @Test
    fun `invalid transfers and overflowing debit never leave a row`() = runTest {
        val save = ledger.saveTransfer()
        val transfer = ledger.transfer()
        val invalid = Result.Failure(AppError.VALIDATION)
        assertEquals(invalid, save(transfer.copy(toAssetId = transfer.fromAssetId)))
        assertEquals(invalid, save(transfer.copy(toAmount = -1.0)))
        assertEquals(invalid, save(transfer.copy(serviceCharge = -1.0)))
        assertEquals(invalid, save(transfer.copy(fromAmount = Double.MAX_VALUE, serviceCharge = Double.MAX_VALUE)))
        assertEquals(Result.Failure(AppError.CONFLICT), save(transfer.copy(id = 29)))
        assertUnchanged()
    }

    private fun assertUnchanged() {
        assertEquals(100.0, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))
        assertTrue(ledger.state.bills.isEmpty())
        assertTrue(ledger.state.transfers.isEmpty())
        assertTrue(ledger.state.categoryHabits.isEmpty())
        assertTrue(ledger.state.transferHabits.isEmpty())
    }
}
