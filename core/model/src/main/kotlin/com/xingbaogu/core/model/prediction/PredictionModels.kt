package com.xingbaogu.core.model.prediction

import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.requireFinite

public data class SubscriptionCandidate public constructor(
    public val type: LedgerDisplayType,
    public val time: Long,
    public val amount: Double,
    public val assetId: Long,
    public val childCategoryId: Long,
    public val categoryName: String,
    public val remark: String? = null,
) {
    init {
        requireFinite("amount", amount)
    }
}

public data class SubscriptionGuess public constructor(
    public val name: String,
    public val amount: Double,
    public val cycleDays: Int,
    public val assetId: Long?,
    public val categoryId: Long,
    public val lastBillTime: Long,
    public val nextExpectTime: Long,
    public val confidence: Double,
) {
    init {
        requireFinite("amount", amount)
        requireFinite("confidence", confidence)
    }
}

public data class BudgetForecast public constructor(
    public val budget: Double,
    public val spent: Double,
    public val remaining: Double,
    public val dayOfMonth: Int,
    public val daysInMonth: Int,
    public val dailyAvg: Double,
    public val projectedTotal: Double,
    public val willExceed: Boolean,
    public val projectedExceed: Double,
) {
    init {
        requireFinite("budget", budget)
        requireFinite("spent", spent)
        requireFinite("remaining", remaining)
        requireFinite("dailyAvg", dailyAvg)
        requireFinite("projectedTotal", projectedTotal)
        requireFinite("projectedExceed", projectedExceed)
    }
}

public enum class GoalForecastStatus {
    REACHED,
    PROJECTED,
    UNAVAILABLE,
}

public data class GoalForecast public constructor(
    public val target: Double,
    public val saved: Double,
    public val dailyRate: Double,
    public val daysNeeded: Int?,
    public val expectedDate: String?,
    public val onTrack: Boolean,
    public val status: GoalForecastStatus,
) {
    init {
        requireFinite("target", target)
        requireFinite("saved", saved)
        requireFinite("dailyRate", dailyRate)
    }
}
