package com.xingbaogu.core.network.webdav

import com.xingbaogu.core.network.HttpClientProvider
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.NetworkPurpose
import java.io.ByteArrayOutputStream
import java.net.Proxy
import java.util.concurrent.TimeUnit.SECONDS
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

internal class WebDavTestFixture {
    val server = MockWebServer()

    fun client(http: OkHttpClient = httpBuilder().build()): WebDavClient = WebDavClient(
        WebDavConfig.forLoopbackTest(server.url("/dav").toString(), "小苇", "secret"),
        NetworkAccessGate { it == NetworkPurpose.WEBDAV },
        http,
    )

    fun httpBuilder(): OkHttpClient.Builder = HttpClientProvider.webDav.newBuilder().proxy(Proxy.NO_PROXY)

    fun takeRequest(): RecordedRequest = checkNotNull(server.takeRequest(3, SECONDS))

    fun multistatus(): MockResponse = MockResponse().setResponseCode(207).setBody(
        checkNotNull(javaClass.getResource("/webdav/multistatus.xml")).readText(),
    )
}

internal open class ChunkedOutput : ByteArrayOutputStream() {
    var writes: Int = 0
        private set

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        writes++
        super.write(bytes, offset, length)
    }
}
