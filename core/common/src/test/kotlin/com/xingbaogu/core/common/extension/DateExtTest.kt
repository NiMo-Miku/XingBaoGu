package com.xingbaogu.core.common.extension

import com.xingbaogu.core.model.bill.TimeRange
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class DateExtTest {
    @Test
    fun `local dates yield a half-open range in the requested time zone`() {
        val start = LocalDate(2024, 2, 29)
        val end = LocalDate(2024, 3, 2)
        val range = start.toTimeRange(end, TimeZone.of("Asia/Shanghai"))

        assertEquals(utcRange("2024-02-28T16:00:00Z", "2024-03-01T16:00:00Z"), range)
        assertFalse(range.startInclusive - 1 in range)
        assertTrue(range.startInclusive in range)
        assertTrue(range.endExclusive - 1 in range)
        assertFalse(range.endExclusive in range)
    }

    @Test
    fun `equal endpoints yield an empty range and reversed dates are rejected`() {
        val day = LocalDate(2024, 2, 29)
        val range = day.toTimeRange(day, TimeZone.UTC)

        assertEquals(range.startInclusive, range.endExclusive)
        assertFalse(range.startInclusive in range)
        assertThrows(IllegalArgumentException::class.java) {
            day.toTimeRange(LocalDate(2024, 2, 28), TimeZone.UTC)
        }
    }

    @Test
    fun `spring forward creates a 23-hour day`() {
        val range = LocalDate(2024, 3, 10).dayRange(TimeZone.of("America/New_York"))

        assertEquals(utcRange("2024-03-10T05:00:00Z", "2024-03-11T04:00:00Z"), range)
    }

    @Test
    fun `fall back includes both occurrences of a repeated local time`() {
        val range = LocalDate(2024, 11, 3).dayRange(TimeZone.of("America/New_York"))

        assertEquals(utcRange("2024-11-03T04:00:00Z", "2024-11-04T05:00:00Z"), range)
        assertTrue(epochMillis("2024-11-03T05:30:00Z") in range)
        assertTrue(epochMillis("2024-11-03T06:30:00Z") in range)
    }

    @Test
    fun `a skipped calendar day yields an empty range at the next valid boundary`() {
        val zone = TimeZone.of("Pacific/Apia")
        val skipped = LocalDate(2011, 12, 30).dayRange(zone)

        assertEquals(utcRange("2011-12-30T10:00:00Z", "2011-12-30T10:00:00Z"), skipped)
        assertEquals(LocalDate(2011, 12, 29).dayRange(zone).endExclusive, skipped.startInclusive)
        assertEquals(LocalDate(2011, 12, 31).dayRange(zone).startInclusive, skipped.endExclusive)
    }

    @Test
    fun `week starts on the requested weekday across a DST change`() {
        val day = LocalDate(2024, 3, 10)
        val zone = TimeZone.of("America/New_York")

        assertEquals(utcRange("2024-03-04T05:00:00Z", "2024-03-11T04:00:00Z"), day.weekRange(zone))
        assertEquals(
            utcRange("2024-03-10T05:00:00Z", "2024-03-17T04:00:00Z"),
            day.weekRange(zone, DayOfWeek.SUNDAY),
        )
    }

    @Test
    fun `month and year ranges follow the local calendar`() {
        val day = LocalDate(2024, 2, 29)
        val zone = TimeZone.of("Asia/Shanghai")

        assertEquals(utcRange("2024-01-31T16:00:00Z", "2024-02-29T16:00:00Z"), day.monthRange(zone))
        assertEquals(utcRange("2023-12-31T16:00:00Z", "2024-12-31T16:00:00Z"), day.yearRange(zone))
    }

    @Test
    fun `custom monthly cycles clamp short months without losing the configured start day`() {
        val previousCycle = LocalDate(2024, 2, 28).monthRange(TimeZone.UTC, startDayOfMonth = 31)
        val nextCycle = LocalDate(2024, 2, 29).monthRange(TimeZone.UTC, startDayOfMonth = 31)

        assertEquals(utcRange("2024-01-31T00:00:00Z", "2024-02-29T00:00:00Z"), previousCycle)
        assertEquals(utcRange("2024-02-29T00:00:00Z", "2024-03-31T00:00:00Z"), nextCycle)
        assertEquals(previousCycle.endExclusive, nextCycle.startInclusive)
    }

    @Test
    fun `custom monthly cycles can start in the previous year`() {
        val range = LocalDate(2024, 1, 1).monthRange(TimeZone.UTC, startDayOfMonth = 15)

        assertEquals(utcRange("2023-12-15T00:00:00Z", "2024-01-15T00:00:00Z"), range)
        assertThrows(IllegalArgumentException::class.java) {
            LocalDate(2024, 1, 1).monthRange(TimeZone.UTC, startDayOfMonth = 32)
        }
    }

    private fun utcRange(start: String, end: String): TimeRange = TimeRange(epochMillis(start), epochMillis(end))

    private fun epochMillis(instant: String): Long = Instant.parse(instant).toEpochMilliseconds()
}
