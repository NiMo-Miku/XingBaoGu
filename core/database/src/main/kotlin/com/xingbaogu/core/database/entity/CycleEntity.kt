package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cycle")
internal data class CycleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val bookId: Long,
    val type: Int,
    val amount: Double,
    val assetId: Long,
    val parentCategoryId: Long,
    val childCategoryId: Long,
    val remark: String? = null,
    val rule: String,
    val nextTime: Long,
    val enabled: Boolean = true,
    val autoCreate: Boolean = false,
    val updateTime: Long,
)
