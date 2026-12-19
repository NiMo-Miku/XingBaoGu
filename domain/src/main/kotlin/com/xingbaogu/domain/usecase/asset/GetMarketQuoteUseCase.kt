package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.Quote
import com.xingbaogu.core.model.Config
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.MarketRepository
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue

public class GetMarketQuoteUseCase public constructor(
    private val market: MarketRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public suspend operator fun invoke(symbol: String): Result<Quote> = dispatchers.ledgerCall {
        val key = symbol.trim()
        require(key.isNotEmpty())
        val quote = if (config.get().requireValue().marketAllowed) market.getQuote(key)
        else Result.Failure(AppError.NETWORK_DISABLED)
        when (quote) {
            is Result.Success -> quote.value
            is Result.Failure -> market.getCachedQuote(key).requireValue()?.copy(isStale = true)
                ?: throw LedgerFailure(quote.error)
        }
    }
}

internal val Config.marketAllowed: Boolean get() = enableNetwork && enableMarketSync
