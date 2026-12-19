package com.xingbaogu.domain.usecase.asset

public object InterestCalculator {
    /** 每日收益 = 余额 / 10000 × 当日万份收益。保留计算精度。 */
    public fun dailyInterest(balance: Double, tenThousandYield: Double): Double {
        require(balance.isFinite()) { "Balance must be finite" }
        require(validateYield(tenThousandYield)) { "Ten-thousand yield must be in 0.0..5.0" }
        return balance / 10_000.0 * tenThousandYield
    }

    public fun validateYield(tenThousandYield: Double): Boolean = tenThousandYield in 0.0..5.0
}
