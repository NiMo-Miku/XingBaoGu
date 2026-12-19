package com.xingbaogu.core.network.webdav

import com.xingbaogu.core.network.HttpClientProvider
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.expectNetworkFailure
import java.net.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.util.concurrent.TimeUnit.SECONDS
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class TlsWebDavClientTest {
    @Test
    fun `HTTPS validates the certificate before sending Basic Auth`(@TempDir tempDir: Path) = runBlocking {
        val certificate = createTestIdentity(tempDir)
        val serverKeys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(certificate, TEST_PASSWORD.toCharArray())
        }
        val serverTls = SSLContext.getInstance("TLS").apply { init(serverKeys.keyManagers, null, null) }

        MockWebServer().use { server ->
            server.useHttps(serverTls.socketFactory, false)
            server.enqueue(MockResponse().setResponseCode(201))
            val config = WebDavConfig(server.url("/dav/").toString(), "user", "app-password")
            val http = HttpClientProvider.webDav.newBuilder().proxy(Proxy.NO_PROXY)
            val allowed = NetworkAccessGate { true }

            val rejection = expectNetworkFailure<WebDavException.Transport> {
                WebDavClient(config, allowed, http.build()).ensureDirectory("backup")
            }
            assertEquals("WebDAV transport failed", rejection.message)
            assertNull(rejection.cause)
            assertEquals(0, server.requestCount)

            val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                val trustStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                    load(null, null)
                    setCertificateEntry("loopback", certificate.getCertificate("loopback"))
                }
                init(trustStore)
            }.trustManagers.filterIsInstance<X509TrustManager>().single()
            val clientTls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
            val trustedHttp = http.sslSocketFactory(clientTls.socketFactory, trust).build()
            WebDavClient(config, allowed, trustedHttp).ensureDirectory("backup")

            val request = checkNotNull(server.takeRequest(3, SECONDS))
            assertNotNull(request.handshake)
            assertEquals("MKCOL", request.method)
            assertEquals(Credentials.basic("user", "app-password"), request.getHeader("Authorization"))
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `disconnected response maps to a sanitized transport error without retry`() = runBlocking {
        val fixture = WebDavTestFixture()
        fixture.server.use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
            val error = expectNetworkFailure<WebDavException.Transport> { fixture.client().propFind() }
            assertEquals("WebDAV transport failed", error.message)
            assertNull(error.cause)
            assertEquals("PROPFIND", fixture.takeRequest().method)
            assertEquals(1, server.requestCount)
        }
    }

    private fun createTestIdentity(tempDir: Path): KeyStore {
        val store = tempDir.resolve("loopback.p12")
        val output = tempDir.resolve("keytool.log")
        val keytool = Path.of(System.getProperty("java.home"), "bin", "keytool")
        val process = ProcessBuilder(
            keytool.toString(), "-genkeypair", "-alias", "loopback", "-keyalg", "EC", "-groupname", "secp256r1",
            "-dname", "CN=localhost", "-ext", "SAN=DNS:localhost,IP:127.0.0.1,IP:::1",
            "-validity", "1", "-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", TEST_PASSWORD,
            "-noprompt",
        ).redirectErrorStream(true).redirectOutput(output.toFile()).start()
        if (!process.waitFor(10, SECONDS)) {
            process.destroyForcibly()
            error("Timed out generating a loopback TLS certificate")
        }
        assertTrue(process.exitValue() == 0) { Files.readString(output) }
        return KeyStore.getInstance("PKCS12").apply {
            Files.newInputStream(store).use { load(it, TEST_PASSWORD.toCharArray()) }
        }
    }

    private companion object {
        const val TEST_PASSWORD = "loopback-test"
    }
}
