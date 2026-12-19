package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "asset_income",
    indices = [
        Index(value = ["assetId"], unique = true),
    ],
)
internal data class AssetIncomeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val assetId: Long,
    val fundCode: String,
    val fundName: String,
    val lastSyncDate: String?,
    val lastSyncTime: Long,
    val autoSync: Boolean = true,
    val lastYield: Double? = null,
    val updateTime: Long,
)
