package com.xingbaogu.core.network.market.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
public data class FundYieldDto(
    public val date: LocalDate,
    public val tenThousandYield: Double,
)

@Serializable
public enum class FundValueKind { TEN_THOUSAND_YIELD, NAV }

/** Latest published fund valuation or yield. The source may omit an unpublished date or value. */
@Serializable
public data class FundInfoDto(
    public val code: String,
    public val name: String,
    public val valueKind: FundValueKind,
    public val date: LocalDate?,
    public val value: Double?,
)
