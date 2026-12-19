package com.xingbaogu.core.model

import com.xingbaogu.core.model.enums.BillType

public data class Cycle public constructor(
    public val id: Long = 0L,
    public val bookId: Long,
    public val type: BillType,
    public val amount: Double,
    public val assetId: Long,
    public val parentCategoryId: Long,
    public val childCategoryId: Long,
    public val remark: String? = null,
    public val rule: String,
    public val nextTime: Long,
    public val enabled: Boolean = true,
    public val autoCreate: Boolean = false,
    public val updateTime: Long,
) {
    init {
        requireFinite("amount", amount)
    }
}
