package com.xingbaogu.core.network.market.eastmoney

import com.xingbaogu.core.network.market.MarketHttp
import com.xingbaogu.core.network.market.MarketSymbol
import com.xingbaogu.core.network.market.decodeMarket
import com.xingbaogu.core.network.market.marketJson
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.market.model.MarketSymbolDto
import com.xingbaogu.core.network.market.model.MarketSymbolGroup
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class EastMoneySymbolSearch(
    private val http: MarketHttp,
    private val endpoint: HttpUrl = "https://push2.eastmoney.com/api/qt/clist/get".toHttpUrl(),
) {
    suspend fun list(group: MarketSymbolGroup, page: Int): List<MarketSymbolDto> {
        require(page >= 1) { "Market page must be positive" }
        val filter = when (group) {
            MarketSymbolGroup.GOLD -> "m:118"
            MarketSymbolGroup.FOREIGN_EXCHANGE -> "m:119"
            MarketSymbolGroup.EXCHANGE_TRADED_FUND -> "b:MK0021"
        }
        val url = endpoint.newBuilder().apply {
            addQueryParameter("pn", page.toString())
            addQueryParameter("pz", "20")
            addQueryParameter("po", "1")
            addQueryParameter("np", "1")
            addQueryParameter("fltt", "2")
            addQueryParameter("invt", "2")
            addQueryParameter("fid", "f3")
            addQueryParameter("fs", filter)
            addQueryParameter("fields", "f12,f13,f14")
        }.build()
        val payload = http.get(url, EAST_MONEY_QUOTE_REFERER)
        return decodeMarket(MarketSource.EAST_MONEY) {
            val envelope = marketJson.decodeFromString<SymbolEnvelope>(payload.decodeToString(throwOnInvalidSequence = true))
            require(envelope.status == 0)
            envelope.data?.rows.orEmpty().map { row ->
                require(row.name.isNotBlank())
                MarketSymbolDto(MarketSymbol.parse("${row.market}.${row.code}").secid, row.name)
            }
        }
    }
}

@Serializable
private data class SymbolEnvelope(@SerialName("rc") val status: Int, val data: SymbolRows?)

@Serializable
private data class SymbolRows(@SerialName("diff") val rows: List<SymbolRow>? = null)

@Serializable
private data class SymbolRow(
    @SerialName("f12") val code: String,
    @SerialName("f13") val market: Int,
    @SerialName("f14") val name: String,
)
