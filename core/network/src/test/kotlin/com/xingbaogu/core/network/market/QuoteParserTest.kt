package com.xingbaogu.core.network.market

import com.xingbaogu.core.network.HttpClientProvider
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.expectNetworkFailure
import com.xingbaogu.core.network.market.eastmoney.EastMoneyQuoteApi
import com.xingbaogu.core.network.market.eastmoney.EastMoneySymbolSearch
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.market.model.MarketSymbolDto
import com.xingbaogu.core.network.market.model.MarketSymbolGroup
import com.xingbaogu.core.network.market.sina.SinaQuoteApi
import com.xingbaogu.core.network.market.tencent.TencentQuoteApi
import java.net.Proxy
import java.nio.charset.Charset
import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuoteParserTest {
    @Test
    fun `East Money lists symbols usable by the quote API`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"rc":0,"data":{"diff":[{"f12":"au9999","f13":118,"f14":"黄金9999"}]}}"""))
            val api = EastMoneySymbolSearch(localMarketHttp(), server.url("/clist/get"))
            assertEquals(listOf(MarketSymbolDto("118.au9999", "黄金9999")), api.list(MarketSymbolGroup.GOLD, 2))
            val url = checkNotNull(server.takeRequest().requestUrl)
            assertEquals("2", url.queryParameter("pn"))
            assertEquals("m:118", url.queryParameter("fs"))
            assertEquals("f12,f13,f14", url.queryParameter("fields"))
        }
    }

    @Test
    fun `East Money scales index quotes and percent and uses the supplied quote time`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(fixtureResponse("eastmoney-index.json"))
            val api = EastMoneyQuoteApi(localMarketHttp(), server.url("/stock/get"))
            val quote = api.quote(MarketSymbol.parse("sh000001"))
            assertEquals("1.000001", quote.symbol)
            assertEquals("上证指数", quote.name)
            assertEquals(3674.49, quote.price, 0.000001)
            assertEquals(-0.36, quote.changePercent)
            assertEquals(1_800_000_000_000L, quote.timestamp)
            val request = server.takeRequest()
            assertEquals("1.000001", request.requestUrl?.queryParameter("secid"))
            assertTrue(request.requestUrl?.queryParameter("fields").orEmpty().split(',').contains("f59"))
        }
    }

    @Test
    fun `East Money uses provider precision and preserves undelayed fetch time if time is absent`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"data":{"f43":724595,"f57":"USDCNH","f58":"美元离岸人民币","f59":5,"f170":25}}"""))
            val api = EastMoneyQuoteApi(localMarketHttp(), server.url("/quote")) { 123456L }
            val quote = api.quote(MarketSymbol.parse("133.USDCNH"))
            assertEquals(7.24595, quote.price, 0.000001)
            assertEquals(0.25, quote.changePercent)
            assertEquals(123456L, quote.timestamp)
        }
    }

    @Test
    fun `Sina decodes GBK and calculates change percentage from previous close`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(fixtureResponse("sina-index.txt", GBK))
            val api = SinaQuoteApi(localMarketHttp(), server.url("/"))
            val quote = api.quote(MarketSymbol.parse("1.000001"))
            assertEquals(MarketSource.SINA, quote.source)
            assertEquals("上证指数", quote.name)
            assertEquals(3674.49, quote.price)
            assertEquals((3674.49 - 3606.49) / 3606.49 * 100, quote.changePercent, 0.000001)
            assertEquals(Instant.parse("2026-11-30T07:00:00Z").toEpochMilli(), quote.timestamp)
            val request = server.takeRequest()
            assertEquals("/list=sh000001", request.path)
            assertEquals("https://finance.sina.com.cn/", request.getHeader("Referer"))
        }
    }

    @Test
    fun `Tencent decodes GBK and parses absolute price and percent change`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(fixtureResponse("tencent-index.txt", GBK))
            val api = TencentQuoteApi(localMarketHttp(), server.url("/"))
            val quote = api.quote(MarketSymbol.parse("sh000001"))
            assertEquals(MarketSource.TENCENT, quote.source)
            assertEquals("上证指数", quote.name)
            assertEquals(3674.49, quote.price)
            assertEquals(1.89, quote.changePercent)
            assertEquals(Instant.parse("2026-11-30T07:00:00Z").toEpochMilli(), quote.timestamp)
            assertEquals("sh000001", server.takeRequest().requestUrl?.queryParameter("q"))
        }
    }

    @Test
    fun `invalid fields, wrong ticker and malformed GBK are typed parsing failures`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"data":{"f43":"-","f57":"000001","f58":"指数","f170":0}}"""))
            server.enqueue(MockResponse().setBody("""var hq_str_sz000001="index,9,9,10";"""))
            server.enqueue(MockResponse().setBody(Buffer().writeByte(0xff)))
            val http = localMarketHttp()
            val symbol = MarketSymbol.parse("sh000001")
            val eastMoney = EastMoneyQuoteApi(http, server.url("/stock"))
            val sina = SinaQuoteApi(http, server.url("/sina/"))
            val tencent = TencentQuoteApi(http, server.url("/tencent/"))
            assertEquals(MarketSource.EAST_MONEY, expectNetworkFailure<MarketException.InvalidResponse> { eastMoney.quote(symbol) }.source)
            assertEquals(MarketSource.SINA, expectNetworkFailure<MarketException.InvalidResponse> { sina.quote(symbol) }.source)
            assertEquals(MarketSource.TENCENT, expectNetworkFailure<MarketException.InvalidResponse> { tencent.quote(symbol) }.source)
        }
    }
}

internal fun localMarketHttp(gate: NetworkAccessGate = NetworkAccessGate { true }): MarketHttp =
    MarketHttp(gate, HttpClientProvider.market.newBuilder().proxy(Proxy.NO_PROXY).build())

internal fun fixtureResponse(name: String, charset: Charset = Charsets.UTF_8): MockResponse {
    val content = checkNotNull(QuoteParserTest::class.java.getResource("/market/$name")).readText()
    return MockResponse().setBody(Buffer().write(content.toByteArray(charset)))
}

internal val GBK: Charset = Charset.forName("GBK")
