package com.xingbaogu.core.network.webdav

import java.io.InputStream
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2

public data class WebDavEntry(
    public val href: String,
    public val isCollection: Boolean?,
    public val contentLength: Long?,
    public val lastModified: String?,
    public val status: Int?,
)

internal object WebDavResponseParser {
    fun parse(input: InputStream): List<WebDavEntry> {
        val handler = MultiStatusHandler()
        try {
            val reader = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
                .newSAXParser().xmlReader
            reader.setFeature("http://xml.org/sax/features/external-general-entities", false)
            reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
            reader.contentHandler = handler
            reader.entityResolver = handler
            reader.errorHandler = handler
            reader.parse(InputSource(input))
        } catch (_: SAXException) {
            throw WebDavException.InvalidResponse()
        } catch (_: ParserConfigurationException) {
            throw WebDavException.InvalidResponse()
        }
        return handler.entries
    }
}

private class MultiStatusHandler : DefaultHandler2() {
    val entries = mutableListOf<WebDavEntry>()
    private val path = ArrayDeque<String>()
    private val text = StringBuilder()
    private var href: String? = null
    private var responseStatus: Int? = null
    private var propStatus: Int? = null
    private var entryProps = Properties()
    private var propstat = Properties()

    override fun startDTD(name: String?, publicId: String?, systemId: String?) {
        throw SAXException("DAV responses cannot declare a DTD")
    }

    override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
        throw SAXException("External entities are disabled")

    override fun resolveEntity(name: String?, publicId: String?, baseURI: String?, systemId: String?): InputSource =
        throw SAXException("External entities are disabled")

    override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
        if (path.size >= 64) throw SAXException("DAV response nesting limit exceeded")
        path.addLast(if (uri == "DAV:") localName else "")
        when {
            path.size == 1 && !at("multistatus") -> throw SAXException("Expected DAV multistatus")
            at("multistatus/response") -> {
                href = null
                responseStatus = null
                entryProps = Properties()
            }
            at("multistatus/response/propstat") -> {
                propStatus = null
                propstat = Properties()
            }
            at("$PROP/resourcetype") -> propstat.isCollection = false
            at("$PROP/resourcetype/collection") -> propstat.isCollection = true
        }
        text.setLength(0)
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        if (path.lastOrNull() !in TEXT_FIELDS) return
        if (text.length + length > 16_384) throw SAXException("DAV response field too long")
        text.append(ch, start, length)
    }

    override fun endElement(uri: String, localName: String, qName: String) {
        when {
            at("multistatus/response/href") -> href = text.toString().trim().takeIf { it.isNotEmpty() }
            at("multistatus/response/status") -> responseStatus = parseStatus()
            at("multistatus/response/propstat/status") -> propStatus = parseStatus()
            at("$PROP/getcontentlength") -> propstat.length = text.toString().trim().toLongOrNull()?.takeIf { it >= 0 }
            at("$PROP/getlastmodified") -> propstat.modified = text.toString().trim().takeIf { it.isNotEmpty() }
            at("multistatus/response/propstat") -> {
                val status = propStatus ?: throw SAXException("Missing DAV propstat status")
                if (status in 200..299) entryProps.merge(propstat)
            }
            at("multistatus/response") -> {
                val path = href ?: throw SAXException("Missing DAV href")
                if (entries.size >= 10_000) throw SAXException("DAV response entry limit exceeded")
                entries += WebDavEntry(path, entryProps.isCollection, entryProps.length, entryProps.modified, responseStatus)
            }
        }
        path.removeLast()
        text.setLength(0)
    }

    private fun at(path: String): Boolean = this.path.joinToString("/") == path

    private fun parseStatus(): Int = STATUS.matchEntire(text.toString().trim())?.groupValues?.get(1)?.toInt()
        ?: throw SAXException("Invalid DAV status")

    private class Properties {
        var isCollection: Boolean? = null
        var length: Long? = null
        var modified: String? = null

        fun merge(other: Properties) {
            isCollection = other.isCollection ?: isCollection
            length = other.length ?: length
            modified = other.modified ?: modified
        }
    }

    private companion object {
        const val PROP = "multistatus/response/propstat/prop"
        val STATUS = Regex("HTTP/\\d+(?:\\.\\d+)?\\s+([1-5]\\d{2})(?:\\s+.*)?")
        val TEXT_FIELDS = setOf("href", "status", "getcontentlength", "getlastmodified")
    }
}
