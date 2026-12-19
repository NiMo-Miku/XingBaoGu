package com.xingbaogu.core.common.extension

import java.util.Currency
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

internal class DoubleExtTest {
    @Test
    fun `amount uses locale-specific grouping and decimal separators`() {
        assertEquals("1,234.50", 1234.5.formatAmount(Locale.US))
        assertEquals("1.234,50", 1234.5.formatAmount(Locale.GERMANY))
    }

    @Test
    fun `explicit currency controls the notation independently of locale`() {
        assertEquals("€1,234.50", 1234.5.formatAmount(Locale.US, currency = Currency.getInstance("EUR")))
    }

    @Test
    fun `display rounds decimal ties away from zero`() {
        assertEquals("1.01", 1.005.formatAmount(Locale.US))
        assertEquals("-1.01", (-1.005).formatAmount(Locale.US))
        assertEquals("10.00", 9.995.formatAmount(Locale.US))
    }

    @Test
    fun `display can use zero or additional fractional digits`() {
        assertEquals("2", 1.5.formatAmount(Locale.US, fractionDigits = 0))
        assertEquals("1.234500", 1.2345.formatAmount(Locale.US, fractionDigits = 6))
        val subnormal = Double.MIN_VALUE.formatAmount(Locale.US, fractionDigits = 325)
        assertEquals("0.${"0".repeat(323)}49", subnormal)
    }

    @Test
    fun `formatting leaves the original amount available at full precision`() {
        val dailyIncome = 0.1775

        assertEquals("0.18", dailyIncome.formatAmount(Locale.US))
        assertEquals("0.1775", dailyIncome.formatAmount(Locale.US, fractionDigits = 4))
    }

    @Test
    fun `amounts that round to zero display without a negative sign`() {
        assertEquals("0.00", (-0.0).formatAmount(Locale.US))
        assertEquals("0.00", (-0.004).formatAmount(Locale.US))
    }

    @Test
    fun `non-finite amounts and out-of-range precision are rejected`() {
        for (amount in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { amount.formatAmount(Locale.US) }
        }
        assertThrows(IllegalArgumentException::class.java) { 1.0.formatAmount(Locale.US, fractionDigits = -1) }
        assertThrows(IllegalArgumentException::class.java) { 1.0.formatAmount(Locale.US, fractionDigits = 341) }
    }
}
