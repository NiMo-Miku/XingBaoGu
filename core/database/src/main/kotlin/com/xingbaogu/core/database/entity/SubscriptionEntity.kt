package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "subscription")
internal data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val amount: Double,
    val cycleDays: Int,
    val assetId: Long? = null,
    val categoryId: Long? = null,
    val lastBillTime: Long,
    val nextExpectTime: Long,
    val confidence: Double,
    val ignored: Boolean = false,
    val updateTime: Long,
)
