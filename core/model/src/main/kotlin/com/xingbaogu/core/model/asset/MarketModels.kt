package com.xingbaogu.core.model.asset

import com.xingbaogu.core.model.requireFinite

public data class FundYield public constructor(
    public val fundCode: String,
    public val date: String,
    public val tenThousandYield: Double,
    public val source: String,
    public val isStale: Boolean = false,
) {
    init {
        requireFinite("tenThousandYield", tenThousandYield)
    }
}

public data class FundInfo public constructor(
    public val fundCode: String,
    public val fundName: String,
    public val isMoneyMarket: Boolean,
    public val source: String,
    public val isStale: Boolean = false,
)

public data class Quote public constructor(
    public val symbol: String,
    public val name: String,
    public val price: Double,
    public val changePercent: Double,
    public val timestamp: Long,
    public val source: String,
    public val isStale: Boolean = false,
) {
    init {
        requireFinite("price", price)
        requireFinite("changePercent", changePercent)
    }
}
