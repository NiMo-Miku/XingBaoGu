package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "theme")
internal data class ThemeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val isBuiltIn: Boolean = false,
    val isDark: Boolean = false,
    val colorPrimary: Int,
    val colorSecondary: Int,
    val colorBackground: Int,
    val colorSurface: Int,
    val colorTextPrimary: Int,
    val colorTextSecondary: Int,
    val colorIncome: Int,
    val colorExpense: Int,
    val colorTransfer: Int,
    val backgroundImage: String? = null,
    val backgroundAlpha: Float = 1.0f,
    val cornerRadius: Float = 12f,
    val fontScale: Float = 1.0f,
    val updateTime: Long,
)
