package com.xingbaogu.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.repository.RoomAssetRepository
import com.xingbaogu.core.database.repository.RoomConfigRepository
import com.xingbaogu.core.database.repository.RoomHabitRepository
import com.xingbaogu.core.database.repository.RoomLedgerWriteRepository
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.bill.TransferDraft
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.usecase.bill.DeleteBillUseCase
import com.xingbaogu.domain.usecase.bill.LedgerUndoStore
import com.xingbaogu.domain.usecase.bill.SaveBillUseCase
import com.xingbaogu.domain.usecase.bill.SaveTransferUseCase
import com.xingbaogu.domain.usecase.bill.UndoDeleteUseCase
import com.xingbaogu.domain.usecase.habit.SuggestAssetUseCase
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class LedgerTransactionTest {
    private lateinit var db: XingbaoguDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, XingbaoguDatabase::class.java,
        ).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun habitInsertFailureRollsBackRowAndBalance() = runBlocking {
        val bill = draft()
        val childId = checkNotNull(bill.childCategoryId)
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_habit BEFORE INSERT ON category_account_habit
            BEGIN SELECT RAISE(ABORT, 'injected habit failure'); END
        """.trimIndent())
        assertEquals(Result.Failure(AppError.STORAGE), saveBill()(bill))
        assertEquals(emptyList<Any>(), db.billDao().listInRange(bill.bookId, 0, 100))
        assertEquals(0.0, balance(bill.assetId), 0.0)
        assertNull(db.habitDao().getCategoryHabit(childId, bill.assetId))
    }

    @Test
    fun concurrentSavesCommitBalancesAndHabitThenEnablePrefill() = runBlocking {
        val bill = draft()
        val childId = checkNotNull(bill.childCategoryId)
        val suggest = SuggestAssetUseCase(RoomHabitRepository(db), RoomAssetRepository(db), RoomConfigRepository(db), now = { 50L })
        assertNull(suggest(childId, bill.bookId).value())
        val saved = coroutineScope { List(2) { async { saveBill()(bill).value() } }.awaitAll() }
        assertEquals(2, saved.distinct().size)
        assertEquals(-10.0, balance(bill.assetId), 0.0)
        assertEquals(2, db.habitDao().getCategoryHabit(childId, bill.assetId)?.useCount)
        assertNotNull(suggest(childId, bill.bookId).value())
    }

    @Test
    fun secondAccountFailureRollsBackTransferThenSuccessfulDeleteAndUndoApplyFeeOnce() = runBlocking {
        val bill = draft()
        val assets = db.assetDao()
        val second = assets.insert(checkNotNull(assets.getById(bill.assetId)).copy(id = 0, name = "bank"))
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_receiver BEFORE UPDATE OF balance ON asset WHEN NEW.id = $second
            BEGIN SELECT RAISE(ABORT, 'injected receiver failure'); END
        """.trimIndent())
        val ledger = RoomLedgerWriteRepository(db)
        val save = SaveTransferUseCase(ledger, RoomConfigRepository(db))
        val draft = TransferDraft(bookId = bill.bookId, fromAssetId = bill.assetId, toAssetId = second,
            fromAmount = 10.0, toAmount = 6.0, serviceCharge = 2.0, time = bill.time)
        assertEquals(Result.Failure(AppError.STORAGE), save(draft))
        assertEquals(0.0, balance(bill.assetId), 0.0)
        assertEquals(0.0, balance(second), 0.0)
        assertEquals(0, db.transferDao().listInRange(bill.bookId, 0, 100).size)
        assertNull(db.habitDao().getTransferHabit(bill.assetId, second))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_receiver")

        val id = save(draft).value()
        assertEquals(-12.0, balance(bill.assetId), 0.0)
        assertEquals(6.0, balance(second), 0.0)
        val store = LedgerUndoStore(now = { 50 }, monotonicMillis = { 50 })
        val token = DeleteBillUseCase(ledger, store)(LedgerEntryId(LedgerEntryKind.TRANSFER, id)).value()
        assertNull(db.transferDao().getById(id))
        assertEquals(0.0, balance(bill.assetId), 0.0)
        assertEquals(0.0, balance(second), 0.0)
        UndoDeleteUseCase(ledger, store)(token).value()
        assertNotNull(db.transferDao().getById(id))
        assertEquals(-12.0, balance(bill.assetId), 0.0)
        assertEquals(6.0, balance(second), 0.0)
        assertEquals(1, db.habitDao().getTransferHabit(bill.assetId, second)?.useCount)
    }

    private fun saveBill() = SaveBillUseCase(RoomLedgerWriteRepository(db), RoomConfigRepository(db), now = { 50 })
    private suspend fun balance(id: Long) = checkNotNull(db.assetDao().getById(id)).balance

    private suspend fun draft(): BillDraft {
        DefaultDataSeeder(db).seed(1)
        val book = db.bookDao().list().single()
        val child = db.categoryDao().listChildren(type = BillType.EXPENSE.code).single()
        val asset = db.assetDao().list(book.id).single()
        return BillDraft(bookId = book.id, type = BillType.EXPENSE, amount = 5.0, assetId = asset.id,
            parentCategoryId = child.parentId, childCategoryId = child.id, time = 20)
    }
}

internal fun <T> Result<T>.value(): T = (this as Result.Success<T>).value
