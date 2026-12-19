package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.extension.formatAmount
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class InterestCalculatorTest {
    @Test
    fun `verified example retains precision for storage and rounds to 018 for display`() {
        val interest = InterestCalculator.dailyInterest(7_296.60, 0.2433)
        assertEquals(0.177526278, interest, 1e-12)
        assertEquals("0.18", interest.formatAmount(Locale.ROOT))
    }

    @Test
    fun `zero balance accrues zero`() {
        assertEquals(0.0, InterestCalculator.dailyInterest(0.0, 0.2433))
    }

    @ParameterizedTest
    @ValueSource(doubles = [0.0, 5.0])
    fun `both yield endpoints are accepted`(yieldValue: Double) {
        assertTrue(InterestCalculator.validateYield(yieldValue))
        assertEquals(yieldValue, InterestCalculator.dailyInterest(10_000.0, yieldValue))
    }

    @ParameterizedTest
    @ValueSource(doubles = [-0.01, 5.0000001, 99.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY])
    fun `invalid yields cannot be calculated`(yieldValue: Double) {
        assertFalse(InterestCalculator.validateYield(yieldValue))
        assertThrows(IllegalArgumentException::class.java) { InterestCalculator.dailyInterest(10_000.0, yieldValue) }
    }

    @ParameterizedTest
    @ValueSource(doubles = [Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY])
    fun `non finite balances are rejected`(balance: Double) {
        assertThrows(IllegalArgumentException::class.java) { InterestCalculator.dailyInterest(balance, 0.25) }
    }
}
