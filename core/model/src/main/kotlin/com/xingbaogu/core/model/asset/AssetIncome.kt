package com.xingbaogu.core.model.asset

import com.xingbaogu.core.model.requireFinite

public data class AssetIncome public constructor(
    public val id: Long = 0L,
    public val assetId: Long,
    public val fundCode: String,
    public val fundName: String,
    public val lastSyncDate: String?,
    public val lastSyncTime: Long,
    public val autoSync: Boolean = true,
    /** 最近一次万份收益，用于离线展示 */
    public val lastYield: Double? = null,
    public val updateTime: Long,
) {
    init {
        requireFinite("lastYield", lastYield)
    }
}
