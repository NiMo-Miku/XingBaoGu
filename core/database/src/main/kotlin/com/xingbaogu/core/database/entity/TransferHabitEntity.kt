package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "transfer_habit",
    primaryKeys = ["fromAssetId", "toAssetId"],
    foreignKeys = [
        ForeignKey(
            entity = AssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["fromAssetId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["toAssetId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("toAssetId"),
    ],
)
internal data class TransferHabitEntity(
    val fromAssetId: Long,
    val toAssetId: Long,
    val useCount: Int,
    val lastUsedAt: Long,
    val decayedScore: Double,
    val updatedAt: Long,
)
