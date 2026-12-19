package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "asset_history",
    indices = [
        Index(value = ["assetId", "date"], unique = true),
        Index("date"),
    ],
)
internal data class AssetHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val assetId: Long,
    val date: String,
    val balance: Double,
    val updateTime: Long,
)
