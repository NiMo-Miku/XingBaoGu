package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transfer",
    indices = [
        Index(value = ["bookId", "time"]),
        Index(value = ["fromAssetId", "time"]),
        Index(value = ["toAssetId", "time"]),
        Index("time"),
    ],
)
internal data class TransferEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val bookId: Long,
    val fromAssetId: Long,
    val toAssetId: Long,
    val fromAmount: Double,
    val toAmount: Double,
    val serviceCharge: Double = 0.0,
    val time: Long,
    val remark: String? = null,
    val tagIds: List<Long> = emptyList(),
    val createTime: Long,
    val updateTime: Long,
)
