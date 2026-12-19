package com.xingbaogu.core.database.theme

import com.xingbaogu.core.database.entity.ThemeEntity
import com.xingbaogu.core.database.mapper.toConfig
import com.xingbaogu.core.database.mapper.toEntity
import com.xingbaogu.core.database.mapper.toFlatTheme
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.model.theme.ThemeConfig

public object BuiltInThemes {
    public const val INTELLECTUAL_KEY: String = "builtin.intellectual"
    public const val ROMANTIC_KEY: String = "builtin.romantic"

    private val intellectual = Theme(
        name = "智性天文", isBuiltIn = true, colorPrimary = 0xFF4A6FA5.toInt(),
        colorSecondary = 0xFF546581.toInt(), colorBackground = 0xFFF7F8FA.toInt(),
        colorSurface = 0xFFFFFFFF.toInt(), colorTextPrimary = 0xFF1E2633.toInt(),
        colorTextSecondary = 0xFF515F70.toInt(), colorIncome = 0xFF2E7D32.toInt(),
        colorExpense = 0xFFC62828.toInt(), colorTransfer = 0xFF1565C0.toInt(), updateTime = 0L,
    )

    private val romantic = intellectual.copy(
        name = "浪漫天文", colorPrimary = 0xFF745867.toInt(), colorSecondary = 0xFF626F58.toInt(),
        colorBackground = 0xFFF2F0EB.toInt(), colorSurface = 0xFFFAF9F6.toInt(),
        colorTextPrimary = 0xFF332A32.toInt(), colorTextSecondary = 0xFF675B64.toInt(),
        colorIncome = 0xFF4C6B51.toInt(), colorExpense = 0xFF9A5358.toInt(),
        colorTransfer = 0xFF576A8A.toInt(),
    )

    private val configs = mapOf(INTELLECTUAL_KEY to intellectual.toConfig(), ROMANTIC_KEY to romantic.toConfig())

    public fun byKey(key: String): ThemeConfig? = configs[key]

    internal fun seeds(now: Long): List<ThemeEntity> = configs.values.map { config ->
        config.toFlatTheme(now).copy(isBuiltIn = true).toEntity()
    }
}
