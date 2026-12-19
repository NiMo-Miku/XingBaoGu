package com.xingbaogu.domain.usecase.habit

import com.xingbaogu.domain.time.elapsedDays
import kotlin.math.ln1p
import kotlin.math.pow

public object HabitScorer {
    private const val HALF_LIFE_DAYS = 30
    private const val MIN_USE_COUNT = 2
    private const val HIGHLIGHT_RATIO = 1.3

    /** ln(1 + useCount) × 0.5^(daysSinceLastUse / 30), using elapsed 24-hour periods. */
    public fun score(useCount: Int, lastUsedAt: Long, now: Long): Double {
        require(useCount >= 0) { "Habit use count must be non-negative" }
        return ln1p(useCount.toDouble()) * 0.5.pow(elapsedDays(lastUsedAt, now) / HALF_LIFE_DAYS)
    }

    /** Apply to the highest scoring eligible candidate. */
    public fun shouldRecommend(useCount: Int): Boolean = useCount >= MIN_USE_COUNT

    /** A single candidate gets a strong hint. A tie only gets a weak hint. */
    public fun shouldHighlight(bestScore: Double, secondScore: Double?): Boolean =
        secondScore == null || bestScore / secondScore >= HIGHLIGHT_RATIO
}
