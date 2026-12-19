package com.xingbaogu.core.database.backup

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/** Excel serial dates are local calendar values, never Unix timestamps. */
internal object XlsxCellValues {
    private val dateFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")

    fun dateStyle(format: String): Boolean {
        val cleaned = format.replace(Regex("\"[^\"]*\"|\\\\.|\\[[^]]*]"), "").lowercase(java.util.Locale.ROOT)
        return cleaned.any { it in "ymdhs" }
    }

    fun numeric(raw: String, date: Boolean, date1904: Boolean): String {
        val number = raw.toBigDecimalOrNull()
        corruptUnless(number != null && number.precision() <= 100 && number.scale() in -100..100, "XLSX 数值无效")
        if (!date) return number!!.stripTrailingZeros().toPlainString()
        corruptUnless(number!!.signum() >= 0 && number <= BigDecimal("2958465.99999999"), "XLSX 日期序号无效")
        val day = number.setScale(0, RoundingMode.FLOOR).toLong()
        corruptUnless(date1904 || day != 60L, "Excel 虚构日期 1900-02-29 无效")
        val base = if (date1904) LocalDate.of(1904, 1, 1) else LocalDate.of(1899, 12, 31)
        val days = if (!date1904 && day > 60) day - 1 else day
        val seconds = number.subtract(BigDecimal(day)).multiply(BigDecimal(86400)).setScale(0, RoundingMode.HALF_UP).toLong()
        val value = base.plusDays(days).atStartOfDay().plusSeconds(seconds)
        corruptUnless(value.year in 1..9999, "XLSX 日期超限")
        return value.format(dateFormat)
    }

    fun isoDate(raw: String): String {
        val parsed = runCatching { OffsetDateTime.parse(raw).toLocalDateTime() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(raw) }.getOrNull()
            ?: runCatching { LocalDate.parse(raw).atStartOfDay() }.getOrNull()
        corruptUnless(parsed != null && parsed.year in 1..9999, "XLSX 日期文本无效")
        return parsed!!.format(dateFormat)
    }
}
