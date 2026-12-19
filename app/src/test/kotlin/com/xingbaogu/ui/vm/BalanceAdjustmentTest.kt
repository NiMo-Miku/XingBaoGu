package com.xingbaogu.ui.vm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BalanceAdjustmentTest {
    @Test fun fractionalNoiseDoesNotCreateAdjustment() {
        assertEquals("0.00", adjustmentDelta(0.1 + 0.2, 0.3).toPlainString())
        assertEquals("0.00", adjustmentDelta(123.00000000001, 123.0).toPlainString())
    }

    @Test fun adjustmentMatchesDisplayedCentsAcrossZero() {
        assertEquals("0.01", adjustmentDelta(19.99, 20.0).toPlainString())
        assertEquals("-0.02", adjustmentDelta(0.01, -0.01).toPlainString())
        assertEquals("-1.01", adjustmentDelta(0.0, -1.005).toPlainString())
    }
}
