package com.xingbaogu.core.model.statistics

import com.xingbaogu.core.model.Budget
import com.xingbaogu.core.model.SnapshotList
import com.xingbaogu.core.model.requireFinite

/** A calendar day's ISO date, totals and independent ledger presence flag. */
public data class DailyTotals public constructor(
    public val date: String,
    public val expense: Double = 0.0,
    public val income: Double = 0.0,
    public val hasEntries: Boolean = false,
) {
    init {
        requireFinite("expense", expense)
        requireFinite("income", income)
    }
}

@ConsistentCopyVisibility
public data class CalendarMonth private constructor(
    public val bookId: Long,
    public val month: String,
    public val zoneId: String,
    private val daysSnapshot: SnapshotList<DailyTotals>,
) {
    public constructor(
        bookId: Long,
        month: String,
        zoneId: String,
        days: List<DailyTotals>,
    ) : this(
        bookId = bookId,
        month = month,
        zoneId = zoneId,
        daysSnapshot = SnapshotList(days),
    )

    public val days: List<DailyTotals> get() = daysSnapshot

    public fun copy(
        bookId: Long = this.bookId,
        month: String = this.month,
        zoneId: String = this.zoneId,
        days: List<DailyTotals> = this.days,
    ): CalendarMonth = CalendarMonth(
        bookId = bookId,
        month = month,
        zoneId = zoneId,
        days = days,
    )
}

public data class BudgetProgress public constructor(
    public val budget: Budget,
    public val used: Double,
    public val remaining: Double,
    public val isOverspent: Boolean,
) {
    init {
        requireFinite("used", used)
        requireFinite("remaining", remaining)
    }
}
