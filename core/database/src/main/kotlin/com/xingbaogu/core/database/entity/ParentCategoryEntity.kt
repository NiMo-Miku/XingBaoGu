package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "parent_category")
internal data class ParentCategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val type: Int,
    val iconUrl: String? = null,
    val iconUrlNight: String? = null,
    val positionWeight: Int = 0,
    val hide: Boolean = false,
    val updateTime: Long,
)
