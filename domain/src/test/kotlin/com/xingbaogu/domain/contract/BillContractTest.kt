package com.xingbaogu.domain.contract

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.bill.LedgerPage
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.domain.repository.BillRepository
import com.xingbaogu.domain.usecase.bill.DeleteBillUseCase
import com.xingbaogu.domain.usecase.bill.GetBillDetailUseCase
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import com.xingbaogu.domain.usecase.bill.LedgerFixture
import com.xingbaogu.domain.usecase.bill.UndoDeleteUseCase
import com.xingbaogu.domain.usecase.bill.success
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class BillContractTest {
    private val ledger = LedgerFixture()
    private val store = ledger.undoStore()
    private val delete = DeleteBillUseCase(ledger, store, now = { ledger.clock })
    private val undo = UndoDeleteUseCase(ledger, store, now = { ledger.clock })

    @Test
    fun `delete and undo preserve identity original fields and habit count`() = runTest {
        val id = ledger.saveBill()(ledger.bill().copy(remark = "original", tagIds = listOf(1))).success()
        val original = ledger.state.bills.getValue(id)
        val token = delete(LedgerEntryId(LedgerEntryKind.BILL, id)).success()
        assertEquals(4_000L, token.expiresAt)
        assertEquals(100.0, ledger.balance(1))
        assertNull(ledger.state.bills[id])
        assertEquals(Result.Failure(AppError.CONFLICT), undo(token.copy(expiresAt = 5_000)))
        ledger.clock = 3_999
        undo(token).success()
        assertEquals(original, ledger.state.bills[id])
        assertEquals(94.5, ledger.balance(1))
        assertEquals(1, ledger.state.categoryHabits.values.single().useCount)
        assertEquals(Result.Failure(AppError.CONFLICT), undo(token))
    }

    @Test
    fun `window expiration is checked again after waiting to enter the transaction`() = runTest {
        val id = ledger.saveTransfer()(ledger.transfer()).success()
        val token = delete(LedgerEntryId(LedgerEntryKind.TRANSFER, id)).success()
        ledger.clock = 3_999
        ledger.beforeTransaction = { ledger.clock = 4_000 }
        val expired = Result.Failure(AppError.TIMEOUT)
        assertEquals(expired, undo(token))
        assertEquals(expired, undo(token))
        assertTrue(ledger.state.transfers.isEmpty())
        assertEquals(100.0, ledger.balance(1))
        assertEquals(50.0, ledger.balance(2))
    }

    @Test
    fun `failed delete rolls back and failed undo can retry within its original window`() = runTest {
        val id = ledger.saveTransfer()(ledger.transfer()).success()
        val key = LedgerEntryId(LedgerEntryKind.TRANSFER, id)
        val original = ledger.state.transfers.getValue(id)
        ledger.failOn = "balance:2"
        assertEquals(Result.Failure(AppError.STORAGE), delete(key))
        assertEquals(original, ledger.state.transfers[id])
        assertEquals(88.5, ledger.balance(1))
        ledger.failOn = null
        val token = delete(key).success()
        ledger.failOn = "balance:2"
        assertEquals(Result.Failure(AppError.STORAGE), undo(token))
        assertTrue(ledger.state.transfers.isEmpty())
        assertEquals(100.0, ledger.balance(1))
        ledger.failOn = null
        ledger.state.assets[2] = ledger.state.assets.getValue(2).copy(hide = true)
        undo(token).success()
        assertEquals(original, ledger.state.transfers[id])
        assertEquals(56.0, ledger.balance(2))
        assertEquals(1, ledger.state.transferHabits.values.single().useCount)
    }

    @Test
    fun `missing delete reference and invalid IDs are reported`() = runTest {
        assertEquals(Result.Failure(AppError.CONFLICT), delete(LedgerEntryId(LedgerEntryKind.BILL, 1)))
        assertEquals(Result.Failure(AppError.VALIDATION), delete(LedgerEntryId(LedgerEntryKind.TRANSFER, 0)))
        val id = ledger.saveBill()(ledger.bill().copy(tagIds = listOf(1))).success()
        val token = delete(LedgerEntryId(LedgerEntryKind.BILL, id)).success()
        ledger.tags.clear()
        assertEquals(Result.Failure(AppError.CONFLICT), undo(token))
        assertTrue(ledger.state.bills.isEmpty())
    }

    @Test
    fun `page default forwards the stable cursor and accepts a fresh query`() = runTest {
        val repository = mockk<BillRepository>()
        val cursor = LedgerCursor(30, LedgerEntryKind.TRANSFER, 10)
        val query = BillQuery(1)
        assertEquals(50, query.pageSize)
        val start = LedgerPage(emptyList(), cursor)
        coEvery { repository.getPage(query, null) } returns Result.Success(start)
        coEvery { repository.getPage(query, cursor) } returns Result.Success(LedgerPage(emptyList()))
        coEvery { repository.getPage(query.copy(bookId = 2), null) } returns Result.Failure(AppError.STORAGE)
        val get = GetBillsUseCase(repository)
        assertEquals(start, get(query).success())
        assertNull(get(query, cursor).success().nextCursor)
        assertEquals(Result.Failure(AppError.STORAGE), get(query.copy(bookId = 2)))
        val invalid = Result.Failure(AppError.VALIDATION)
        assertEquals(invalid, get(query.copy(pageSize = 0)))
        assertEquals(invalid, get(query.copy(range = TimeRange(20, 10))))
        assertEquals(invalid, get(query.copy(minAmount = 20.0, maxAmount = 10.0)))
        assertEquals(invalid, get(query, cursor.copy(id = 0)))
    }

    @Test
    fun `detail observes changes and errors and copies both types as new drafts`() = runTest {
        val repository = mockk<BillRepository>()
        val billId = ledger.saveBill()(ledger.bill().copy(remark = "example", tagIds = listOf(1))).success()
        val transferId = ledger.saveTransfer()(ledger.transfer()).success()
        val bill = LedgerItem.Bill(ledger.state.bills.getValue(billId), "Cash", "Expense", "Food")
        val transfer = LedgerItem.Transfer(ledger.state.transfers.getValue(transferId), "Cash", "Bank")
        every { repository.observeDetail(bill.entryId) } returns flowOf(Result.Success(bill), Result.Success(null))
        every { repository.observeDetail(transfer.entryId) } returns flow { throw IllegalStateException("storage") }
        val detail = GetBillDetailUseCase(repository)
        assertEquals(listOf(Result.Success(bill), Result.Success(null)), detail(bill.entryId).toList())
        assertEquals(Result.Failure(AppError.STORAGE), detail(transfer.entryId).first())
        assertEquals(Result.Failure(AppError.VALIDATION), detail(bill.entryId.copy(id = 0)).first())
        assertEquals(ledger.bill().copy(remark = "example", tagIds = listOf(1)), detail.copyBill(bill))
        assertEquals(ledger.transfer(), detail.copyTransfer(transfer))
    }
}
