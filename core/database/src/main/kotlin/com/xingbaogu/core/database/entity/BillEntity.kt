package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bill",
    foreignKeys = [
        ForeignKey(
            entity = AccountBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["assetId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = ChildCategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["childCategoryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["bookId", "time"]),
        Index(value = ["assetId", "time"]),
        Index("time"),
        Index("type"),
        Index("childCategoryId"),
    ],
)
internal data class BillEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val bookId: Long,
    val type: Int,
    val amount: Double,
    val assetId: Long,
    val parentCategoryId: Long,
    val childCategoryId: Long?,
    val time: Long,
    val remark: String? = null,
    val tagIds: List<Long> = emptyList(),
    val imagePath: String? = null,
    val currencyInfo: String? = null,
    val currencyAmount: Double? = null,
    val currencyRate: Double? = null,
    val excludeFromBudget: Boolean = false,
    val excludeFromTotal: Boolean = false,
    // 报销相关
    val reimbursable: Boolean = false,
    val reimbursed: Boolean = false,
    val reimbursementAmount: Double? = null,
    val reimbursementAssetId: Long? = null,
    val reimbursementBillId: Long? = null,
    val reimbursedAt: Long? = null,
    // 退款：支出侧记累计退款额，退款入账侧记原账单 id
    val refundAmount: Double? = null,
    val refundSourceBillId: Long? = null,
    val poiAddress: String? = null,
    val createTime: Long,
    val updateTime: Long,
    val legacyBillId: Int? = null,
    val paymentParts: Map<Long, Double> = emptyMap(),
)
