package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "asset_interest",
    indices = [
        Index(value = ["assetId", "date"], unique = true),
        Index("date"),
    ],
)
internal data class AssetInterestEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val assetId: Long,
    val date: String,
    val balance: Double,
    val tenThousandYield: Double,
    val interest: Double,
    val billId: Long? = null,
    val updateTime: Long,
)
