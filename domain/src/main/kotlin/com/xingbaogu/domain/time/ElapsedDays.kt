package com.xingbaogu.domain.time

internal const val MILLIS_PER_DAY: Long = 86_400_000L

/** Elapsed 24-hour periods, including fractions. Clock rollback has zero elapsed time. */
internal fun elapsedDays(start: Long, end: Long): Double {
    if (end < start) return 0.0
    // Subtract before converting to Double, without overflowing a signed Long.
    return (end.toULong() - start.toULong()).toDouble() / MILLIS_PER_DAY
}
