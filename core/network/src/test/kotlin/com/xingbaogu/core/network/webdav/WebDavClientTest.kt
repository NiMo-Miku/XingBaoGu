package com.xingbaogu.core.network.webdav

import com.xingbaogu.core.network.expectNetworkFailure
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Credentials
import okhttp3.EventListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class WebDavClientTest {
    private val fixture = WebDavTestFixture()
    private val server = fixture.server

    @AfterEach
    fun closeServer() = server.close()

    @ParameterizedTest
    @ValueSource(ints = [0, 1])
    fun `PROPFIND sends depth and parses only successful properties`(depth: Int) = runBlocking {
        server.enqueue(fixture.multistatus())

        val (directory, file, inaccessible) = fixture.client().propFind("杏鲍菇/", depth)

        assertEquals("/dav/%E6%9D%8F%E9%B2%8D%E8%8F%87/", directory.href)
        assertEquals(true, directory.isCollection)
        assertEquals(false, file.isCollection)
        assertEquals(12L, file.contentLength)
        assertEquals("Mon, 07 Dec 2026 12:34:00 GMT", file.lastModified)
        assertEquals(403, inaccessible.status)
        assertNull(inaccessible.contentLength)
        val request = fixture.takeRequest()
        assertEquals("PROPFIND", request.method)
        assertEquals(depth.toString(), request.getHeader("Depth"))
        assertEquals(directory.href, request.path)
        assertEquals(Credentials.basic("小苇", "secret", Charsets.UTF_8), request.getHeader("Authorization"))
        assertTrue(request.body.readUtf8().contains("<d:resourcetype/>"))
    }

    @Test
    fun `MKCOL uses a collection path and verifies a 405 with PROPFIND depth zero`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201))
        server.enqueue(MockResponse().setResponseCode(405))
        server.enqueue(fixture.multistatus())
        val client = fixture.client()

        repeat(2) { client.ensureDirectory("杏鲍菇") }

        repeat(2) {
            val request = fixture.takeRequest()
            assertEquals("MKCOL", request.method)
            assertEquals("/dav/%E6%9D%8F%E9%B2%8D%E8%8F%87/", request.path)
        }
        val verification = fixture.takeRequest()
        assertEquals("PROPFIND", verification.method)
        assertEquals("0", verification.getHeader("Depth"))
    }

    @Test
    fun `MKCOL rejects 405 when verification does not identify the requested collection`() = runBlocking {
        val client = fixture.client()
        server.enqueue(MockResponse().setResponseCode(405))
        server.enqueue(fixture.multistatus())

        expectNetworkFailure<WebDavException.MethodNotAllowed> { client.ensureDirectory("missing") }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `PUT opens a stream exactly once and GET writes in chunks`() = runBlocking {
        val payload = ByteArray(160_000) { (it % 251).toByte() }
        server.enqueue(MockResponse().setResponseCode(201))
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val client = fixture.client()
        val path = "杏鲍菇/备份 #1.zip"
        var opened = 0
        var sourceClosed = false
        val destination = ChunkedOutput()

        client.upload(path, payload.size.toLong()) {
            opened++
            object : ByteArrayInputStream(payload) {
                override fun close() { sourceClosed = true }
            }
        }
        val downloaded = client.download(path, destination)

        assertEquals(1, opened)
        assertTrue(sourceClosed)
        assertEquals(payload.size.toLong(), downloaded)
        assertTrue(destination.writes > 1)
        assertArrayEquals(payload, destination.toByteArray())
        val put = fixture.takeRequest()
        val get = fixture.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("GET", get.method)
        assertEquals("/dav/%E6%9D%8F%E9%B2%8D%E8%8F%87/%E5%A4%87%E4%BB%BD%20%231.zip", put.path)
        assertEquals(put.path, get.path)
        assertEquals(payload.size.toString(), put.getHeader("Content-Length"))
        assertArrayEquals(payload, put.body.readByteArray())
    }

    @ParameterizedTest
    @ValueSource(ints = [401, 403, 404, 500, 503, 507])
    fun `GET classifies HTTP failures without retrying`(status: Int) = runBlocking {
        server.enqueue(MockResponse().setResponseCode(status).setHeader("Retry-After", "0"))
        server.enqueue(MockResponse().setBody("Unexpected second request"))
        val destination = ChunkedOutput()

        val failure = expectNetworkFailure<WebDavException> { fixture.client().download("backup.zip", destination) }

        when (status) {
            401 -> assertInstanceOf(WebDavException.Auth::class.java, failure)
            403 -> assertInstanceOf(WebDavException.Permission::class.java, failure)
            404 -> assertInstanceOf(WebDavException.Path::class.java, failure)
            507 -> assertInstanceOf(WebDavException.Quota::class.java, failure)
            else -> assertEquals(status, assertInstanceOf(WebDavException.Server::class.java, failure).status)
        }
        assertEquals(0, destination.writes)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `GET maps a read timeout separately from server failures`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val http = fixture.httpBuilder().readTimeout(350, MILLISECONDS).build()

        expectNetworkFailure<WebDavException.Timeout> { fixture.client(http).download("backup.zip", ChunkedOutput()) }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `cancelling a streaming GET cancels the active OkHttp call`() = runBlocking {
        server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(64_000))).throttleBody(4096, 1, SECONDS))
        val firstWrite = CompletableDeferred<Unit>()
        val destination = object : ChunkedOutput() {
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                super.write(bytes, offset, length)
                firstWrite.complete(Unit)
            }
        }
        val callCancelled = CompletableDeferred<Unit>()
        val http = fixture.httpBuilder().eventListener(object : EventListener() {
            override fun canceled(call: Call) { callCancelled.complete(Unit) }
        }).build()

        val job = launch { fixture.client(http).download("backup.zip", destination) }
        withTimeout(5_000) {
            firstWrite.await()
            job.cancelAndJoin()
            callCancelled.await()
        }

        assertTrue(job.isCancelled)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `connection probe writes a non-overwriting unique file and deletes it`() = runBlocking {
        repeat(2) {
            server.enqueue(MockResponse().setResponseCode(201))
            server.enqueue(MockResponse().setResponseCode(204))
        }
        val client = fixture.client()

        repeat(2) { client.testConnection("杏鲍菇") }

        val paths = List(2) {
            val put = fixture.takeRequest()
            val delete = fixture.takeRequest()
            assertEquals("PUT", put.method)
            assertEquals("*", put.getHeader("If-None-Match"))
            assertEquals("ok", put.body.readUtf8())
            assertEquals("DELETE", delete.method)
            assertEquals(put.path, delete.path)
            checkNotNull(put.path)
        }
        assertTrue(paths.all { it.startsWith("/dav/%E6%9D%8F%E9%B2%8D%E8%8F%87/.xingbaogu-connection-") })
        assertNotEquals(paths[0], paths[1])
    }

    @Test
    fun `probe surfaces DELETE failure`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201))
        server.enqueue(MockResponse().setResponseCode(403))

        expectNetworkFailure<WebDavException.Permission> { fixture.client().testConnection() }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `redirect to another origin never gets an authenticated request`() = runBlocking {
        MockWebServer().use { other ->
            other.enqueue(MockResponse().setBody("Other origin"))
            server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", other.url("/redirected")))

            val failure = expectNetworkFailure<WebDavException.Unexpected> { fixture.client().propFind() }

            assertEquals(307, failure.status)
            assertTrue(fixture.takeRequest().getHeader("Authorization")?.startsWith("Basic ") == true)
            assertEquals(0, other.requestCount)
        }
    }

    @Test
    fun `responses with DTD declarations are rejected`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(207).setBody("<!DOCTYPE multistatus><multistatus xmlns=\"DAV:\"/>"))

        expectNetworkFailure<WebDavException.InvalidResponse> { fixture.client().propFind() }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `empty successful PROPFIND cannot be treated as a listing`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(207))

        expectNetworkFailure<WebDavException.EmptyBody> { fixture.client().propFind() }
        assertEquals(1, server.requestCount)
    }
}
