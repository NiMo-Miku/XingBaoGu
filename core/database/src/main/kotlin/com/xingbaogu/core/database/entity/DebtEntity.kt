package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "debt", indices = [androidx.room.Index("bookId"), androidx.room.Index("billId")])
internal data class DebtEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val bookId: Long,
    val kind: Int,
    val counterparty: String,
    val amount: Double,
    val time: Long,
    val dueTime: Long?,
    val assetId: Long,
    val repaid: Double,
    val note: String?,
    val billId: Long,
    val createTime: Long,
    val updateTime: Long,
)

@Entity(tableName = "debt_repayment", indices = [androidx.room.Index("debtId"), androidx.room.Index("billId")])
internal data class DebtRepaymentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val debtId: Long,
    val amount: Double,
    val time: Long,
    val assetId: Long,
    val billId: Long,
    val note: String?,
)
