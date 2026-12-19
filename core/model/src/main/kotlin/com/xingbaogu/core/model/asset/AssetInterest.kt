package com.xingbaogu.core.model.asset

import com.xingbaogu.core.model.requireFinite

public data class AssetInterest public constructor(
    public val id: Long = 0L,
    public val assetId: Long,
    public val date: String,
    public val balance: Double,
    public val tenThousandYield: Double,
    public val interest: Double,
    public val billId: Long? = null,
    public val updateTime: Long,
) {
    init {
        requireFinite("balance", balance)
        requireFinite("tenThousandYield", tenThousandYield)
        requireFinite("interest", interest)
    }
}
