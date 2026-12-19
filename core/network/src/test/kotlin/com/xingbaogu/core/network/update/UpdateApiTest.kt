package com.xingbaogu.core.network.update

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.network.NetworkAccessGate
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class UpdateApiTest {
    private fun releaseJson() = """
        {"tag_name":"v0.3.0","body":"修复若干问题","html_url":"https://github.com/o/r/releases/tag/v0.3.0",
         "assets":[{"name":"notes.txt","size":1},{"name":"xingbaogu-0.3.0.apk","size":1234,
                    "browser_download_url":"https://github.com/o/r/releases/download/v0.3.0/xingbaogu-0.3.0.apk"}]}
    """.trimIndent()

    private val allow = NetworkAccessGate { true }

    @Test fun `parses tag, notes and the apk asset`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(releaseJson()))
            server.start()
            val api = UpdateApi(allow, OkHttpClient(), "o/r", server.url("/").toString().trimEnd('/'))
            val release = api.latest().value
            assertEquals("0.3.0", release?.version)
            assertEquals("修复若干问题", release?.notes)
            assertEquals(1234L, release?.apkSize)
            assertEquals("https://github.com/o/r/releases/download/v0.3.0/xingbaogu-0.3.0.apk", release?.apkUrl)
        }
    }

    @Test fun `404 means no release yet instead of a failure`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.start()
            val api = UpdateApi(allow, OkHttpClient(), "o/r", server.url("/").toString().trimEnd('/'))
            assertEquals(Result.Success(null), api.latest())
        }
    }

    @Test fun `server errors and html answers are network failures not storage errors`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setBody("<html>proxy landing page</html>"))
            server.start()
            val api = UpdateApi(allow, OkHttpClient(), "o/r", server.url("/").toString().trimEnd('/'))
            assertEquals(Result.Failure(AppError.NETWORK), api.latest())
            assertEquals(Result.Failure(AppError.NETWORK), api.latest())
        }
    }

    @Test fun `disabled network is reported as such without any request`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api = UpdateApi(NetworkAccessGate { false }, OkHttpClient(), "o/r", server.url("/").toString().trimEnd('/'))
            assertEquals(Result.Failure(AppError.NETWORK_DISABLED), api.latest())
            assertEquals(0, server.requestCount)
        }
    }

    @Test fun `falls back to the proxy only when the direct route fails`() = runBlocking {
        MockWebServer().use { server ->
            // 没有代理：直连一个拒绝连接的端口，如实报网络错误
            val dead = UpdateApi(allow, OkHttpClient(), "o/r", "http://127.0.0.1:1")
            assertEquals(Result.Failure(AppError.NETWORK), dead.latest())

            // 配了代理：直连失败后改走代理，代理把请求原样送到这里
            server.enqueue(MockResponse().setBody(releaseJson()))
            server.start()
            val viaProxy = UpdateApi(allow, OkHttpClient(), "o/r", "http://127.0.0.1:1")
            val release = viaProxy.latest(GhProxy(server.url("/").toString())).value
            assertEquals("0.3.0", release?.version)
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun `download obeys network gate and reports failed responses`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val output = java.io.ByteArrayOutputStream()
            val disabled = UpdateApi(NetworkAccessGate { false }, OkHttpClient())
            assertEquals(Result.Failure(AppError.NETWORK_DISABLED), disabled.download(server.url("/app.apk").toString(), output))
            assertEquals(0, server.requestCount)
            server.enqueue(MockResponse().setResponseCode(503))
            assertEquals(Result.Failure(AppError.NETWORK), UpdateApi(allow).download(server.url("/app.apk").toString(), output))
            assertEquals(0, output.size())
            server.enqueue(MockResponse().setBody("apk-content"))
            assertEquals(Result.Success(Unit), UpdateApi(allow).download(server.url("/app.apk").toString(), output))
            assertEquals("apk-content", output.toString("UTF-8"))
        }
    }

    private val <T> Result<T>.value: T? get() = (this as? Result.Success)?.value
}
