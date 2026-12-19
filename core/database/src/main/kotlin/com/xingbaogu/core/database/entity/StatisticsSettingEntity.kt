package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "statistics_setting")
internal data class StatisticsSettingEntity(
    @PrimaryKey
    val id: Long = 1L,
    val defaultRange: Int = 1,
    val showCategoryChart: Boolean = true,
    val showTrendChart: Boolean = true,
    val showAssetChart: Boolean = true,
    val startDayOfMonth: Int = 1,
    val updateTime: Long,
)
