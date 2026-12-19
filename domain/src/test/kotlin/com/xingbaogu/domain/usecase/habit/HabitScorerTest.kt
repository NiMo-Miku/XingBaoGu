package com.xingbaogu.domain.usecase.habit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.ln
import kotlin.math.sqrt

internal class HabitScorerTest {
    @Test
    fun `two uses are needed for a recommendation`() {
        assertFalse(HabitScorer.shouldRecommend(0))
        assertFalse(HabitScorer.shouldRecommend(1))
        assertTrue(HabitScorer.shouldRecommend(2))
    }

    @Test
    fun `fresh score is the natural logarithm of one plus count`() {
        assertEquals(0.0, HabitScorer.score(0, 0L, 0L))
        assertEquals(ln(1.0 + 8), HabitScorer.score(8, 10L, 10L), TOLERANCE)
    }

    @ParameterizedTest
    @CsvSource("0, 1.0", "15, 0.7071067811865476", "30, 0.5", "90, 0.125")
    fun `score decays with a thirty day half life`(days: Int, factor: Double) {
        assertEquals(ln(3.0) * factor, HabitScorer.score(2, 0L, days * DAY_MILLIS), TOLERANCE)
    }

    @Test
    fun `a fractional day still decays the score`() {
        val halfDay = HabitScorer.score(2, 0L, DAY_MILLIS / 2)
        val fullDay = HabitScorer.score(2, 0L, DAY_MILLIS)
        assertTrue(halfDay < ln(3.0))
        assertEquals(sqrt(ln(3.0) * fullDay), halfDay, TOLERANCE)
    }

    @Test
    fun `recent use beats equally frequent old use and can beat higher frequency`() {
        val now = 90 * DAY_MILLIS
        val recent = HabitScorer.score(4, now, now)
        assertTrue(recent > HabitScorer.score(4, now - DAY_MILLIS, now))
        assertTrue(recent > HabitScorer.score(100, 0L, now))
    }

    @Test
    fun `clock rollback gives no extra weight`() {
        assertEquals(HabitScorer.score(7, 0L, 0L), HabitScorer.score(7, Long.MAX_VALUE, Long.MIN_VALUE))
    }

    @Test
    fun `extreme forward time does not wrap around`() {
        assertEquals(0.0, HabitScorer.score(7, Long.MIN_VALUE, Long.MAX_VALUE))
    }

    @Test
    fun `a very large count scores without integer overflow`() {
        assertEquals(ln(1.0 + Int.MAX_VALUE), HabitScorer.score(Int.MAX_VALUE, 0L, 0L), TOLERANCE)
    }

    @Test
    fun `negative count is invalid`() {
        assertThrows(IllegalArgumentException::class.java) { HabitScorer.score(-1, 0L, 0L) }
        assertFalse(HabitScorer.shouldRecommend(-1))
    }

    @Test
    fun `strong hint starts at a ratio of one point three`() {
        assertFalse(HabitScorer.shouldHighlight(1.299, 1.0))
        assertTrue(HabitScorer.shouldHighlight(1.3, 1.0))
        assertTrue(HabitScorer.shouldHighlight(1.301, 1.0))
        assertFalse(HabitScorer.shouldHighlight(1.0, 1.0))
        assertFalse(HabitScorer.shouldHighlight(0.0, 0.0))
        assertTrue(HabitScorer.shouldHighlight(1.0, 0.0))
    }

    @Test
    fun `single candidate gets a strong hint`() {
        assertTrue(HabitScorer.shouldHighlight(1.0, null))
    }

    private companion object {
        const val DAY_MILLIS = 86_400_000L
        const val TOLERANCE = 1e-12
    }
}
