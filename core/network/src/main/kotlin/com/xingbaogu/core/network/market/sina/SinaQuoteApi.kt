package com.xingbaogu.core.network.market.sina

import com.xingbaogu.core.network.market.MarketHttp
import com.xingbaogu.core.network.market.MarketSymbol
import com.xingbaogu.core.network.market.QuoteProvider
import com.xingbaogu.core.network.market.decodeMarket
import com.xingbaogu.core.network.market.gbkQuoteFields
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.market.model.QuoteDto
import com.xingbaogu.core.network.market.numberAt
import com.xingbaogu.core.network.market.providerTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class SinaQuoteApi(
    private val http: MarketHttp,
    private val endpoint: HttpUrl = "https://hq.sinajs.cn/".toHttpUrl(),
    private val now: () -> Long = System::currentTimeMillis,
) : QuoteProvider {
    override val source = MarketSource.SINA

    override fun supports(symbol: MarketSymbol): Boolean = symbol.mainlandTicker != null

    override suspend fun quote(symbol: MarketSymbol): QuoteDto {
        val ticker = requireNotNull(symbol.mainlandTicker)
        val url = endpoint.newBuilder().addPathSegment("list=$ticker").build()
        val bytes = http.get(url, "https://finance.sina.com.cn/", source)
        return decodeMarket(source) {
            val fields = gbkQuoteFields(bytes, "hq_str_$ticker", ',')
            val name = fields[0]
            val previous = fields.numberAt(2)
            val price = fields.numberAt(3)
            require(name.isNotBlank() && previous > 0 && price > 0)
            val percent = (price - previous) / previous * 100
            require(percent.isFinite())
            val dateTime = fields.getOrNull(31)?.let { "${fields[30]} $it" }
            QuoteDto(symbol.secid, name, price, percent, providerTime(dateTime, SINA_TIME, now), source)
        }
    }
}

private val SINA_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)
