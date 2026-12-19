package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "asset")
internal data class AssetEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val bookId: Long,
    val name: String,
    val type: Int,
    val balance: Double,
    val currency: String = "CNY",
    val iconUrl: String? = null,
    val iconUrlNight: String? = null,
    val groupName: String? = null,
    val positionWeight: Int = 0,
    val hide: Boolean = false,
    val intoTotalAsset: Boolean = true,
    val remark: String? = null,
    val creditLimit: Double? = null,
    val billDay: Int? = null,
    val repayDay: Int? = null,
    val fixedDepositStart: Long? = null,
    val fixedDepositEnd: Long? = null,
    val fixedDepositRate: Double? = null,
    val isInterestBearing: Boolean = false,
    val createTime: Long,
    val updateTime: Long,
    val shortName: String? = null,
    val cardNumber: String? = null,
)
