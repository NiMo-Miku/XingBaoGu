package com.xingbaogu.core.network.market

import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.market.model.MarketSource

public sealed class MarketException protected constructor(message: String) : NetworkException(message) {
    public class InvalidResponse(public val source: MarketSource) : MarketException("Invalid $source market response")
    public class HttpStatus(public val source: MarketSource, public val status: Int) :
        MarketException("$source market HTTP status $status")
    public class Timeout(public val source: MarketSource) : MarketException("$source market request timed out")
    public class Transport(public val source: MarketSource) : MarketException("$source market transport failed")
    public class UnsupportedFundType : MarketException("Unsupported or unknown fund type for this operation")
    public class Unavailable(public val budgetExhausted: Boolean, public val failures: List<MarketException>) :
        MarketException(if (budgetExhausted) "Market quote time budget exhausted" else "Market quote unavailable")
}
