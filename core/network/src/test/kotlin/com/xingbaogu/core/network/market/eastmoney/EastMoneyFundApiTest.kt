package com.xingbaogu.core.network.market.eastmoney

import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.expectNetworkFailure
import com.xingbaogu.core.network.market.MarketException
import com.xingbaogu.core.network.market.MarketHttp
import com.xingbaogu.core.network.market.model.FundInfoDto
import com.xingbaogu.core.network.market.model.FundValueKind
import com.xingbaogu.core.network.market.model.FundYieldDto
import com.xingbaogu.core.network.market.model.MarketSource
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class EastMoneyFundApiTest {
    private val server = MockWebServer()

    @AfterEach
    fun closeServer() = server.close()

    @Test
    fun `name search encodes query and keeps only identified money funds`() = runBlocking {
        enqueue("""{"ErrCode":0,"Datas":[
            {"CODE":"000198","FundBaseInfo":{"FCODE":"000198","SHORTNAME":"天弘余额宝货币","FTYPE":"货币型-普通货币"}},
            {"FundBaseInfo":{"FCODE":"000001","SHORTNAME":"某混合基金","FTYPE":"混合型-偏股"}},
            {"FundBaseInfo":null},
            {"FundBaseInfo":{"FCODE":"000198","SHORTNAME":"重复货币","FTYPE":"货币型"}},
            {"FundBaseInfo":{"FCODE":"123456","SHORTNAME":"不确定的基金","FTYPE":"未分类"}}
        ]}""")
        val actual = api().searchFunds(" 余额宝 ")
        assertEquals(listOf(FundInfoDto("000198", "天弘余额宝货币", FundValueKind.TEN_THOUSAND_YIELD, null, null)), actual)
        val url = takeMarketUrl()
        assertEquals("/FundSearch/api/FundSearchAPI.ashx", url.encodedPath)
        assertEquals("余额宝", url.queryParameter("key"))
        assertEquals("1", url.queryParameter("m"))
    }

    @Test
    fun `history keeps FSRQ filters inclusive bounds and follows pagination`() = runBlocking {
        val start = END.minus(30, DateTimeUnit.DAY)
        enqueueInfo(type = "货币型-普通货币")
        enqueueHistory(32, (0 until 30).map { row(END.minus(it, DateTimeUnit.DAY), "0.2433") })
        enqueueHistory(32, listOf(row(start, "0.2456"), row(start.minus(1, DateTimeUnit.DAY), "0.1")))

        val actual = api().getFundYields(CODE, start, END)
        assertEquals(31, actual.size)
        assertEquals(FundYieldDto(END, 0.2433), actual.first())
        assertEquals(FundYieldDto(END.minus(1, DateTimeUnit.DAY), 0.2433), actual[1])
        assertEquals(FundYieldDto(start, 0.2456), actual.last())

        val infoUrl = takeMarketUrl()
        assertEquals("/FundMNewApi/FundMNFInfo", infoUrl.encodedPath)
        assertEquals(CODE, infoUrl.queryParameter("Fcodes"))
        for (page in 1..2) {
            val url = takeMarketUrl()
            assertEquals("/f10/lsjz", url.encodedPath)
            assertEquals(CODE, url.queryParameter("fundCode"))
            assertEquals(page.toString(), url.queryParameter("pageIndex"))
            assertEquals("30", url.queryParameter("pageSize"))
            assertEquals(start.toString(), url.queryParameter("startDate"))
            assertEquals(END.toString(), url.queryParameter("endDate"))
        }
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `first sync covers seven days and skips unpublished observations`() = runBlocking {
        enqueueInfo()
        enqueue(
            """{"Data":{"LSJZList":[
                {"FSRQ":"2026-11-30","DWJZ":"0.4"},
                {"FSRQ":"2026-11-29","DWJZ":"0.0000"},
                {"FSRQ":"2026-11-28","DWJZ":"--"},
                {"FSRQ":"2026-11-27","DWJZ":null},
                {"FSRQ":"2026-11-26"},
                {"FSRQ":"2026-11-23","DWJZ":"5.0000"},
                {"FSRQ":"2026-11-22","DWJZ":"0.2"}
            ]}}""",
        )
        val actual = api().getFundYields(CODE, null, END)

        assertEquals(listOf(FundYieldDto(END, 0.0), FundYieldDto(LocalDate(2026, 11, 23), 5.0)), actual)
        takeMarketUrl()
        val url = takeMarketUrl()
        assertEquals("2026-11-23", url.queryParameter("startDate"))
        assertEquals("2026-11-29", url.queryParameter("endDate"))
    }

    @Test
    fun `money fund info reads its latest yield from DWJZ or NAV`() = runBlocking {
        enqueueInfo()
        enqueueInfo(type = "货币型", extra = ", \"DWJZ\": \"0.2433\"", name = "中银活期宝A")
        val client = api()
        val date = LocalDate(2026, 11, 30)

        assertEquals(
            FundInfoDto(CODE, "中银活期宝货币A", FundValueKind.TEN_THOUSAND_YIELD, date, 0.3923),
            client.getFundInfo(CODE),
        )
        assertEquals(
            FundInfoDto(CODE, "中银活期宝A", FundValueKind.TEN_THOUSAND_YIELD, date, 0.2433),
            client.getFundInfo(CODE),
        )
    }

    @Test
    fun `ordinary FTYPE takes precedence over the name and exposes NAV`() = runBlocking {
        repeat(2) { enqueueInfo(type = "混合型-偏股", nav = "6.1324", extra = ", \"DWJZ\": \"0.2433\"") }
        val client = api()
        val info = client.getFundInfo(CODE)

        assertEquals(FundValueKind.NAV, info.valueKind)
        assertEquals(6.1324, info.value)
        expectNetworkFailure<MarketException.UnsupportedFundType> { client.getFundYields(CODE, null, END) }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `unknown and conflicting types stop before any history request`() = runBlocking {
        enqueueInfo(name = "某基金A")
        enqueueInfo(type = "未分类")
        enqueueInfo(type = "货币型", extra = ", \"FUNDTYPENAME\": \"股票型\"")
        val client = api()
        repeat(3) {
            expectNetworkFailure<MarketException.UnsupportedFundType> { client.getFundYields(CODE, null, END) }
        }
        assertEquals(3, server.requestCount)
    }

    @ParameterizedTest
    @ValueSource(strings = ["99", "-0.1", "NaN", "Infinity", "unexpected"])
    fun `invalid yield produces a source error`(value: String) = runBlocking {
        enqueueInfo()
        enqueueHistory(1, listOf(row(END, value)))
        val failure = expectNetworkFailure<MarketException.InvalidResponse> { api().getFundYields(CODE, END, END) }
        assertEquals(MarketSource.EAST_MONEY, failure.source)
    }

    @ParameterizedTest
    @ValueSource(strings = [
        "<html>blocked</html>",
        """{"ErrCode":23,"Data":{"LSJZList":[]}}""",
        """{"Data":{}}""",
        """{"Data":{"LSJZList":[{"DWJZ":"0.3"}]}}""",
        """{"Data":{"LSJZList":[{"FSRQ":"2026-02-30","DWJZ":"0.3"}]}}""",
        """{"TotalCount":30,"Data":{"LSJZList":[]}}""",
    ])
    fun `malformed history fails explicitly`(body: String) = runBlocking {
        enqueueInfo()
        enqueue(body)
        val failure = expectNetworkFailure<MarketException.InvalidResponse> { api().getFundYields(CODE, END, END) }
        assertEquals(MarketSource.EAST_MONEY, failure.source)
    }

    @Test
    fun `explicitly empty history returns no observations`() = runBlocking {
        enqueueInfo()
        enqueue("""{"ErrCode":0,"TotalCount":0,"Data":null}""")
        assertEquals(emptyList<FundYieldDto>(), api().getFundYields(CODE, END, END))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `history HTTP status is preserved`() = runBlocking {
        enqueueInfo()
        server.enqueue(MockResponse().setResponseCode(503))
        val failure = expectNetworkFailure<MarketException.HttpStatus> { api().getFundYields(CODE, END, END) }

        assertEquals(MarketSource.EAST_MONEY, failure.source)
        assertEquals(503, failure.status)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `cancelling during history cancels its OkHttp call`() = runBlocking {
        enqueueInfo()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val historyStarted = CompletableDeferred<Unit>()
        val historyCancelled = CompletableDeferred<Unit>()
        val http = OkHttpClient.Builder().eventListener(object : EventListener() {
            override fun requestHeadersEnd(call: Call, request: Request) {
                if (request.url.encodedPath == "/f10/lsjz") historyStarted.complete(Unit)
            }

            override fun canceled(call: Call) {
                if (call.request().url.encodedPath == "/f10/lsjz") historyCancelled.complete(Unit)
            }
        }).build()
        val client = api(MarketHttp(NetworkAccessGate { true }, http))
        val job = launch { client.getFundYields(CODE, END, END) }
        withTimeout(5_000) {
            historyStarted.await()
            job.cancelAndJoin()
            historyCancelled.await()
        }
        assertTrue(job.isCancelled)
    }

    private fun api(http: MarketHttp = MarketHttp(NetworkAccessGate { true })) = EastMoneyFundApi(
        http,
        server.url("/f10/lsjz"),
        server.url("/FundMNewApi/FundMNFInfo"),
        server.url("/FundSearch/api/FundSearchAPI.ashx"),
    )

    private fun takeMarketUrl() = checkNotNull(server.takeRequest(2, SECONDS)).let { request ->
        assertEquals("https://fund.eastmoney.com/", request.getHeader("Referer"))
        assertTrue(request.getHeader("User-Agent")?.startsWith("Mozilla/5.0") == true)
        checkNotNull(request.requestUrl)
    }

    private fun enqueueInfo(
        type: String? = null,
        name: String = "中银活期宝货币A",
        nav: String = "0.3923",
        extra: String = "",
    ) {
        val typeField = if (type == null) "" else ", \"FTYPE\": \"$type\""
        enqueue("""{"Datas":[{"FCODE":"$CODE","SHORTNAME":"$name","PDATE":"2026-11-30","NAV":"$nav"$typeField$extra}]}""")
    }

    private fun enqueueHistory(total: Int, rows: List<String>) =
        enqueue("""{"TotalCount":$total,"Data":{"LSJZList":[${rows.joinToString()}]}}""")

    private fun row(date: LocalDate, value: String) = """{"FSRQ":"$date","DWJZ":"$value"}"""

    private fun enqueue(body: String) = server.enqueue(MockResponse().setBody(body))

    private companion object {
        const val CODE = "000539"
        val END = LocalDate(2026, 11, 29)
    }
}
