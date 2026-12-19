package com.xingbaogu.core.model

import com.xingbaogu.core.model.enums.CategoryType

public data class ParentCategory public constructor(
    public val id: Long = 0L,
    public val name: String,
    public val type: CategoryType,
    public val iconUrl: String? = null,
    public val iconUrlNight: String? = null,
    public val positionWeight: Int = 0,
    public val hide: Boolean = false,
    public val updateTime: Long,
)

public data class ChildCategory public constructor(
    public val id: Long = 0L,
    public val parentId: Long,
    public val name: String,
    public val type: CategoryType,
    public val iconUrl: String? = null,
    public val iconUrlNight: String? = null,
    public val positionWeight: Int = 0,
    public val hide: Boolean = false,
    public val updateTime: Long,
)
