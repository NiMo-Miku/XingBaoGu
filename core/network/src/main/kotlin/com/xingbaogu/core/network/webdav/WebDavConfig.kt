package com.xingbaogu.core.network.webdav

import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

public class WebDavConfig private constructor(
    baseUrl: String,
    username: String,
    password: String,
    allowLoopbackHttp: Boolean,
) {
    public constructor(baseUrl: String, username: String, password: String) :
        this(baseUrl, username, password, allowLoopbackHttp = false)

    internal val root: HttpUrl = parseRoot(baseUrl, allowLoopbackHttp)
    internal val credential: String = Credentials.basic(username, password, Charsets.UTF_8)

    init {
        require(username.isNotBlank() && ':' !in username) { "Invalid WebDAV username" }
        require(password.isNotEmpty()) { "Missing WebDAV password" }
    }

    /** Paths contain unescaped names relative to the configured collection. */
    internal fun urlFor(path: String): HttpUrl {
        if (path.isEmpty()) return root
        val segments = path.removeSuffix("/").split('/')
        require(segments.all { it.isNotEmpty() && it != "." && it != ".." && '\\' !in it }) {
            "Invalid WebDAV relative path"
        }
        return root.newBuilder().apply {
            segments.forEach { addPathSegment(it) }
            if (path.endsWith('/')) addPathSegment("")
        }.build()
    }

    internal companion object {
        fun forLoopbackTest(baseUrl: String, username: String, password: String): WebDavConfig =
            WebDavConfig(baseUrl, username, password, allowLoopbackHttp = true)
    }
}

private fun parseRoot(value: String, allowLoopbackHttp: Boolean): HttpUrl {
    val url = requireNotNull(value.toHttpUrlOrNull()) { "Invalid WebDAV URL" }
    require(url.isHttps || (allowLoopbackHttp && url.host in setOf("localhost", "127.0.0.1", "::1"))) {
        "WebDAV requires HTTPS"
    }
    require(url.encodedUsername.isEmpty() && url.encodedPassword.isEmpty()) { "Credentials belong in WebDAV settings" }
    require(url.query == null && url.fragment == null) { "WebDAV URL cannot include a query or fragment" }
    return if (url.encodedPath.endsWith('/')) url else url.newBuilder().addPathSegment("").build()
}

internal fun HttpUrl.sameOrigin(other: HttpUrl): Boolean =
    scheme == other.scheme && host == other.host && port == other.port
