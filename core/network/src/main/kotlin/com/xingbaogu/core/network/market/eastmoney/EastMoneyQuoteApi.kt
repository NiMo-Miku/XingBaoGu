package com.xingbaogu.core.network.market.eastmoney

import com.xingbaogu.core.network.market.MarketHttp
import com.xingbaogu.core.network.market.MarketSymbol
import com.xingbaogu.core.network.market.QuoteProvider
import com.xingbaogu.core.network.market.decodeMarket
import com.xingbaogu.core.network.market.marketJson
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.market.model.QuoteDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class EastMoneyQuoteApi(
    private val http: MarketHttp,
    private val endpoint: HttpUrl = "https://push2.eastmoney.com/api/qt/stock/get".toHttpUrl(),
    private val now: () -> Long = System::currentTimeMillis,
) : QuoteProvider {
    override val source = MarketSource.EAST_MONEY

    override fun supports(symbol: MarketSymbol): Boolean = true

    override suspend fun quote(symbol: MarketSymbol): QuoteDto {
        val url = endpoint.newBuilder().addQueryParameter("secid", symbol.secid)
            .addQueryParameter("fields", "f43,f57,f58,f59,f124,f170").build()
        val bytes = http.get(url, EAST_MONEY_QUOTE_REFERER, source)
        return decodeMarket(source) {
            val payload = bytes.decodeToString(throwOnInvalidSequence = true)
            val envelope = marketJson.decodeFromString<QuoteEnvelope>(payload)
            require(envelope.status == 0)
            val data = requireNotNull(envelope.data)
            require(data.code.equals(symbol.code, ignoreCase = true) && data.name.isNotBlank())
            require(data.price >= 0 && data.price.isFinite() && data.percent.isFinite())
            val precision = data.precision ?: defaultPrecision(symbol)
            require(precision in 0..8)
            val timestamp = data.epochSeconds?.takeIf { it in 1..253_402_300_799 }?.times(1000) ?: now()
            QuoteDto(symbol.secid, data.name, data.price / SCALE[precision], data.percent / 100, timestamp, source)
        }
    }

    private fun defaultPrecision(symbol: MarketSymbol): Int = when {
        symbol.secid.startsWith("119.") || symbol.secid.startsWith("133.") -> 4
        symbol.secid.startsWith("0.1") || symbol.secid.startsWith("1.5") -> 3
        else -> 2
    }

    private companion object {
        val SCALE = doubleArrayOf(1.0, 10.0, 100.0, 1_000.0, 10_000.0, 100_000.0, 1_000_000.0, 10_000_000.0, 100_000_000.0)
    }
}

internal const val EAST_MONEY_QUOTE_REFERER = "https://quote.eastmoney.com/"

@Serializable
private data class QuoteEnvelope(@SerialName("rc") val status: Int = 0, val data: EastMoneyQuote? = null)

@Serializable
private data class EastMoneyQuote(
    @SerialName("f43") val price: Double,
    @SerialName("f57") val code: String,
    @SerialName("f58") val name: String,
    @SerialName("f59") val precision: Int? = null,
    @SerialName("f124") val epochSeconds: Long? = null,
    @SerialName("f170") val percent: Double,
)
