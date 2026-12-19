package com.xingbaogu.domain.prediction

import com.xingbaogu.core.model.statistics.TrendPoint

public object SpendingForecaster {
    private val weights = listOf(0.5, 0.3, 0.2)

    /** Uses completed monthly expense buckets with ISO dates, excluding months above three times the median. */
    public fun predictNextMonth(history: List<TrendPoint>): Double {
        if (history.isEmpty()) return 0.0

        val expenses = history.map { it.expense }.sorted()
        val middle = expenses.size / 2
        val median = if (expenses.size % 2 == 0) {
            expenses[middle - 1] / 2 + expenses[middle] / 2
        } else {
            expenses[middle]
        }
        val recent = history.filter { it.expense <= median * 3 }
            .sortedByDescending { it.date }
            .take(weights.size)
        val totalWeight = weights.take(recent.size).sum()
        return recent.zip(weights).sumOf { (point, weight) -> point.expense * (weight / totalWeight) }
    }
}
