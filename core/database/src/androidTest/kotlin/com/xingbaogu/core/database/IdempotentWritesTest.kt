package com.xingbaogu.core.database

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.database.entity.AssetHistoryEntity
import com.xingbaogu.core.database.entity.AssetIncomeEntity
import com.xingbaogu.core.database.entity.AssetInterestEntity
import com.xingbaogu.core.database.entity.CycleEntity
import com.xingbaogu.core.database.entity.SubscriptionEntity
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class IdempotentWritesTest {
    private lateinit var db: XingbaoguDatabase

    @Before
    fun open() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, XingbaoguDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun duplicatesAndStaleCycleProgressCannotCommitTwice() = runBlocking {
        DefaultDataSeeder(db).seed(1)
        val book = db.bookDao().list().single()
        val assetId = db.assetDao().list(book.id).single().id
        val category = db.categoryDao().listChildren(type = 1).single()
        val date = "2026-12-01"
        val income = AssetIncomeEntity(assetId = assetId, fundCode = "000001", fundName = "测试基金", lastSyncDate = null,
            lastSyncTime = 0, updateTime = 1)
        val interest = AssetInterestEntity(assetId = assetId, date = date, balance = 100.0,
            tenThousandYield = 1.0, interest = 0.01, updateTime = 1)
        val snapshot = AssetHistoryEntity(assetId = assetId, date = date, balance = 100.0, updateTime = 1)
        db.assetIncomeDao().insert(income)
        db.assetInterestDao().insert(interest)
        db.assetHistoryDao().insert(snapshot)
        assertConstraintViolation { db.assetIncomeDao().insert(income) }
        assertConstraintViolation { db.assetHistoryDao().insert(snapshot) }
        assertConstraintViolation {
            db.withTransaction {
                db.assetDao().adjustBalance(assetId, 0.01, 2)
                db.assetInterestDao().insert(interest)
            }
        }
        assertEquals(0.0, checkNotNull(db.assetDao().getById(assetId)).balance, 0.0)
        assertEquals(1, db.assetIncomeDao().listAutoSync().size)
        assertEquals(1, db.assetInterestDao().listInRange(assetId, date, "2026-12-02").size)
        assertEquals(date, db.assetHistoryDao().latestOnOrBefore(assetId, date)?.date)

        val cycle = CycleEntity(bookId = book.id, type = category.type, amount = 1.0, assetId = assetId,
            parentCategoryId = category.parentId, childCategoryId = category.id,
            rule = "FREQ=MONTHLY", nextTime = 10, updateTime = 1)
        val id = db.cycleDao().insert(cycle)
        assertEquals(id, db.cycleDao().listDue(10).single().id)
        assertEquals(1, db.cycleDao().advance(id, 10, 20, 10))
        assertEquals(0, db.cycleDao().advance(id, 10, 20, 10))
        val subscription = SubscriptionEntity(name = "订阅", amount = 5.0, cycleDays = 30,
            lastBillTime = 1, nextExpectTime = 10, confidence = 0.9, updateTime = 1)
        val subscriptionId = db.subscriptionDao().insert(subscription)
        db.subscriptionDao().setIgnored(subscriptionId, true, 2)
        assertTrue(db.subscriptionDao().listExpected(1, 20).isEmpty())
        assertTrue(db.subscriptionDao().list(includeIgnored = true).single().ignored)
    }

}

internal suspend fun assertConstraintViolation(block: suspend () -> Unit) {
    try {
        block()
        fail("Expected a database constraint violation")
    } catch (_: SQLiteConstraintException) {
        // Android SQLite reports both UNIQUE and foreign-key violations here.
    }
}
