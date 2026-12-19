package com.xingbaogu.core.model.asset

import com.xingbaogu.core.model.requireFinite

public data class AssetHistory public constructor(
    public val id: Long = 0L,
    public val assetId: Long,
    public val date: String,
    public val balance: Double,
    public val updateTime: Long,
) {
    init {
        requireFinite("balance", balance)
    }
}
