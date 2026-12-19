package com.xingbaogu.core.network.market.model

import kotlinx.serialization.Serializable

@Serializable
public enum class MarketSource { EAST_MONEY, SINA, TENCENT }

@Serializable
public data class QuoteDto(
    public val symbol: String,
    public val name: String,
    public val price: Double,
    public val changePercent: Double,
    /** Epoch milliseconds. Uses the fetch time when the provider omits a usable timestamp. */
    public val timestamp: Long,
    public val source: MarketSource,
    public val isStale: Boolean = false,
)
