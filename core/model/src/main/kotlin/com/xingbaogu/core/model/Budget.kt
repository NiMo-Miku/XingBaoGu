package com.xingbaogu.core.model

public data class Budget public constructor(
    public val id: Long = 0L,
    public val bookId: Long,
    public val type: Int,
    public val categoryId: Long? = null,
    public val amount: Double,
    public val month: String,
    public val carryOver: Boolean = false,
    public val updateTime: Long,
) {
    init {
        requireFinite("amount", amount)
    }
}
