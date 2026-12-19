package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "category_account_habit",
    primaryKeys = ["categoryId", "assetId"],
    foreignKeys = [
        ForeignKey(
            entity = ChildCategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["assetId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["categoryId", "decayedScore"]),
        Index("assetId"),
    ],
)
internal data class CategoryAccountHabitEntity(
    val categoryId: Long,
    val assetId: Long,
    val useCount: Int,
    val lastUsedAt: Long,
    val decayedScore: Double,
    val updatedAt: Long,
)
