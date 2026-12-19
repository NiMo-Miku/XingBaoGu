package com.xingbaogu.core.network.webdav

import com.xingbaogu.core.network.expectNetworkFailure
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.mockwebserver.MockResponse
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UploadWebDavClientTest {
    private val fixture = WebDavTestFixture()

    @AfterEach
    fun closeServer() = fixture.server.close()

    @Test
    fun `PUT maps local read errors and closes the input`() = runBlocking {
        fixture.server.enqueue(MockResponse().setResponseCode(201))
        var closed = false
        expectNetworkFailure<WebDavException.LocalStream> {
            fixture.client().upload("a.zip") {
                object : InputStream() {
                    override fun read(): Int = throw IOException("local file failed")
                    override fun close() { closed = true }
                }
            }
        }
        assertTrue(closed)
    }

    @Test
    fun `cancelled PUT drops the connection and closes the input`() = runBlocking {
        fixture.server.enqueue(MockResponse().setResponseCode(201))
        val readStarted = CompletableDeferred<Unit>()
        val releaseRead = CountDownLatch(1)
        val closed = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val http = fixture.httpBuilder().eventListener(object : EventListener() {
            override fun canceled(call: Call) { cancelled.complete(Unit) }
        }).build()

        val upload = launch {
            fixture.client(http).upload("a.zip") {
                object : InputStream() {
                    override fun read(): Int = error("Expected a buffered read")

                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        readStarted.complete(Unit)
                        check(releaseRead.await(5, SECONDS))
                        return -1
                    }

                    override fun close() { closed.complete(Unit) }
                }
            }
        }

        withTimeout(5_000) {
            try {
                readStarted.await()
                upload.cancelAndJoin()
                cancelled.await()
            } finally {
                releaseRead.countDown()
            }
            closed.await()
        }
        assertTrue(upload.isCancelled)
    }
}
