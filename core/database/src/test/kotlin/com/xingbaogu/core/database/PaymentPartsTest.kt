package com.xingbaogu.core.database

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class PaymentPartsTest {
    private val codec = Converters()

    @Test fun oldRowsAndSplitPaymentsRoundTrip() {
        assertEquals(emptyMap<Long, Double>(), codec.toPaymentParts("{}"))
        val parts = mapOf(1L to 3.25, Long.MAX_VALUE to 1.75)
        assertEquals(parts, codec.toPaymentParts(codec.fromPaymentParts(parts)))
    }

    @Test
    fun malformedPartCannotDisappear() {
        assertThrows(IllegalArgumentException::class.java) {
            codec.toPaymentParts("""{"1":2.0,"2":null}""")
        }
    }
}
