package com.xingbaogu.core.model

import com.xingbaogu.core.model.enums.AssetType

public data class Asset public constructor(
    public val id: Long = 0L,
    public val bookId: Long,
    public val name: String,
    public val type: AssetType,
    public val balance: Double,
    public val currency: String = "CNY",
    public val iconUrl: String? = null,
    public val iconUrlNight: String? = null,
    public val groupName: String? = null,
    public val positionWeight: Int = 0,
    public val hide: Boolean = false,
    public val intoTotalAsset: Boolean = true,
    public val remark: String? = null,

    public val creditLimit: Double? = null,
    public val billDay: Int? = null,
    public val repayDay: Int? = null,

    public val fixedDepositStart: Long? = null,
    public val fixedDepositEnd: Long? = null,
    public val fixedDepositRate: Double? = null,

    public val isInterestBearing: Boolean = false,

    public val createTime: Long,
    public val updateTime: Long,
    public val shortName: String? = null,
    public val cardNumber: String? = null,
) {
    init {
        requireFinite("balance", balance)
        requireFinite("creditLimit", creditLimit)
        requireFinite("fixedDepositRate", fixedDepositRate)
    }
}

internal fun requireFinite(field: String, value: Double?): Unit {
    require(value == null || value.isFinite()) { "$field must be finite" }
}
