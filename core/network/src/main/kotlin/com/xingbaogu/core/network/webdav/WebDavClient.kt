package com.xingbaogu.core.network.webdav

import com.xingbaogu.core.network.DefaultNetworkAccessGate
import com.xingbaogu.core.network.HttpClientProvider
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.NetworkPurpose
import com.xingbaogu.core.network.RequestBodyIOException
import com.xingbaogu.core.network.readResponse
import com.xingbaogu.core.network.requireAllowed
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink

public class WebDavClient internal constructor(
    private val config: WebDavConfig,
    private val gate: NetworkAccessGate,
    private val http: OkHttpClient,
) {
    public constructor(config: WebDavConfig, gate: NetworkAccessGate = DefaultNetworkAccessGate()) :
        this(config, gate, HttpClientProvider.webDav)

    public suspend fun propFind(path: String = "", depth: Int = 0): List<WebDavEntry> {
        require(depth in 0..1) { "WebDAV depth must be 0 or 1" }
        val request = request(config.urlFor(path))
            .method("PROPFIND", PROPFIND_BODY)
            .header("Depth", depth.toString())
            .build()
        return exchange(request) { response ->
            if (response.code != 207) throw webDavStatus(response.code)
            val body = response.body ?: throw WebDavException.EmptyBody()
            if (body.contentLength() == 0L) throw WebDavException.EmptyBody()
            WebDavResponseParser.parse(body.byteStream())
        }
    }

    public suspend fun ensureDirectory(path: String) {
        val collectionPath = if (path.isEmpty() || path.endsWith('/')) path else "$path/"
        val url = config.urlFor(collectionPath)
        val status = exchange(request(url).method("MKCOL", null).build()) { it.code }
        if (status == 201) return
        if (status == 405) {
            val entries = try {
                propFind(collectionPath)
            } catch (_: WebDavException.Path) {
                throw WebDavException.MethodNotAllowed()
            }
            if (entries.any { it.isCollection == true && matchesCollection(it, url) }) return
        }
        throw webDavStatus(status)
    }

    /** Opens and closes the source on the HTTP worker. The source is opened at most once. */
    public suspend fun upload(path: String, contentLength: Long? = null, openSource: () -> InputStream) {
        requireFile(path)
        require(contentLength == null || contentLength >= 0) { "Invalid upload size" }
        val context = currentCoroutineContext()
        val body = StreamUpload(contentLength, context, openSource)
        exchange(request(config.urlFor(path)).put(body).build()) { it.requireSuccess() }
    }

    /** Streams into a caller-owned destination, which may contain partial bytes on failure. */
    public suspend fun download(path: String, destination: OutputStream): Long {
        requireFile(path)
        val context = currentCoroutineContext()
        return exchange(request(config.urlFor(path)).get().build()) { response ->
            response.requireSuccess()
            val source = response.body?.source() ?: throw WebDavException.EmptyBody()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                context.ensureActive()
                val count = source.read(buffer)
                if (count == -1) break
                localStream { destination.write(buffer, 0, count) }
                total += count
            }
            total
        }
    }

    /** Uses a unique probe in the selected collection and attempts cleanup even after an interrupted PUT. */
    public suspend fun testConnection(directory: String = "") {
        val prefix = if (directory.isEmpty() || directory.endsWith('/')) directory else "$directory/"
        val url = config.urlFor("$prefix.xingbaogu-connection-${UUID.randomUUID()}")
        val probe = request(url).header("If-None-Match", "*").put("ok".toRequestBody()).build()
        var attempted = false
        var putStatus: Int? = null
        var failure: Exception? = null
        try {
            putStatus = exchange(probe, beforeCall = { attempted = true }) { it.code }
            if (putStatus !in 200..299) throw webDavStatus(putStatus)
        } catch (e: Exception) {
            failure = e
            throw e
        } finally {
            if (attempted && (putStatus == null || putStatus in 200..299 || putStatus >= 500)) {
                try {
                    withContext(NonCancellable) {
                        withTimeoutOrNull(5_000) {
                            exchange(request(url).delete().build()) {
                                if (it.code != 404) it.requireSuccess()
                            }
                        } ?: throw WebDavException.Timeout()
                    }
                } catch (cleanup: Exception) {
                    if (failure == null) throw cleanup
                    failure.addSuppressed(cleanup)
                }
            }
        }
        currentCoroutineContext().ensureActive()
    }

    private fun request(url: HttpUrl): Request.Builder {
        check(url.sameOrigin(config.root))
        return Request.Builder().url(url).header("Authorization", config.credential)
    }

    private suspend fun <T> exchange(
        request: Request,
        beforeCall: () -> Unit = {},
        read: (Response) -> T,
    ): T {
        gate.requireAllowed(NetworkPurpose.WEBDAV)
        beforeCall()
        return try {
            http.readResponse(request, read)
        } catch (_: NetworkException.Timeout) {
            throw WebDavException.Timeout()
        } catch (_: NetworkException.Transport) {
            throw WebDavException.Transport()
        }
    }
}

private fun matchesCollection(entry: WebDavEntry, url: HttpUrl): Boolean {
    if (entry.status != null && entry.status !in 200..299) return false
    val href = url.resolve(entry.href) ?: return false
    return href.sameOrigin(url) && href.query == null && href.fragment == null &&
        href.pathSegments.dropLastWhile { it.isEmpty() } == url.pathSegments.dropLastWhile { it.isEmpty() }
}

private fun requireFile(path: String) {
    require(path.isNotEmpty() && !path.endsWith('/')) { "Expected a WebDAV file path" }
}

private fun Response.requireSuccess() {
    if (!isSuccessful) throw webDavStatus(code)
}

private val PROPFIND_BODY = """
    <?xml version="1.0" encoding="utf-8"?>
    <d:propfind xmlns:d="DAV:">
      <d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop>
    </d:propfind>
""".trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())

private class StreamUpload(
    private val length: Long?,
    private val context: CoroutineContext,
    private val openSource: () -> InputStream,
) : RequestBody() {
    override fun contentType(): MediaType = "application/zip".toMediaType()
    override fun contentLength(): Long = length ?: -1
    override fun isOneShot(): Boolean = true

    override fun writeTo(sink: BufferedSink) {
        try {
            context.ensureActive()
            val source = localStream(openSource)
            Closeable { localStream { source.close() } }.use {
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    context.ensureActive()
                    val count = localStream { source.read(buffer) }
                    if (count == -1) break
                    sink.write(buffer, 0, count)
                }
            }
        } catch (_: WebDavException.LocalStream) {
            throw RequestBodyIOException(WebDavException.LocalStream())
        } catch (_: CancellationException) {
            if (!context.isActive) throw IOException("WebDAV upload cancelled")
            throw RequestBodyIOException(WebDavException.LocalStream())
        }
    }
}

private inline fun <T> localStream(block: () -> T): T = try {
    block()
} catch (_: IOException) {
    throw WebDavException.LocalStream()
} catch (e: CancellationException) {
    throw e
} catch (_: RuntimeException) {
    throw WebDavException.LocalStream()
}
