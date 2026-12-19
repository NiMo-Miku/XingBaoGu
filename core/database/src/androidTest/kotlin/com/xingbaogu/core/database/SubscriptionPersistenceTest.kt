package com.xingbaogu.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.repository.RoomConfigRepository
import com.xingbaogu.core.database.repository.RoomCycleRepository
import com.xingbaogu.core.database.repository.RoomLedgerWriteRepository
import com.xingbaogu.core.database.repository.RoomSubscriptionRepository
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.Cycle
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.prediction.ManageSubscriptionsUseCase
import com.xingbaogu.domain.prediction.RunDueCyclesUseCase
import com.xingbaogu.domain.usecase.bill.SaveBillUseCase
import java.time.ZoneOffset
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class SubscriptionPersistenceTest {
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
    fun detectedSubscriptionsAreStoredAndIgnoreSurvivesRescanAndSourceDeletion() = runBlocking {
        val repo = RoomSubscriptionRepository(db)
        val draft = draft()
        val manager = ManageSubscriptionsUseCase(repo)
        val save = SaveBillUseCase(RoomLedgerWriteRepository(db), RoomConfigRepository(db))
        val first = save(draft).value()
        val second = save(draft.copy(time = 30 * DAY)).value()
        val otherFirst = save(draft.copy(amount = 40.0)).value()
        val otherSecond = save(draft.copy(amount = 40.0, time = 30 * DAY)).value()

        manager.rescan().value()
        val ignored = db.subscriptionDao().list().single { it.amount == draft.amount }
        assertEquals(60 * DAY, ignored.nextExpectTime)
        assertEquals(2, RoomSubscriptionRepository(db).listExpected(TimeRange(60 * DAY, 61 * DAY)).value().size)
        manager.setIgnored(ignored.id).value()

        val third = save(draft.copy(time = 60 * DAY)).value()
        manager.rescan().value()
        val merged = checkNotNull(db.subscriptionDao().getById(ignored.id))
        assertTrue(merged.ignored)
        assertEquals(90 * DAY, merged.nextExpectTime)
        assertEquals(40.0, manager.observe().first().value().single().amount, 0.0)
        assertTrue(repo.listExpected(TimeRange(90 * DAY, 91 * DAY)).value().isEmpty())

        listOf(first, second, third, otherFirst, otherSecond).forEach { db.billDao().deleteById(it) }
        manager.rescan().value()
        assertEquals(merged, db.subscriptionDao().list(includeIgnored = true).single())
        assertTrue(repo.observeSubscriptions().first().value().isEmpty())
    }

    @Test
    fun failedMergeRollsBackInsertedRowsAndLeavesStaleRowsIntact() = runBlocking {
        val draft = draft()
        val manager = ManageSubscriptionsUseCase(RoomSubscriptionRepository(db))
        val save = SaveBillUseCase(RoomLedgerWriteRepository(db), RoomConfigRepository(db))
        listOf(0L, 30 * DAY).forEach { save(draft.copy(time = it)).value() }
        manager.rescan().value()
        val previous = db.subscriptionDao().list().single()

        db.billDao().listInRange(draft.bookId, 0, 31 * DAY).forEach { db.billDao().deleteById(it.id) }
        listOf(0L, 30 * DAY).forEach { save(draft.copy(time = it, amount = 40.0)).value() }
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_stale_cleanup BEFORE DELETE ON subscription
            BEGIN SELECT RAISE(ABORT, 'injected cleanup failure'); END
        """.trimIndent())

        assertEquals(Result.Failure(AppError.STORAGE), manager.rescan())
        assertEquals(listOf(previous), db.subscriptionDao().list())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_stale_cleanup")
        manager.rescan().value()
        assertEquals(40.0, db.subscriptionDao().list().single().amount, 0.0)
    }

    @Test
    fun concurrentCycleRunsCommitOneBillAndNoHabitLearning() = runBlocking {
        val draft = draft()
        val childId = checkNotNull(draft.childCategoryId)
        val cycles = RoomCycleRepository(db)
        val id = cycles.save(Cycle(
            bookId = draft.bookId, type = draft.type, amount = draft.amount, assetId = draft.assetId,
            parentCategoryId = draft.parentCategoryId, childCategoryId = childId,
            rule = "FREQ=DAILY", nextTime = 0, autoCreate = true, updateTime = 0,
        )).value()
        val run = RunDueCyclesUseCase(cycles, RoomLedgerWriteRepository(db), ZoneOffset.UTC)

        val reports = coroutineScope { List(2) { async { run(0).value() } }.awaitAll() }
        assertEquals(1, reports.sumOf { it.billIds.size })
        assertEquals(1, db.billDao().listInRange(draft.bookId, 0, DAY).size)
        assertEquals(-draft.amount, checkNotNull(db.assetDao().getById(draft.assetId)).balance, 0.0)
        assertEquals(DAY, db.cycleDao().getById(id)?.nextTime)
        assertEquals(null, db.habitDao().getCategoryHabit(childId, draft.assetId))
    }

    private suspend fun draft(): BillDraft {
        DefaultDataSeeder(db).seed(1)
        val book = db.bookDao().list().single()
        val asset = db.assetDao().list(book.id).single()
        val child = db.categoryDao().listChildren(type = BillType.EXPENSE.code).single()
        return BillDraft(
            bookId = book.id, type = BillType.EXPENSE, amount = 25.0, assetId = asset.id,
            parentCategoryId = child.parentId, childCategoryId = child.id, time = 0, remark = "云存储会员",
        )
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
