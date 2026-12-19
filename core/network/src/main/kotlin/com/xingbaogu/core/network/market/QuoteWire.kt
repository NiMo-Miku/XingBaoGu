package com.xingbaogu.core.network.market

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun gbkQuoteFields(bytes: ByteArray, variable: String, separator: Char): List<String> {
    val text = GBK.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    val pattern = Regex("(?:var\\s+)?${Regex.escape(variable)}\\s*=\\s*\"([^\"]*)\"\\s*;?")
    val match = requireNotNull(pattern.matchEntire(text.trim().removePrefix("\uFEFF")))
    return match.groupValues[1].split(separator)
}

internal fun List<String>.numberAt(index: Int): Double {
    val number = requireNotNull(getOrNull(index)?.trim()?.toDoubleOrNull())
    require(number.isFinite())
    return number
}

internal fun providerTime(value: String?, format: DateTimeFormatter, now: () -> Long): Long {
    if (value != null) {
        try {
            return LocalDateTime.parse(value, format).atZone(SHANGHAI).toInstant().toEpochMilli()
        } catch (_: DateTimeException) {
            // Some providers omit the quote time or include a placeholder on inactive symbols.
        }
    }
    return now()
}

private val GBK = Charset.forName("GBK")
private val SHANGHAI = ZoneId.of("Asia/Shanghai")
