package com.xingbaogu.core.network.market

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.core.model.asset.FundInfo
import com.xingbaogu.core.model.asset.FundYield
import com.xingbaogu.core.model.asset.Quote
import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.market.model.FundValueKind
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.market.model.QuoteDto
import com.xingbaogu.domain.repository.MarketRepository
import kotlinx.datetime.LocalDate

public class MarketRepositoryAdapter public constructor(private val api: MarketApi) : MarketRepository {
    private val cache = LinkedHashMap<String, Quote>(16, 0.75f, true)

    override suspend fun getFundYields(code: String, from: String?, to: String): Result<List<FundYield>> = marketResult {
        api.getFundYields(code, from?.let { LocalDate.parse(it) }, LocalDate.parse(to)).map {
            FundYield(code, it.date.toString(), it.tenThousandYield, MarketSource.EAST_MONEY.name)
        }
    }

    override suspend fun getFundInfo(code: String): Result<FundInfo> = marketResult {
        val info = api.getFundInfo(code)
        FundInfo(info.code, info.name, info.valueKind == FundValueKind.TEN_THOUSAND_YIELD, MarketSource.EAST_MONEY.name)
    }

    override suspend fun searchFunds(query: String): Result<List<FundInfo>> = marketResult {
        api.searchFunds(query).map {
            FundInfo(it.code, it.name, it.valueKind == FundValueKind.TEN_THOUSAND_YIELD, MarketSource.EAST_MONEY.name)
        }
    }

    override suspend fun getQuote(symbol: String): Result<Quote> = marketResult {
        val key = MarketSymbol.parse(symbol).secid
        val quote = api.quote(key).toModel()
        synchronized(cache) {
            val previous = cache[key]
            if (previous == null || quote.timestamp >= previous.timestamp) cache[key] = quote
            if (cache.size > MAX_CACHED_QUOTES) cache.remove(cache.keys.first())
        }
        quote
    }

    override suspend fun getCachedQuote(symbol: String): Result<Quote?> = marketResult {
        val key = MarketSymbol.parse(symbol).secid
        synchronized(cache) { cache[key] }?.copy(isStale = true)
    }

    private companion object {
        const val MAX_CACHED_QUOTES = 256
    }
}

private fun QuoteDto.toModel(): Quote = Quote(symbol, name, price, changePercent, timestamp, source.name, isStale)

private inline fun <T> marketResult(block: () -> T): Result<T> = resultOf({ failure ->
    when (failure) {
        is IllegalArgumentException -> AppError.VALIDATION
        is NetworkException.Disabled -> AppError.NETWORK_DISABLED
        is NetworkException.Timeout, is MarketException.Timeout -> AppError.TIMEOUT
        is MarketException.InvalidResponse -> AppError.CORRUPT_DATA
        is MarketException.UnsupportedFundType -> AppError.UNSUPPORTED_FORMAT
        is MarketException.Unavailable -> if (failure.budgetExhausted ||
            failure.failures.isNotEmpty() && failure.failures.all { it is MarketException.Timeout }
        ) AppError.TIMEOUT else AppError.NETWORK
        else -> AppError.NETWORK
    }
}, block)
