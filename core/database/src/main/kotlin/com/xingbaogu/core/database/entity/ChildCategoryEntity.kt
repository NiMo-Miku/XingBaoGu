package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "child_category",
    foreignKeys = [
        ForeignKey(
            entity = ParentCategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("parentId"),
    ],
)
internal data class ChildCategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val parentId: Long,
    val name: String,
    val type: Int,
    val iconUrl: String? = null,
    val iconUrlNight: String? = null,
    val positionWeight: Int = 0,
    val hide: Boolean = false,
    val updateTime: Long,
)
