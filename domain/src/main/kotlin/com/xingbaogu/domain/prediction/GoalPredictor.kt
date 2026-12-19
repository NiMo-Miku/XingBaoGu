package com.xingbaogu.domain.prediction

import com.xingbaogu.core.model.prediction.GoalForecast
import com.xingbaogu.core.model.prediction.GoalForecastStatus
import com.xingbaogu.core.model.statistics.DailyTotals
import java.time.LocalDate
import kotlin.math.ceil

public object GoalPredictor {
    /** Uses daily SQL totals in the 30 calendar days ending on [now], including zero days supplied by the caller. */
    public fun forecast(
        target: Double,
        saved: Double,
        history: List<DailyTotals>,
        now: LocalDate,
        deadline: LocalDate? = null,
    ): GoalForecast {
        require(target.isFinite() && target >= 0.0 && saved.isFinite())
        if (saved >= target) {
            return GoalForecast(target, saved, 0.0, 0, now.toString(), true, GoalForecastStatus.REACHED)
        }

        val lastDay = now.toEpochDay()
        val recent = history.filter { LocalDate.parse(it.date).toEpochDay() in (lastDay - 29)..lastDay }
        val dailyRate = if (recent.isEmpty()) 0.0 else recent.sumOf { it.income - it.expense } / recent.size
        val days = ceil((target - saved) / dailyRate)
        if (dailyRate <= 0 || days > Int.MAX_VALUE || days > LocalDate.MAX.toEpochDay() - lastDay) {
            return GoalForecast(target, saved, dailyRate, null, null, false, GoalForecastStatus.UNAVAILABLE)
        }

        val daysNeeded = days.toInt().coerceAtLeast(1)
        val expectedDate = now.plusDays(daysNeeded.toLong())
        return GoalForecast(
            target, saved, dailyRate, daysNeeded, expectedDate.toString(),
            deadline == null || expectedDate <= deadline, GoalForecastStatus.PROJECTED,
        )
    }
}
