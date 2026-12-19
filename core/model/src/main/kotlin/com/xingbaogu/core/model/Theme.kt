package com.xingbaogu.core.model

public data class Theme public constructor(
    public val id: Long = 0L,
    public val name: String,
    public val isBuiltIn: Boolean = false,
    public val isDark: Boolean = false,

    public val colorPrimary: Int,
    public val colorSecondary: Int,
    public val colorBackground: Int,
    public val colorSurface: Int,
    public val colorTextPrimary: Int,
    public val colorTextSecondary: Int,
    public val colorIncome: Int,
    public val colorExpense: Int,
    public val colorTransfer: Int,

    public val backgroundImage: String? = null,
    public val backgroundAlpha: Float = 1.0f,

    public val cornerRadius: Float = 12f,
    public val fontScale: Float = 1.0f,

    public val updateTime: Long,
)
