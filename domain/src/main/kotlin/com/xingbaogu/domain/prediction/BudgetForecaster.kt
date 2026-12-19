package com.xingbaogu.domain.prediction

import com.xingbaogu.core.model.prediction.BudgetForecast
import com.xingbaogu.core.model.statistics.BudgetProgress
import java.time.LocalDate
import java.time.YearMonth

public object BudgetForecaster {
    /** [progress] uses the budget exclusion rule. Supply spending through [now] in its local month. */
    public fun forecast(progress: BudgetProgress, now: LocalDate): BudgetForecast {
        require(progress.budget.month == YearMonth.from(now).toString())
        return forecast(progress.budget.amount, progress.used, now)
    }

    /** [spent] is the eligible spending so far in the month containing [now]. */
    public fun forecast(budget: Double, spent: Double, now: LocalDate): BudgetForecast {
        require(budget.isFinite() && budget >= 0.0)
        require(spent.isFinite())
        val day = now.dayOfMonth
        val daysInMonth = now.lengthOfMonth()
        val dailyAverage = spent / day
        val projectedTotal = spent + dailyAverage * (daysInMonth - day)
        return BudgetForecast(
            budget = budget,
            spent = spent,
            remaining = budget - spent,
            dayOfMonth = day,
            daysInMonth = daysInMonth,
            dailyAvg = dailyAverage,
            projectedTotal = projectedTotal,
            willExceed = projectedTotal > budget,
            projectedExceed = (projectedTotal - budget).coerceAtLeast(0.0),
        )
    }
}
