package com.xingbaogu.core.model.statistics

import com.xingbaogu.core.model.SnapshotList
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.requireFinite

public data class StatisticsSetting public constructor(
    public val id: Long = 1L,
    public val defaultRange: Int = 1,
    public val showCategoryChart: Boolean = true,
    public val showTrendChart: Boolean = true,
    public val showAssetChart: Boolean = true,
    public val startDayOfMonth: Int = 1,
    public val updateTime: Long,
)

public enum class StatisticsDimension {
    EXPENSE,
    INCOME,
    ASSET,
}

public data class StatisticsQuery public constructor(
    public val bookId: Long,
    public val zoneId: String,
    public val range: TimeRange,
    public val dimension: StatisticsDimension = StatisticsDimension.EXPENSE,
    public val includeHiddenAssets: Boolean = false,
    public val parentCategoryId: Long? = null,
)

/** 全账本累计：已记账笔数与首笔账单时间（无账单时 firstBillTime 为 null）。 */
public data class LedgerSummary public constructor(
    public val billCount: Long,
    public val firstBillTime: Long?,
) {
    init {
        require(billCount >= 0) { "billCount must not be negative" }
    }
}

public data class CategoryStat public constructor(
    /** Null for the combined "other" slice. */
    public val categoryId: Long?,
    public val name: String,
    public val total: Double,
    public val count: Int,
    public val percentage: Double,
) {
    init {
        requireFinite("total", total)
        requireFinite("percentage", percentage)
    }
}

public data class AssetStat public constructor(
    public val assetId: Long,
    public val name: String,
    public val openingBalance: Double,
    public val inflow: Double,
    public val outflow: Double,
    public val closingBalance: Double,
) {
    init {
        requireFinite("openingBalance", openingBalance)
        requireFinite("inflow", inflow)
        requireFinite("outflow", outflow)
        requireFinite("closingBalance", closingBalance)
    }
}

public data class TrendPoint public constructor(
    /** ISO date of the start of this day, week or month bucket. */
    public val date: String,
    public val expense: Double,
    public val income: Double,
) {
    init {
        requireFinite("expense", expense)
        requireFinite("income", income)
    }
}

@ConsistentCopyVisibility
public data class StatisticsData private constructor(
    public val totalExpense: Double,
    public val totalIncome: Double,
    public val balance: Double,
    public val dailyAverage: Double,
    private val categoriesSnapshot: SnapshotList<CategoryStat>,
    private val assetsSnapshot: SnapshotList<AssetStat>,
    private val trendSnapshot: SnapshotList<TrendPoint>,
) {
    public constructor(
        totalExpense: Double,
        totalIncome: Double,
        balance: Double,
        dailyAverage: Double,
        categories: List<CategoryStat> = emptyList(),
        assets: List<AssetStat> = emptyList(),
        trend: List<TrendPoint> = emptyList(),
    ) : this(
        totalExpense = totalExpense,
        totalIncome = totalIncome,
        balance = balance,
        dailyAverage = dailyAverage,
        categoriesSnapshot = SnapshotList(categories),
        assetsSnapshot = SnapshotList(assets),
        trendSnapshot = SnapshotList(trend),
    )

    public val categories: List<CategoryStat> get() = categoriesSnapshot
    public val assets: List<AssetStat> get() = assetsSnapshot
    public val trend: List<TrendPoint> get() = trendSnapshot

    init {
        requireFinite("totalExpense", totalExpense)
        requireFinite("totalIncome", totalIncome)
        requireFinite("balance", balance)
        requireFinite("dailyAverage", dailyAverage)
    }

    public fun copy(
        totalExpense: Double = this.totalExpense,
        totalIncome: Double = this.totalIncome,
        balance: Double = this.balance,
        dailyAverage: Double = this.dailyAverage,
        categories: List<CategoryStat> = this.categories,
        assets: List<AssetStat> = this.assets,
        trend: List<TrendPoint> = this.trend,
    ): StatisticsData = StatisticsData(
        totalExpense = totalExpense,
        totalIncome = totalIncome,
        balance = balance,
        dailyAverage = dailyAverage,
        categories = categories,
        assets = assets,
        trend = trend,
    )
}
