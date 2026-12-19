package com.xingbaogu.core.model.habit

import com.xingbaogu.core.model.requireFinite

public data class TransferHabit public constructor(
    public val fromAssetId: Long,
    public val toAssetId: Long,
    public val useCount: Int,
    public val lastUsedAt: Long,
    public val decayedScore: Double,
    public val updatedAt: Long,
) {
    init {
        requireFinite("decayedScore", decayedScore)
    }
}
