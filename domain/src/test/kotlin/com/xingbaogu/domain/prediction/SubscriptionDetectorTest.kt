package com.xingbaogu.domain.prediction

import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.prediction.SubscriptionCandidate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

internal class SubscriptionDetectorTest {
    @Test
    fun `a remark keyword is enough`() {
        val guesses = SubscriptionDetector.detect(series(0, 30).map { it.copy(remark = "视频 vip") })
        assertEquals("视频 vip", guesses.single().name)
    }

    @Test
    fun `a category keyword is enough without a matching remark`() {
        val guesses = SubscriptionDetector.detect(series(0, 30).map { it.copy(remark = "扣款", categoryName = "云存储服务费") })
        assertEquals("云存储服务费", guesses.single().name)
    }

    @Test
    fun `absent remarks can fall back to the category keyword`() {
        val guesses = SubscriptionDetector.detect(series(0, 30).map { it.copy(remark = null, categoryName = "云存储服务费") })
        assertEquals("云存储服务费", guesses.single().name)
    }

    @Test
    fun `income transfer nonpositive and keywordless items are excluded`() {
        val matching = series(0, 30)
        val excluded = listOf(
            matching.map { it.copy(type = LedgerDisplayType.INCOME) },
            matching.map { it.copy(type = LedgerDisplayType.TRANSFER) },
            matching.map { it.copy(amount = 0.0) },
            matching.map { it.copy(amount = -25.0) },
            matching.map { it.copy(remark = "普通消费") },
        )
        for (items in excluded) assertTrue(SubscriptionDetector.detect(items).isEmpty())
    }

    @Test
    fun `empty input and one bill produce no guess`() {
        assertTrue(SubscriptionDetector.detect(emptyList()).isEmpty())
        assertTrue(SubscriptionDetector.detect(series(0)).isEmpty())
    }

    @Test
    fun `six regular monthly charges predict the next timestamp from the last bill`() {
        val bills = series(0, 30, 60, 90, 120, 150)
            .map { it.copy(time = it.time + BASE_TIME, assetId = 8L) }
        val guess = SubscriptionDetector.detect(bills.reversed()).single()
        assertEquals(30, guess.cycleDays)
        assertEquals(1.0, guess.confidence, 1e-12)
        assertEquals(25.0, guess.amount)
        assertEquals(8L, guess.assetId)
        assertEquals(42L, guess.categoryId)
        assertEquals(BASE_TIME + 150 * DAY_MILLIS, guess.lastBillTime)
        assertEquals(BASE_TIME + 180 * DAY_MILLIS, guess.nextExpectTime)
        assertEquals(guess, SubscriptionDetector.detect(bills).single())
    }

    @ParameterizedTest
    @CsvSource("7, 7", "30, 30", "31, 30", "35, 31", "365, 365")
    fun `cycle matching uses the specified priority`(gap: Int, cycleDays: Int) {
        val guess = SubscriptionDetector.detect(series(0, gap)).single()
        assertEquals(cycleDays, guess.cycleDays)
        assertEquals((gap + cycleDays) * DAY_MILLIS, guess.nextExpectTime)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 5, 9, 24, 25, 36, 60, 335, 395])
    fun `noncyclic gaps and strict tolerance boundaries are rejected`(gap: Int) {
        assertTrue(SubscriptionDetector.detect(series(0, gap)).isEmpty())
    }

    @Test
    fun `fractional day just inside the monthly tolerance is retained`() {
        val bills = series(0, 25).let { listOf(it.first(), it.last().copy(time = it.last().time + 1)) }
        assertEquals(30, SubscriptionDetector.detect(bills).single().cycleDays)
    }

    @Test
    fun `an even gap count uses the upper median`() {
        // Sorted gaps are 24 and 35. The upper median selects 31 days, the mean would select 30.
        val guess = SubscriptionDetector.detect(series(0, 24, 59)).single()
        assertEquals(31, guess.cycleDays)
        assertEquals((1.0 - 5.5 / 35.0) * 0.6 + 0.2, guess.confidence, 1e-12)
    }

    @Test
    fun `deviation at thirty percent is accepted and a larger one is rejected`() {
        // Upper median is 30 and mean absolute deviations are 9 and 9.5 respectively.
        assertEquals(0.62, SubscriptionDetector.detect(series(0, 12, 42)).single().confidence, 1e-12)
        assertTrue(SubscriptionDetector.detect(series(0, 11, 41)).isEmpty())
    }

    @Test
    fun `same time charges have a zero gap and keep deterministic metadata`() {
        val bills = series(0, 30, 60, 90, 90).mapIndexed { index, bill -> bill.copy(assetId = 1L + index) }
        val guess = SubscriptionDetector.detect(bills).single()
        assertEquals(0.45 + (5 / 6.0) * 0.4, guess.confidence, 1e-12)
        assertEquals(5L, guess.assetId)
        assertEquals(guess, SubscriptionDetector.detect(bills.reversed()).single())
    }

    @Test
    fun `exact amount and child category both define the group`() {
        val first = series(0, 30)
        assertTrue(SubscriptionDetector.detect(listOf(first.first(), first.last().copy(amount = 25.01))).isEmpty())
        assertTrue(SubscriptionDetector.detect(listOf(first.first(), first.last().copy(childCategoryId = 43L))).isEmpty())

        val withDifferentCategory = first + first.map { it.copy(childCategoryId = 43L) }
        assertEquals(setOf(42L, 43L), SubscriptionDetector.detect(withDifferentCategory).map { it.categoryId }.toSet())
    }

    @Test
    fun `amount stability rejects only deviations above ten percent of mean`() {
        // Exact grouping prevents varying amounts from reaching the guard through detect().
        assertTrue(hasStableAmounts(listOf(90.01, 109.99)))
        assertTrue(hasStableAmounts(listOf(90.0, 110.0)))
        assertTrue(hasStableAmounts(listOf(0.09, 0.11)))
        assertFalse(hasStableAmounts(listOf(89.99, 110.01)))
    }

    @Test
    fun `display confidence is strictly above point six`() {
        // The preceding deviation limit makes every inferred cycle score at least 0.62.
        assertFalse(isDisplayableConfidence(Math.nextDown(0.6)))
        assertFalse(isDisplayableConfidence(0.6))
        assertTrue(isDisplayableConfidence(Math.nextUp(0.6)))
    }

    @Test
    fun `count score is capped after six occurrences`() {
        val guess = SubscriptionDetector.detect(series(0, 7, 14, 21, 28, 35, 42)).single()
        assertEquals(1.0, guess.confidence, 1e-12)
    }

    @Test
    fun `a predicted timestamp beyond the representable range is rejected`() {
        val first = series(0).single()
        val bills = listOf(first.copy(time = Long.MAX_VALUE - 30 * DAY_MILLIS), first.copy(time = Long.MAX_VALUE))
        assertTrue(SubscriptionDetector.detect(bills).isEmpty())
    }

    private fun series(vararg days: Int): List<SubscriptionCandidate> = days.map { day ->
        SubscriptionCandidate(
            type = LedgerDisplayType.EXPENSE,
            time = day * DAY_MILLIS,
            amount = 25.0,
            assetId = 1L,
            childCategoryId = 42L,
            categoryName = "其他",
            remark = "视频会员",
        )
    }

    private companion object {
        const val DAY_MILLIS = 86_400_000L
        const val BASE_TIME = 1_767_225_600_123L
    }
}
