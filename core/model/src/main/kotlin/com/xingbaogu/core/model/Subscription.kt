package com.xingbaogu.core.model

public data class Subscription public constructor(
    public val id: Long = 0L,
    public val name: String,
    public val amount: Double,
    public val cycleDays: Int,
    public val assetId: Long? = null,
    public val categoryId: Long? = null,
    public val lastBillTime: Long,
    public val nextExpectTime: Long,
    public val confidence: Double,
    public val ignored: Boolean = false,
    public val updateTime: Long,
) {
    init {
        requireFinite("amount", amount)
        requireFinite("confidence", confidence)
    }
}
