package com.xingbaogu.core.network.market.tencent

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

internal class TencentQuoteApi(
    private val http: MarketHttp,
    private val endpoint: HttpUrl = "https://qt.gtimg.cn/".toHttpUrl(),
    private val now: () -> Long = System::currentTimeMillis,
) : QuoteProvider {
    override val source = MarketSource.TENCENT

    override fun supports(symbol: MarketSymbol): Boolean = symbol.mainlandTicker != null

    override suspend fun quote(symbol: MarketSymbol): QuoteDto {
        val ticker = requireNotNull(symbol.mainlandTicker)
        val url = endpoint.newBuilder().addQueryParameter("q", ticker).build()
        val bytes = http.get(url, "https://gu.qq.com/", source)
        return decodeMarket(source) {
            val fields = gbkQuoteFields(bytes, "v_$ticker", '~')
            val price = fields.numberAt(3)
            val name = fields[1]
            require(fields[2] == symbol.code && name.isNotBlank() && price > 0)
            val percent = if (fields.getOrNull(32).isNullOrBlank()) {
                val previous = fields.numberAt(4)
                require(previous > 0)
                (price - previous) / previous * 100
            } else fields.numberAt(32)
            require(percent.isFinite())
            val timestamp = providerTime(fields.getOrNull(30), TENCENT_TIME, now)
            QuoteDto(symbol.secid, name, price, percent, timestamp, source)
        }
    }
}

private val TENCENT_TIME = DateTimeFormatter.ofPattern("uuuuMMddHHmmss").withResolverStyle(ResolverStyle.STRICT)
