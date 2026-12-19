package com.xingbaogu.core.network.market

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.NetworkPurpose
import com.xingbaogu.core.network.expectNetworkFailure
import com.xingbaogu.core.network.market.model.FundInfoDto
import com.xingbaogu.core.network.market.model.FundValueKind
import com.xingbaogu.core.network.market.model.FundYieldDto
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.market.model.MarketSymbolGroup
import com.xingbaogu.core.network.market.model.QuoteDto
import com.xingbaogu.domain.repository.MarketRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MarketRepositoryAdapterTest {
    private val api = StubMarketApi()
    private val repository: MarketRepository = MarketRepositoryAdapter(api)

    @Test
    fun `inclusive dates reach the API and the resulting yield dates are unchanged`() = runBlocking {
        val from = LocalDate(2026, 11, 29)
        val to = LocalDate(2026, 12, 1)
        val values = repository.getFundYields("000539", from.toString(), to.toString()).value()
        assertEquals(listOf(from to to), api.ranges)
        val row = values.single()
        assertEquals(from.toString(), row.date)
        assertEquals("000539", row.fundCode)
        assertEquals(0.2433, row.tenThousandYield)
        assertEquals("EAST_MONEY", row.source)
        assertEquals(Result.Failure(AppError.VALIDATION), repository.getFundYields("000539", "bad", to.toString()))
        assertEquals(1, api.ranges.size)
        repository.getFundYields("000539", null, to.toString()).value()
        assertEquals(null to to, api.ranges.last())
    }

    @Test
    fun `fund kind determines the money market flag`() = runBlocking {
        assertTrue(repository.getFundInfo("000539").value().isMoneyMarket)
        api.kind = FundValueKind.NAV
        assertEquals(false, repository.getFundInfo("000539").value().isMoneyMarket)
    }

    @Test
    fun `cache lookup uses canonical symbol with original timestamp and no API calls`() = runBlocking {
        assertEquals(null, repository.getCachedQuote("sh000001").value())
        val fresh = repository.getQuote("SH000001").value()
        api.quote = api.quote.copy(timestamp = 18, isStale = true)
        assertTrue(repository.getQuote("1.000001").value().isStale)
        assertEquals(fresh.copy(isStale = true), repository.getCachedQuote("sh000001").value())
        assertEquals(listOf("1.000001", "1.000001"), api.symbols)
    }

    @Test
    fun `errors map to domain categories and cancellation escapes`() = runBlocking {
        val cases = listOf(
            NetworkException.Disabled(NetworkPurpose.MARKET) to AppError.NETWORK_DISABLED,
            MarketException.Timeout(MarketSource.SINA) to AppError.TIMEOUT,
            MarketException.InvalidResponse(MarketSource.EAST_MONEY) to AppError.CORRUPT_DATA,
            MarketException.UnsupportedFundType() to AppError.UNSUPPORTED_FORMAT,
            MarketException.Transport(MarketSource.EAST_MONEY) to AppError.NETWORK,
        )
        for ((exception, error) in cases) {
            api.failure = exception
            assertEquals(Result.Failure(error), repository.getQuote("sh000001"))
        }
        api.failure = CancellationException("cancelled")
        assertEquals("cancelled", expectNetworkFailure<CancellationException> { repository.getQuote("sh000001") }.message)
    }
}

private class StubMarketApi : MarketApi {
    val ranges = mutableListOf<Pair<LocalDate?, LocalDate>>()
    val symbols = mutableListOf<String>()
    var kind = FundValueKind.TEN_THOUSAND_YIELD
    var quote = QuoteDto("1.000001", "Index", 100.0, 0.1, 42L, MarketSource.TENCENT)
    var failure: Exception? = null

    override suspend fun getFundYields(code: String, from: LocalDate?, to: LocalDate): List<FundYieldDto> {
        ranges += from to to
        return listOf(FundYieldDto(from ?: to, 0.2433))
    }

    override suspend fun getFundInfo(code: String) = FundInfoDto(code, "Fund", kind, null, null)

    override suspend fun quote(symbol: String): QuoteDto {
        symbols += symbol
        failure?.let { throw it }
        return quote
    }

    override suspend fun listSymbols(group: MarketSymbolGroup, page: Int): Nothing = error("Unexpected symbol search")
}

private fun <T> Result<T>.value(): T = (this as Result.Success<T>).value
