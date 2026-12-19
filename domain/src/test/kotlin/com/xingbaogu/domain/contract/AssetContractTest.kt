package com.xingbaogu.domain.contract

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.ManualYieldInput
import com.xingbaogu.core.model.asset.Quote
import com.xingbaogu.domain.repository.MarketRepository
import com.xingbaogu.domain.usecase.asset.AssetIncomeFixture
import com.xingbaogu.domain.usecase.asset.GetMarketQuoteUseCase
import com.xingbaogu.domain.usecase.asset.ObserveAssetIncomeUseCase
import com.xingbaogu.domain.usecase.bill.success
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

internal class AssetContractTest {
    private val fixture = AssetIncomeFixture()

    @Test
    fun `bind offline with a typed code or look up a common fund`() = runTest {
        fixture.settings = fixture.settings.copy(enableNetwork = false, enableMarketSync = false)
        val useCase = fixture.bind()
        assertEquals("000539", useCase.searchCommonFunds("中银").single().fundCode)
        assertEquals("000198", useCase.searchCommonFunds("000198").single().fundCode)
        assertEquals(6, useCase.searchCommonFunds().size)
        val binding = useCase(1, " 012345 ", " ").success()
        assertEquals("012345", binding.fundName)
        assertNull(binding.lastSyncDate)
        assertEquals(Result.Failure(AppError.VALIDATION), useCase(1, "bad code", "fund"))
        assertEquals(Result.Failure(AppError.CONFLICT), useCase(12, "000539", "fund"))
    }

    @Test
    fun `editing same code preserves progress and switching clears old history without changing balance`() = runTest {
        val useCase = fixture.bind()
        val binding = useCase(1, "000539", "old").success().copy(lastSyncDate = "2026-12-01", lastYield = 1.0)
        fixture.state = fixture.state.copy(bindings = mapOf(1L to binding))
        fixture.manual()(ManualYieldInput(1, "2026-12-01", 1.0)).success()
        assertEquals("2026-12-01", useCase(1, "000539", "edited", false).success().lastSyncDate)
        assertEquals(1, fixture.state.interest.size)
        val initial = fixture.state
        fixture.failSave = true
        assertEquals(Result.Failure(AppError.STORAGE), useCase(1, "000198", "new"))
        assertEquals(initial, fixture.state)
        fixture.failSave = false
        val switched = useCase(1, "000198", "new").success()
        assertEquals("2026-12-02", switched.lastSyncDate)
        assertNull(switched.lastYield)
        assertEquals(emptyList<Any>(), fixture.state.interest)
        assertEquals(emptyList<Any>(), fixture.state.history)
        assertEquals(initial.assets, fixture.state.assets)
    }

    @Test
    fun `offline manual yield is precise and duplicates are idempotent`() = runTest {
        val useCase = fixture.manual()
        val asset = fixture.state.assets.getValue(1).copy(balance = 7296.60)
        fixture.state = fixture.state.copy(assets = mapOf(1L to asset))
        fixture.settings = fixture.settings.copy(enableNetwork = false)
        val input = ManualYieldInput(1, "2026-11-29", 0.2433)
        val posted = useCase(input).success()
        assertEquals(0.177526278, posted.interest, 1e-10)
        val duplicate = useCase(input).success()
        val summary = fixture.state.bills.single()
        assertEquals(posted.interest, summary.amount, 1e-10)
        assertEquals(posted.copy(billId = summary.id), duplicate)
        assertEquals(duplicate, fixture.state.interest.single())
        assertEquals(Result.Failure(AppError.CONFLICT), useCase(input.copy(tenThousandYield = 1.0)))
        assertEquals(Result.Failure(AppError.VALIDATION), useCase(input.copy(tenThousandYield = 5.01)))
        assertEquals(Result.Failure(AppError.VALIDATION), useCase(input.copy(date = "2026-12-03")))
        assertEquals(Result.Failure(AppError.VALIDATION), useCase(input.copy(date = "2026-11-31")))
        assertEquals(Result.Failure(AppError.CONFLICT), useCase(input.copy(assetId = 2)))
        assertEquals(7296.60 + posted.interest, fixture.state.assets.getValue(1).balance)
    }

    @Test
    fun `observation exposes the binding and half open ranges`() = runTest {
        val binding = fixture.bind()(1, "000539", "fund").success()
        val posted = fixture.manual()(ManualYieldInput(1, "2026-12-01", 1.0)).success()
        fixture.manual()(ManualYieldInput(1, "2026-12-02", 1.0)).success()
        val useCase = ObserveAssetIncomeUseCase(fixture)
        val result = useCase(1, "2026-12-01", "2026-12-02").first().success()
        assertEquals(binding, result.binding)
        assertEquals(2, fixture.state.bills.size)
        assertEquals(listOf(posted.copy(billId = fixture.state.interest.first().billId)), result.interest)
        assertEquals(10_002.0001, fixture.state.assets.getValue(1).balance, 1e-8)
        assertEquals(10_001.0, result.balanceHistory.single().balance)
        assertEquals(Result.Failure(AppError.VALIDATION), useCase(1, "2026-12-02", "2026-12-02").first())
    }

    @Test
    fun `quote respects switches and falls back to timestamped local cache`() = runTest {
        val market = mockk<MarketRepository>()
        val quote = Quote("1.000001", "index", 1.0, 0.0, 42, "test")
        coEvery { market.getQuote(quote.symbol) } returns Result.Success(quote)
        coEvery { market.getCachedQuote(quote.symbol) } returns Result.Success(quote)
        val useCase = GetMarketQuoteUseCase(market, fixture.config)
        assertEquals(quote, useCase(" ${quote.symbol} ").success())
        coEvery { market.getQuote(quote.symbol) } returns Result.Failure(AppError.TIMEOUT)
        assertEquals(quote.copy(isStale = true), useCase(quote.symbol).success())
        fixture.settings = fixture.settings.copy(enableMarketSync = false)
        assertEquals(quote.copy(isStale = true), useCase(quote.symbol).success())
        coVerify(exactly = 2) { market.getQuote(quote.symbol) }
        coEvery { market.getCachedQuote(quote.symbol) } returns Result.Success(null)
        assertEquals(Result.Failure(AppError.NETWORK_DISABLED), useCase(quote.symbol))
        assertEquals(Result.Failure(AppError.VALIDATION), useCase(" "))
    }

    @Test
    fun `cancellation from the market propagates`() = runTest {
        val market = mockk<MarketRepository>()
        coEvery { market.getQuote(any()) } throws CancellationException("cancel")
        val useCase = GetMarketQuoteUseCase(market, fixture.config)
        assertThrows<CancellationException> { useCase("1.000001") }
        coVerify(exactly = 0) { market.getCachedQuote(any()) }
    }
}
