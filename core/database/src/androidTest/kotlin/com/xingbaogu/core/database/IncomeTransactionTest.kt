package com.xingbaogu.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.repository.RoomAssetRepository
import com.xingbaogu.core.database.repository.RoomConfigRepository
import com.xingbaogu.core.database.repository.RoomIncomeRepository
import com.xingbaogu.core.database.repository.RoomLedgerWriteRepository
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.asset.FundInfo
import com.xingbaogu.core.model.asset.FundYield
import com.xingbaogu.core.model.asset.ManualYieldInput
import com.xingbaogu.core.model.asset.Quote
import com.xingbaogu.core.model.asset.SyncTrigger
import com.xingbaogu.domain.repository.MarketRepository
import com.xingbaogu.domain.usecase.asset.ManageIncomeBindingUseCase
import com.xingbaogu.domain.usecase.asset.ObserveAssetIncomeUseCase
import com.xingbaogu.domain.usecase.asset.RecordManualYieldUseCase
import com.xingbaogu.domain.usecase.asset.SyncFundIncomeUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
internal class IncomeTransactionTest {
    private lateinit var db: XingbaoguDatabase
    private val clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC)
    private val yesterday = "2026-12-02"

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, XingbaoguDatabase::class.java,
        ).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun progressWriteFailureRollsBackIncomeBalanceAndSnapshot() = runBlocking {
        val assetId = seed()
        val repository = RoomIncomeRepository(db)
        val useCase = sync(onlyYesterday())
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_progress BEFORE UPDATE OF lastSyncDate ON asset_income
            BEGIN SELECT RAISE(ABORT, 'injected sync failure'); END
        """.trimIndent())
        assertEquals(Result.Failure(AppError.STORAGE), useCase(assetId, SyncTrigger.MANUAL))
        assertNull(repository.getBinding(assetId).value()?.lastSyncDate)
        assertNull(db.assetInterestDao().getForDate(assetId, yesterday))
        assertNull(db.assetHistoryDao().getForDate(assetId, yesterday))
        assertEquals(10_000.0, balance(assetId), 0.0)

        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_progress")
        assertEquals(1, useCase(assetId, SyncTrigger.MANUAL).value().results.single().syncedDays)
        assertEquals(yesterday, repository.getBinding(assetId).value()?.lastSyncDate)
        assertEquals(10_001.0, balance(assetId), 0.0)
    }

    @Test
    fun concurrentSyncWithSameFetchedWindowPostsOnce() = runBlocking {
        val assetId = seed()
        val fetches = AtomicInteger()
        val fetching = CompletableDeferred<Unit>()
        val useCase = sync(onlyYesterday {
            if (fetches.incrementAndGet() == 2) fetching.complete(Unit)
            withTimeout(5_000) { fetching.await() }
        })
        val first = async { useCase(assetId, SyncTrigger.MANUAL).value().results.single().syncedDays }
        val second = async { useCase(assetId, SyncTrigger.MANUAL).value().results.single().syncedDays }
        assertEquals(listOf(0, 1), listOf(first.await(), second.await()).sorted())
        assertEquals(2, fetches.get())
        val details = ObserveAssetIncomeUseCase(RoomIncomeRepository(db))(assetId, yesterday, "2026-12-03").first().value()
        assertEquals(yesterday, details.binding?.lastSyncDate)
        assertEquals(1.0, details.interest.single().interest, 0.0)
        assertEquals(10_001.0, details.balanceHistory.single().balance, 0.0)
        assertEquals(10_001.0, balance(assetId), 0.0)
    }

    @Test
    fun manualYieldAndBindingChangeAreVisibleInRoom() = runBlocking {
        val assetId = seed()
        val ledger = RoomLedgerWriteRepository(db)
        val manual = RecordManualYieldUseCase(ledger, clock = clock)
        val input = ManualYieldInput(assetId, yesterday, 1.0)
        assertEquals(manual(input).value(), manual(input).value())
        val useCase = sync(onlyYesterday())
        assertEquals(0, useCase(assetId, SyncTrigger.MANUAL).value().results.single().syncedDays)
        ManageIncomeBindingUseCase(ledger, clock = clock)(assetId, "000198", "replacement").value()
        assertNull(db.assetInterestDao().getForDate(assetId, yesterday))
        assertNull(db.assetHistoryDao().getForDate(assetId, yesterday))
        assertEquals(10_001.0, balance(assetId), 0.0)
    }

    @Test
    fun manualBalanceChangeDuringFetchInvalidatesTheOldWindow() = runBlocking {
        val assetId = seed()
        val useCase = sync(onlyYesterday {
            RoomAssetRepository(db, ZoneOffset.UTC).setBalance(assetId, 20_000.0, clock.millis()).value()
        })
        val result = useCase(assetId, SyncTrigger.MANUAL).value().results.single()
        assertEquals(0, result.syncedDays)
        assertNull(db.assetInterestDao().getForDate(assetId, yesterday))
        assertEquals(yesterday, RoomIncomeRepository(db).getBinding(assetId).value()?.lastSyncDate)
        assertEquals(20_000.0, balance(assetId), 0.0)
    }

    private suspend fun seed(): Long {
        DefaultDataSeeder(db).seed(1)
        val book = db.bookDao().list().single()
        val assetId = db.assetDao().list(book.id).single().id
        RoomAssetRepository(db, ZoneOffset.UTC).setBalance(assetId, 10_000.0, 2).value()
        RoomConfigRepository(db).update { it.copy(enableNetwork = true, enableMarketSync = true) }.value()
        ManageIncomeBindingUseCase(RoomLedgerWriteRepository(db), clock = clock)(assetId, "000539", "fund").value()
        return assetId
    }

    private suspend fun balance(assetId: Long) = checkNotNull(db.assetDao().getById(assetId)).balance

    private fun sync(market: MarketRepository) = SyncFundIncomeUseCase(RoomIncomeRepository(db),
        RoomLedgerWriteRepository(db), market, RoomConfigRepository(db), clock = clock)

    private fun onlyYesterday(beforeResponse: suspend () -> Unit = {}): MarketRepository = object : MarketRepository {
        override suspend fun getFundYields(code: String, from: String?, to: String): Result<List<FundYield>> {
            beforeResponse()
            return Result.Success(listOf(FundYield(code, to, 1.0, "test")))
        }
        override suspend fun getFundInfo(code: String): Result<FundInfo> = error("Unexpected fund request")
        override suspend fun getQuote(symbol: String): Result<Quote> = error("Unexpected quote request")
        override suspend fun getCachedQuote(symbol: String): Result<Quote?> = error("Unexpected cache lookup")
    }

    private fun <T> Result<T>.value(): T = (this as Result.Success<T>).value
}
