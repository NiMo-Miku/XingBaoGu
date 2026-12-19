package com.xingbaogu.core.model

public data class AccountBook public constructor(
    public val id: Long = 0L,
    public val name: String,
    public val iconUrl: String? = null,
    public val type: Int = 0,
    public val positionWeight: Int = 0,
    public val hide: Boolean = false,
    public val createTime: Long,
    public val updateTime: Long,
    /** 兼容原应用 userId，本项目固定 0 */
    public val legacyUserId: Int = 0,
)
