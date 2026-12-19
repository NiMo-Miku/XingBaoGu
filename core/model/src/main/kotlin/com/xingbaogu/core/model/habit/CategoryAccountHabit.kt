package com.xingbaogu.core.model.habit

import com.xingbaogu.core.model.requireFinite

public data class CategoryAccountHabit public constructor(
    public val categoryId: Long,
    public val assetId: Long,
    public val useCount: Int,
    public val lastUsedAt: Long,
    public val decayedScore: Double,
    public val updatedAt: Long,
) {
    init {
        requireFinite("decayedScore", decayedScore)
    }
}
