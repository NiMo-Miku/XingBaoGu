package com.xingbaogu.core.network

import com.xingbaogu.core.network.webdav.WebDavClient
import com.xingbaogu.core.network.webdav.WebDavConfig
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class NetworkGateTest {
    @ParameterizedTest
    @CsvSource("false,false,false,false", "false,true,false,false", "true,false,true,false", "true,true,true,true")
    fun `network and market flags gate their corresponding purposes`(
        enableNetwork: Boolean,
        enableMarketSync: Boolean,
        webDavAllowed: Boolean,
        marketAllowed: Boolean,
    ) = runBlocking {
        val gate = DefaultNetworkAccessGate { NetworkPermissions(enableNetwork, enableMarketSync) }
        assertEquals(webDavAllowed, gate.isAllowed(NetworkPurpose.WEBDAV))
        assertEquals(marketAllowed, gate.isAllowed(NetworkPurpose.MARKET))
    }

    @Test
    fun `gate reads permission changes each time`() = runBlocking {
        var permissions = NetworkPermissions(enableNetwork = true)
        val gate = DefaultNetworkAccessGate { permissions }
        assertTrue(gate.isAllowed(NetworkPurpose.WEBDAV))
        assertFalse(gate.isAllowed(NetworkPurpose.MARKET))
        permissions = permissions.copy(enableMarketSync = true)
        assertTrue(gate.isAllowed(NetworkPurpose.MARKET))
        permissions = permissions.copy(enableNetwork = false)
        assertFalse(gate.isAllowed(NetworkPurpose.WEBDAV))
        assertFalse(gate.isAllowed(NetworkPurpose.MARKET))
    }

    @Test
    fun `default denies a WebDAV request without opening the upload source`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(201))
            val client = WebDavClient(config(server))
            val error = expectNetworkFailure<NetworkException.Disabled> {
                client.upload("backup.zip") { error("Upload opened with network disabled") }
            }
            assertEquals(NetworkPurpose.WEBDAV, error.purpose)
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `MKCOL fallback checks permission again before PROPFIND`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(405))
            val checks = AtomicInteger()
            val client = WebDavClient(config(server), NetworkAccessGate { checks.incrementAndGet() == 1 })
            expectNetworkFailure<NetworkException.Disabled> { client.ensureDirectory("杏鲍菇") }
            assertEquals(2, checks.get())
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `probe cleanup checks permission again before DELETE`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(201))
            val checks = AtomicInteger()
            val client = WebDavClient(config(server), NetworkAccessGate { checks.incrementAndGet() == 1 })
            expectNetworkFailure<NetworkException.Disabled> { client.testConnection() }
            assertEquals(2, checks.get())
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `production WebDAV requires HTTPS and separate credentials`() {
        expectNetworkFailure<IllegalArgumentException> { WebDavConfig("http://localhost/dav/", "user", "secret") }
        expectNetworkFailure<IllegalArgumentException> { WebDavConfig("https://embedded@localhost/dav/", "user", "secret") }
        assertTrue(WebDavConfig("https://localhost/dav/", "user", "secret").root.isHttps)
    }

    private fun config(server: MockWebServer): WebDavConfig =
        WebDavConfig.forLoopbackTest(server.url("/dav/").toString(), "user", "secret")
}

internal inline fun <reified T : Exception> expectNetworkFailure(block: () -> Unit): T =
    assertInstanceOf(T::class.java, runCatching(block).exceptionOrNull())
