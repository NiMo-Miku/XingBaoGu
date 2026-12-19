package com.xingbaogu.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.entity.BillEntity
import com.xingbaogu.core.database.entity.BudgetEntity
import com.xingbaogu.core.database.entity.CategoryAccountHabitEntity
import com.xingbaogu.core.database.entity.CycleEntity
import com.xingbaogu.core.database.entity.SubscriptionEntity
import com.xingbaogu.core.database.repository.RoomLedgerWriteRepository
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.DebtKind
import com.xingbaogu.domain.usecase.debt.DebtDraft
import com.xingbaogu.domain.usecase.debt.SaveDebtUseCase
import com.xingbaogu.domain.usecase.settings.MigrateCategoryUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class CategoryMigrationRegressionTest {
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
    fun freshAndResetLedgersContainAllSystemCategories() = runBlocking {
        val seeder = DefaultDataSeeder(db)
        seeder.seed(1)
        repeat(2) { iteration ->
            val hidden = db.categoryDao().listParents(includeHidden = true).filter { it.hide }
            assertEquals(6, hidden.size)
            hidden.forEach { parent ->
                assertEquals(1, db.categoryDao().listChildren(parent.id, includeHidden = true).count { it.hide })
            }
            val asset = db.assetDao().list(db.bookDao().list().single().id).first()
            val ledger = RoomLedgerWriteRepository(db)
            assertTrue(SaveDebtUseCase(ledger)(DebtDraft(asset.bookId, DebtKind.LEND, "测试", 1.0, 1, null, asset.id)) is Result.Success)
            if (iteration == 0) seeder.resetLedger(2)
        }
        val count = db.categoryDao().listChildren(includeHidden = true).size
        seeder.seed(3)
        assertEquals(count, db.categoryDao().listChildren(includeHidden = true).size)
    }

    @Test
    fun emptyMigrationDoesNotCreateCarrierCategories() = runBlocking {
        DefaultDataSeeder(db).seed(1)
        val parents = db.categoryDao().listParents(type = 1)
        val count = db.categoryDao().listChildren(includeHidden = true).size
        assertTrue(MigrateCategoryUseCase(RoomLedgerWriteRepository(db))(parents[0].id, null, parents[1].id, null) is Result.Success)
        assertEquals(count, db.categoryDao().listChildren(includeHidden = true).size)
    }

    @Test
    fun childMigrationMergesMatchingAccountsAndKeepsOtherTargetHabits() = runBlocking {
        DefaultDataSeeder(db).seed(1)
        val source = db.categoryDao().listChildren(type = 1).first()
        val target = db.categoryDao().listChildren(type = 1).first { it.parentId != source.parentId }
        val assets = db.assetDao().list(db.bookDao().list().single().id)
        val sourceHabit = CategoryAccountHabitEntity(source.id, assets[0].id, 2, 10, 0.4, 10)
        val targetOnly = CategoryAccountHabitEntity(target.id, assets[1].id, 7, 9, 0.8, 9)
        db.habitDao().upsertCategoryHabit(sourceHabit)
        db.habitDao().upsertCategoryHabit(sourceHabit.copy(categoryId = target.id, useCount = 3))
        db.habitDao().upsertCategoryHabit(targetOnly)
        assertTrue(MigrateCategoryUseCase(RoomLedgerWriteRepository(db))(source.parentId, source.id, target.parentId, target.id) is Result.Success)
        assertNull(db.habitDao().getCategoryHabit(source.id, assets[0].id))
        assertEquals(5, db.habitDao().getCategoryHabit(target.id, assets[0].id)?.useCount)
        assertEquals(targetOnly, db.habitDao().getCategoryHabit(target.id, assets[1].id))
        assertTrue(MigrateCategoryUseCase(RoomLedgerWriteRepository(db))(source.parentId, source.id, target.parentId, target.id) is Result.Success)
        assertEquals(targetOnly, db.habitDao().getCategoryHabit(target.id, assets[1].id))
    }

    @Test
    fun parentMigrationMovesCyclesSubscriptionsBudgetsAndHabitsTogether() = runBlocking {
        DefaultDataSeeder(db).seed(1)
        val children = db.categoryDao().listChildren(type = 1)
        val source = children.first()
        val second = children.first { it.parentId == source.parentId && it.id != source.id }
        val target = children.first { it.parentId != source.parentId }
        val book = db.bookDao().list().single().id
        val asset = db.assetDao().list(book).first().id
        val billId = db.billDao().insert(BillEntity(bookId = book, type = 1, amount = 10.0, assetId = asset,
            parentCategoryId = source.parentId, childCategoryId = source.id, time = 1, createTime = 1, updateTime = 1))
        val cycleId = db.cycleDao().insert(CycleEntity(bookId = book, type = 1, amount = 10.0, assetId = asset,
            parentCategoryId = source.parentId, childCategoryId = second.id, rule = "FREQ=DAILY", nextTime = 1, updateTime = 1))
        val subscriptionId = db.subscriptionDao().insert(SubscriptionEntity(name = "订阅", amount = 10.0, cycleDays = 30,
            categoryId = source.id, lastBillTime = 1, nextExpectTime = 2, confidence = 1.0, updateTime = 1))
        db.budgetDao().insert(BudgetEntity(bookId = book, type = 1, categoryId = source.parentId, amount = 100.0, month = "2026-12", updateTime = 1))
        db.habitDao().upsertCategoryHabit(CategoryAccountHabitEntity(second.id, asset, 2, 1, 1.0, 1))
        val migrate = MigrateCategoryUseCase(RoomLedgerWriteRepository(db))
        assertTrue(migrate(source.parentId, null, target.parentId, null) is Result.Success)
        val carrier = db.categoryDao().listChildren(target.parentId).single { it.name == "未细分" }
        val bill = checkNotNull(db.billDao().getById(billId))
        assertEquals(target.parentId, bill.parentCategoryId)
        assertNull(bill.childCategoryId)
        assertEquals(carrier.id, db.cycleDao().getById(cycleId)?.childCategoryId)
        assertEquals(carrier.id, db.subscriptionDao().getById(subscriptionId)?.categoryId)
        assertEquals(2, db.habitDao().getCategoryHabit(carrier.id, asset)?.useCount)
        assertEquals(target.parentId, db.budgetDao().listForMonth(book, "2026-12").single().categoryId)
        assertFalse(db.categoryDao().parentHasReferences(source.parentId))
        assertTrue(migrate(target.parentId, carrier.id, source.parentId, source.id) is Result.Success)
        assertEquals(source.id, db.subscriptionDao().getById(subscriptionId)?.categoryId)
        assertEquals(source.id, db.cycleDao().getById(cycleId)?.childCategoryId)
    }

    @Test
    fun failedMigrationRollsBackEveryTable() = runBlocking {
        DefaultDataSeeder(db).seed(1)
        val source = db.categoryDao().listChildren(type = 1).first()
        val target = db.categoryDao().listChildren(type = 1).first { it.parentId != source.parentId }
        val book = db.bookDao().list().single().id
        val asset = db.assetDao().list(book).first().id
        val billId = db.billDao().insert(BillEntity(bookId = book, type = 1, amount = 1.0, assetId = asset,
            parentCategoryId = source.parentId, childCategoryId = source.id, time = 1, createTime = 1, updateTime = 1))
        db.subscriptionDao().insert(SubscriptionEntity(name = "订阅", amount = 1.0, cycleDays = 30,
            categoryId = source.id, lastBillTime = 1, nextExpectTime = 2, confidence = 1.0, updateTime = 1))
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_migration BEFORE UPDATE ON subscription BEGIN SELECT RAISE(ABORT, 'failed'); END")
        assertTrue(MigrateCategoryUseCase(RoomLedgerWriteRepository(db))(source.parentId, source.id, target.parentId, target.id) is Result.Failure)
        assertEquals(source.id, db.billDao().getById(billId)?.childCategoryId)
    }
}
