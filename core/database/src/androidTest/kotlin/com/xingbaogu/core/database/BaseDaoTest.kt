package com.xingbaogu.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.database.entity.BillEntity
import com.xingbaogu.core.database.entity.BudgetEntity
import com.xingbaogu.core.database.entity.TagEntity
import com.xingbaogu.core.database.entity.TransferEntity
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.enums.BillType
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class BaseDaoTest {
    private lateinit var db: XingbaoguDatabase

    @Before
    fun open() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, XingbaoguDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun seedIsAtomicAndIdempotent() = runBlocking {
        assertTrue(db.bookDao().list().isEmpty())
        assertNull(db.configDao().get())
        val seed = DefaultDataSeeder(db)
        coroutineScope { repeat(4) { launch { seed.seed(10) } } }
        val book = db.bookDao().list().single()
        db.bookDao().update(book.copy(name = "用户账本"))
        db.configDao().save(checkNotNull(db.configDao().get()).copy(enableHabitMemory = false, webDavPass = "discard"))
        seed.seed(20)
        assertEquals("用户账本", db.bookDao().list().single().name)
        assertEquals(1, db.assetDao().list(book.id).size)
        assertEquals(2, db.categoryDao().listParents().size)
        assertEquals(2, db.categoryDao().listChildren().size)
        val config = checkNotNull(db.configDao().get())
        assertFalse(config.enableHabitMemory)
        assertFalse(config.enableNetwork)
        assertFalse(config.enableMarketSync)
        assertNull(config.webDavPass)
        assertEquals(10L, config.firstLaunchTime)
        assertEquals(config.themeId, db.themeDao().list().single().id)
        assertEquals(10L, db.statisticsSettingDao().get()?.updateTime)
    }

    @Test
    fun filtersAndCursorUseExactIdsAndStableTies() = runBlocking {
        val fixture = fixture()
        val bills = db.billDao()
        val first = bills.insert(fixture.copy(time = 9, tagIds = listOf(1L)))
        val second = bills.insert(fixture.copy(time = 9, tagIds = listOf(11L, 1L), remark = "Report 100%"))
        val third = bills.insert(fixture.copy(time = 9, tagIds = listOf(11L)))
        bills.insert(fixture.copy(time = 10, tagIds = listOf(1L)))
        db.tagDao().insert(TagEntity(id = 1, name = "one", color = 0, updateTime = 1))
        db.tagDao().insert(TagEntity(id = 11, name = "eleven", color = 0, updateTime = 1))
        assertEquals(listOf(1L, 11L), db.tagDao().getByIds(listOf(11L, 1L)).map { it.id }.sorted())
        val top = bills.page(fixture.bookId, 9, 10, 1, tagId = 1).single()
        assertEquals(second, top.bill.id)
        assertEquals("现金", top.assetName)
        val tail = bills.page(fixture.bookId, 9, 10, 2, tagId = 1, beforeTime = 9, beforeId = second)
        assertEquals(listOf(first), tail.map { it.bill.id })
        assertEquals(listOf(third, second, first), bills.listInRange(fixture.bookId, 9, 10).map { it.id })
        assertEquals(second, bills.page(fixture.bookId, 9, 10, 5, keyword = "%").single().bill.id)

        val target = otherAsset(fixture)
        val transfers = db.transferDao()
        val transfer = transfer(fixture, target).copy(tagIds = listOf(11L))
        val fromEleven = transfers.insert(transfer)
        val fromOne = transfers.insert(transfer.copy(tagIds = listOf(1L)))
        val page = transfers.page(fixture.bookId, 1, 2, 1, assetId = target).single()
        assertEquals(fromOne, page.transfer.id)
        assertEquals(fromEleven, transfers.page(fixture.bookId, 1, 2, 1, beforeTime = 1, beforeId = fromOne).single().transfer.id)
        assertEquals(fromOne, transfers.page(fixture.bookId, 1, 2, 5, tagId = 1).single().transfer.id)
        assertEquals("备用账户", page.toAssetName)
    }

    @Test
    fun aggregatesExcludeFlaggedBillsAndTransfersFromTotals() = runBlocking {
        val expense = fixture().copy(time = 100, amount = 5.0)
        val incomeCategory = db.categoryDao().listChildren(type = 2).single()
        val income = expense.copy(type = BillType.INCOME.code, amount = 12.0, time = 120,
            childCategoryId = incomeCategory.id, parentCategoryId = incomeCategory.parentId)
        db.billDao().insert(expense)
        db.billDao().insert(income)
        db.billDao().insert(expense.copy(amount = 100.0, excludeFromTotal = true, excludeFromBudget = true))
        db.billDao().insert(income.copy(time = 130))
        val asset = otherAsset(expense)
        db.transferDao().insert(transfer(expense, asset).copy(time = 110))

        val book = expense.bookId
        val stats = db.statisticsDao()
        val totals = stats.billTotals(book, 100, 130)
        assertEquals(5.0, totals.expense, 0.0)
        assertEquals(12.0, totals.income, 0.0)
        assertEquals(3L, totals.entryCount)
        assertEquals(5.0, stats.parentCategoryTotals(book, 100, 130, type = 1).single().total, 0.0)
        assertEquals(expense.childCategoryId, stats.childCategoryTotals(book, 100, 130, type = 1).single().categoryId)
        assertTrue(stats.hasTransfers(book, 100, 130))
        assertEquals(3.0, stats.assetFlows(book, 100, 130).single { it.assetId == asset }.inflow, 0.0)
        val budget = BudgetEntity(bookId = book, type = 1, amount = 10.0, month = "2026-12", updateTime = 1)
        db.budgetDao().insert(budget)
        assertEquals(10.0, db.budgetDao().listForMonth(book, budget.month).single().amount, 0.0)
        assertEquals(5.0, db.budgetDao().spending(book, 100, 130), 0.0)
    }

    @Test
    fun foreignKeysAndConcurrentHabitIncrementsPreserveIntegrity() = runBlocking {
        val bill = fixture()
        val other = otherAsset(bill)
        val habits = db.habitDao()
        val childId = checkNotNull(bill.childCategoryId)
        val id = db.billDao().insert(bill)
        assertConstraintViolation { db.assetDao().deleteById(bill.assetId) }
        assertConstraintViolation { db.categoryDao().deleteParent(bill.parentCategoryId) }
        coroutineScope {
            repeat(8) { launch { habits.incrementCategory(childId, bill.assetId, 7, 0.7, 7) } }
        }
        habits.incrementTransfer(bill.assetId, other, 8, 0.8, 8)
        assertEquals(8, habits.categoryCandidates(bill.bookId, childId).single().useCount)
        assertEquals(1, habits.transferCandidates(bill.bookId).single().useCount)
        db.assetDao().deleteById(other)
        assertNull(habits.getTransferHabit(bill.assetId, other))
        db.bookDao().deleteById(bill.bookId)
        assertNull(db.billDao().getById(id))
        db.categoryDao().deleteParent(bill.parentCategoryId)
        assertNull(db.categoryDao().getChild(childId))
        assertNull(habits.getCategoryHabit(childId, bill.assetId))
    }

    private suspend fun fixture(): BillEntity {
        DefaultDataSeeder(db).seed(1)
        val book = db.bookDao().list().single()
        val asset = db.assetDao().list(book.id).single()
        val category = db.categoryDao().listChildren(type = 1).single()
        return BillEntity(bookId = book.id, assetId = asset.id, type = 1, amount = 1.0,
            parentCategoryId = category.parentId, childCategoryId = category.id, time = 1, createTime = 1, updateTime = 1)
    }

    private suspend fun otherAsset(bill: BillEntity): Long = db.assetDao().insert(
        checkNotNull(db.assetDao().getById(bill.assetId)).copy(id = 0, name = "备用账户"),
    )

    private fun transfer(bill: BillEntity, target: Long) = TransferEntity(bookId = bill.bookId, fromAssetId = bill.assetId,
        toAssetId = target, fromAmount = 3.0, toAmount = 3.0, time = 1, createTime = 1, updateTime = 1)
}
