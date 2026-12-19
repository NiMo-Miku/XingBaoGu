package com.xingbaogu.core.network.market

import com.xingbaogu.core.network.DefaultNetworkAccessGate
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.NetworkPurpose
import com.xingbaogu.core.network.expectNetworkFailure
import com.xingbaogu.core.network.market.eastmoney.EastMoneyQuoteApi
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.market.sina.SinaQuoteApi
import com.xingbaogu.core.network.market.tencent.TencentQuoteApi
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MarketFallbackTest {
    @Test
    fun `per-source timeout and parsing failure use Sina then Tencent`() = runBlocking {
        MockWebServer().use { primary ->
            MockWebServer().use { backups ->
                primary.enqueue(neverRespond())
                backups.enqueue(MockResponse().setBody("unexpected data"))
                backups.enqueue(fixtureResponse("tencent-index.txt", GBK))
                val quote = backups.fallback(perSource = 750L, primary = primary).quote("sh000001")
                assertEquals(MarketSource.TENCENT, quote.source)
                assertFalse(quote.isStale)
                assertEquals("/east", primary.nextPath())
                assertEquals("/sina/list=sh000001", backups.nextPath())
                assertEquals("/tencent/", backups.nextPath())
                assertEquals(1, primary.requestCount)
                assertEquals(2, backups.requestCount)
            }
        }
    }

    @Test
    fun `permanent HTTP failure isn't retried and cache retains quote source and timestamp`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(fixtureResponse("eastmoney-index.json"))
            val fallback = server.fallback()
            val fresh = fallback.quote("SH000001")
            repeat(3) { server.enqueue(MockResponse().setResponseCode(404)) }
            assertEquals(fresh.copy(isStale = true), fallback.quote("1.000001"))
            assertEquals(4, server.requestCount)
        }
    }

    @Test
    fun `total budget cancels the active source without starting later sources`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(neverRespond())
            val failure = expectNetworkFailure<MarketException.Unavailable> {
                server.fallback(perSource = 5_000L, total = 400L).quote("1.000001")
            }
            assertTrue(failure.budgetExhausted)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `gate is checked again after primary failure and prohibits further calls`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
            val attempts = AtomicInteger()
            val gate = NetworkAccessGate { purpose -> purpose == NetworkPurpose.MARKET && attempts.incrementAndGet() == 1 }
            val failure = expectNetworkFailure<NetworkException.Disabled> { server.fallback(gate = gate).quote("sh000001") }
            assertEquals(NetworkPurpose.MARKET, failure.purpose)
            assertEquals(2, attempts.get())
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `market network access is disabled by default`() = runBlocking {
        MockWebServer().use { server ->
            expectNetworkFailure<NetworkException.Disabled> {
                server.fallback(gate = DefaultNetworkAccessGate()).quote("1.000001")
            }
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `caller cancellation does not degrade or return a cached quote`() = runBlocking {
        MockWebServer().use { server ->
            val fallback = server.fallback()
            server.enqueue(fixtureResponse("eastmoney-index.json"))
            fallback.quote("1.000001")
            assertEquals("/east", server.nextPath())
            server.enqueue(neverRespond())
            val waiting = async(start = CoroutineStart.UNDISPATCHED) { fallback.quote("1.000001") }
            assertEquals("/east", withContext(Dispatchers.IO) { server.nextPath() })
            waiting.cancel()
            waiting.join()
            assertTrue(waiting.isCancelled)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `unsupported alternate markets never request a different instrument`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            val failure = expectNetworkFailure<MarketException.Unavailable> { server.fallback().quote("133.USDCNH") }
            assertEquals(listOf(MarketSource.EAST_MONEY), failure.failures.map { (it as MarketException.HttpStatus).source })
            assertEquals(1, server.requestCount)
        }
    }

    private fun MockWebServer.fallback(
        perSource: Long = 5_000L,
        total: Long = 15_000L,
        gate: NetworkAccessGate = NetworkAccessGate { true },
        primary: MockWebServer = this,
    ): MarketFallback {
        val http = localMarketHttp(gate)
        return MarketFallback(
            listOf(
                EastMoneyQuoteApi(http, primary.url("/east")),
                SinaQuoteApi(http, url("/sina/")),
                TencentQuoteApi(http, url("/tencent/")),
            ),
            perSource,
            total,
        )
    }

    private fun MockWebServer.nextPath(): String = checkNotNull(takeRequest(3, SECONDS)).path!!.substringBefore('?')

    private fun neverRespond(): MockResponse = MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
}
