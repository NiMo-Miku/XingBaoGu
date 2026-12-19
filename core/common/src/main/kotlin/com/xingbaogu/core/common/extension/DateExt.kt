package com.xingbaogu.core.common.extension

import com.xingbaogu.core.model.bill.TimeRange
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Converts `[this, endExclusive)` in [timeZone] to the ledger's epoch-millisecond interval. */
public fun LocalDate.toTimeRange(endExclusive: LocalDate, timeZone: TimeZone): TimeRange {
    require(this <= endExclusive) { "The start date must be on or before the end date" }
    return TimeRange(
        startInclusive = atStartOfDayIn(timeZone).toEpochMilliseconds(),
        endExclusive = endExclusive.atStartOfDayIn(timeZone).toEpochMilliseconds(),
    )
}

public operator fun TimeRange.contains(epochMillis: Long): Boolean =
    epochMillis >= startInclusive && epochMillis < endExclusive

/** Uses consecutive local dates so a day can be shorter or longer than 24 hours. */
public fun LocalDate.dayRange(timeZone: TimeZone): TimeRange =
    toTimeRange(plus(1, DateTimeUnit.DAY), timeZone)

/** Returns the week containing this date, starting on [firstDayOfWeek]. */
public fun LocalDate.weekRange(
    timeZone: TimeZone,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
): TimeRange {
    val daysSinceStart = (dayOfWeek.isoDayNumber - firstDayOfWeek.isoDayNumber + 7) % 7
    val start = minus(daysSinceStart, DateTimeUnit.DAY)
    return start.toTimeRange(start.plus(1, DateTimeUnit.WEEK), timeZone)
}

/** Returns the monthly cycle containing this date, clamping short months to their last day. */
public fun LocalDate.monthRange(timeZone: TimeZone, startDayOfMonth: Int = 1): TimeRange {
    require(startDayOfMonth in 1..31) { "The monthly start day must be in 1..31" }
    val month = LocalDate(year, monthNumber, 1)
    val start = month.cycleBoundary(startDayOfMonth)
    return if (this < start) {
        month.minus(1, DateTimeUnit.MONTH).cycleBoundary(startDayOfMonth).toTimeRange(start, timeZone)
    } else {
        val end = month.plus(1, DateTimeUnit.MONTH).cycleBoundary(startDayOfMonth)
        start.toTimeRange(end, timeZone)
    }
}

/** Returns the calendar year containing this date. */
public fun LocalDate.yearRange(timeZone: TimeZone): TimeRange {
    val start = LocalDate(year, 1, 1)
    return start.toTimeRange(start.plus(1, DateTimeUnit.YEAR), timeZone)
}

private fun LocalDate.cycleBoundary(startDayOfMonth: Int): LocalDate {
    val lastDayOfMonth = plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).dayOfMonth
    return LocalDate(year, monthNumber, minOf(startDayOfMonth, lastDayOfMonth))
}
