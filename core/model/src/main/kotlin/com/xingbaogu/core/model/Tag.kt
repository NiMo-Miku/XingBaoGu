package com.xingbaogu.core.model

public data class Tag public constructor(
    public val id: Long = 0L,
    public val name: String,
    public val color: Int,
    public val positionWeight: Int = 0,
    public val updateTime: Long,
)
