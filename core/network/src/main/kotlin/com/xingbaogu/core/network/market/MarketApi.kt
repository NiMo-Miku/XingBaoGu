package com.xingbaogu.core.network.market

import com.xingbaogu.core.network.DefaultNetworkAccessGate
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.market.eastmoney.EastMoneyFundApi
import com.xingbaogu.core.network.market.eastmoney.EastMoneyQuoteApi
import com.xingbaogu.core.network.market.eastmoney.EastMoneySymbolSearch
import com.xingbaogu.core.network.market.model.FundInfoDto
import com.xingbaogu.core.network.market.model.FundYieldDto
import com.xingbaogu.core.network.market.model.MarketSymbolDto
import com.xingbaogu.core.network.market.model.MarketSymbolGroup
import com.xingbaogu.core.network.market.model.QuoteDto
import com.xingbaogu.core.network.market.sina.SinaQuoteApi
import com.xingbaogu.core.network.market.tencent.TencentQuoteApi
import kotlinx.datetime.LocalDate

public interface MarketApi {
    /** Money-market yields per 10,000 units in the inclusive date range. */
    public suspend fun getFundYields(code: String, from: LocalDate?, to: LocalDate): List<FundYieldDto>

    public suspend fun getFundInfo(code: String): FundInfoDto
    public suspend fun searchFunds(query: String): List<FundInfoDto> = emptyList()

    /** Accepts an East Money secid, or a sh/sz-prefixed six-digit code. */
    public suspend fun quote(symbol: String): QuoteDto

    /** Lists one page of candidate symbols for the requested market group. */
    public suspend fun listSymbols(group: MarketSymbolGroup, page: Int = 1): List<MarketSymbolDto>

    public companion object {
        public fun create(gate: NetworkAccessGate = DefaultNetworkAccessGate()): MarketApi {
            val http = MarketHttp(gate)
            val funds = EastMoneyFundApi(http)
            val quotes = MarketFallback(listOf(EastMoneyQuoteApi(http), SinaQuoteApi(http), TencentQuoteApi(http)))
            val symbols = EastMoneySymbolSearch(http)
            return object : MarketApi {
                override suspend fun getFundYields(code: String, from: LocalDate?, to: LocalDate): List<FundYieldDto> =
                    funds.getFundYields(code, from, to)

                override suspend fun getFundInfo(code: String): FundInfoDto = funds.getFundInfo(code)
                override suspend fun searchFunds(query: String): List<FundInfoDto> = funds.searchFunds(query)

                override suspend fun quote(symbol: String): QuoteDto = quotes.quote(symbol)

                override suspend fun listSymbols(group: MarketSymbolGroup, page: Int): List<MarketSymbolDto> =
                    symbols.list(group, page)
            }
        }
    }
}
