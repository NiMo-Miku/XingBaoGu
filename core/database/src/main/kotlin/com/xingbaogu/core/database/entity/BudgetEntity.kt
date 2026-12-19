package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "budget")
internal data class BudgetEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val bookId: Long,
    val type: Int,
    val categoryId: Long? = null,
    val amount: Double,
    val month: String,
    val carryOver: Boolean = false,
    val updateTime: Long,
)
