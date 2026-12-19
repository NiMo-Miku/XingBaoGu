package com.xingbaogu.domain.prediction

import com.xingbaogu.domain.usecase.asset.InterestCalculator

public object FundIncomeForecaster {
    public fun forecast(balance: Double, tenThousandYield: Double, days: Int): Double {
        require(days >= 0)
        return InterestCalculator.dailyInterest(balance, tenThousandYield) * days
    }

    /** [annualRate] is a fraction, for example 0.0143 for 1.43%. */
    public fun forecastByAnnualRate(balance: Double, annualRate: Double, days: Int): Double {
        require(balance.isFinite() && annualRate.isFinite() && days >= 0)
        return balance * (annualRate / 365.0) * days
    }

    /** The daily yields are ordered newest first. Returns zero when fewer than seven days are available. */
    public fun calculateSevenDayAnnualRate(last7Yields: List<Double>): Double {
        if (last7Yields.size < 7) return 0.0
        val recent = last7Yields.take(7)
        require(recent.all(InterestCalculator::validateYield))
        return recent.average() * 365 / 10_000.0
    }
}
