package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "account_book")
internal data class AccountBookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val iconUrl: String? = null,
    val type: Int = 0,
    val positionWeight: Int = 0,
    val hide: Boolean = false,
    val createTime: Long,
    val updateTime: Long,
    val legacyUserId: Int = 0,
)
