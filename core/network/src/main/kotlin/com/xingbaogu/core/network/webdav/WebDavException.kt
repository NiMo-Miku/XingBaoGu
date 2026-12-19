package com.xingbaogu.core.network.webdav

import com.xingbaogu.core.network.NetworkException

public sealed class WebDavException protected constructor(message: String) : NetworkException(message) {
    public class Auth : WebDavException("WebDAV authentication failed")
    public class Permission : WebDavException("WebDAV permission denied")
    public class Path : WebDavException("WebDAV path not found")
    public class MethodNotAllowed : WebDavException("WebDAV method not allowed")
    public class Quota : WebDavException("WebDAV storage quota exceeded")
    public class Server(public val status: Int) : WebDavException("WebDAV server error ($status)")
    public class Timeout : WebDavException("WebDAV request timed out")
    public class Transport : WebDavException("WebDAV transport failed")
    public class LocalStream : WebDavException("WebDAV local stream failed")
    public class InvalidResponse : WebDavException("Invalid WebDAV response")
    public class EmptyBody : WebDavException("Empty WebDAV response body")
    public class Unexpected(public val status: Int) : WebDavException("Unexpected WebDAV status ($status)")
}

internal fun webDavStatus(status: Int): WebDavException = when (status) {
    401 -> WebDavException.Auth()
    403 -> WebDavException.Permission()
    404 -> WebDavException.Path()
    405 -> WebDavException.MethodNotAllowed()
    507 -> WebDavException.Quota()
    in 500..599 -> WebDavException.Server(status)
    else -> WebDavException.Unexpected(status)
}
