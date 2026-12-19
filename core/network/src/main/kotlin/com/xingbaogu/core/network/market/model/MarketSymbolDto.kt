package com.xingbaogu.core.network.market.model

import kotlinx.serialization.Serializable

@Serializable
public enum class MarketSymbolGroup { GOLD, FOREIGN_EXCHANGE, EXCHANGE_TRADED_FUND }

@Serializable
public data class MarketSymbolDto(public val symbol: String, public val name: String)
