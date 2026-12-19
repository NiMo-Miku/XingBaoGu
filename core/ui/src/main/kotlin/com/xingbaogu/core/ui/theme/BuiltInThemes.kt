package com.xingbaogu.core.ui.theme

import com.xingbaogu.core.model.theme.ColorScheme
import com.xingbaogu.core.model.theme.ShapeConfig
import com.xingbaogu.core.model.theme.ThemeConfig
import com.xingbaogu.core.model.theme.ThemeVariant
import com.xingbaogu.core.model.theme.TypographyConfig

/**
 * 内置主题。每个主题只有一种基调：智性天文 = 暗色，浪漫天文 = 浅色。
 * 为兼容 [ThemeConfig] 的 light/dark 双字段，内置主题两字段指向同一变体。
 */
data class BuiltInTheme(
    /** 稳定键，持久化用；不随文案改动。 */
    val key: String,
    val name: String,
    val tagline: String,
    val variant: ThemeVariant,
    val isDark: Boolean,
    val astroStyle: AstroStyle,
) {
    val config: ThemeConfig get() = ThemeConfig(name = name, light = variant, dark = variant)
}

object BuiltInThemes {

    /**
     * 智性天文 · 星图仪
     * 深墨夜空 + 冰蓝刻度 + 黄铜星盘。精确、克制、几何。
     */
    val Intellectual = BuiltInTheme(
        key = "builtin.intellectual",
        name = "深色",
        tagline = "星图仪 · 以刻度丈量每一笔",
        isDark = true,
        astroStyle = AstroStyle.STAR_CHART,
        variant = ThemeVariant(
            colors = ColorScheme(
                primary = 0xFF8AB4F8, onPrimary = 0xFF0A1428,
                secondary = 0xFFD4AF6A, onSecondary = 0xFF221804,
                background = 0xFF090D18, onBackground = 0xFFE8EFFB,
                surface = 0xFF111A2C, onSurface = 0xFFE8EFFB,
                textPrimary = 0xFFE8EFFB, textSecondary = 0xFF8F9FB8,
                income = 0xFF56D39A, expense = 0xFFF07178, transfer = 0xFF64D2FF,
                warning = 0xFFFFB86B, success = 0xFF56D39A,
            ),
            shape = ShapeConfig(radiusSmall = 6f, radiusMedium = 10f, radiusLarge = 14f),
            typography = TypographyConfig(scale = 1.0f, useMonospaceNumber = true),
        ),
    )

    /**
     * 浪漫天文 · 暮光月相
     * 奶油白暮色 + 薰衣草星云 + 玫瑰光晕。柔软、圆润、有温度。
     */
    val Romantic = BuiltInTheme(
        key = "builtin.romantic",
        name = "浅色",
        tagline = "暮光月相 · 把日子写成星光",
        isDark = false,
        astroStyle = AstroStyle.MOONLIGHT,
        variant = ThemeVariant(
            colors = ColorScheme(
                primary = 0xFF8458C0, onPrimary = 0xFFFFFFFF,
                secondary = 0xFFE39AA6, onSecondary = 0xFF3B2232,
                background = 0xFFFBF6F4, onBackground = 0xFF3B2D45,
                surface = 0xFFFFFFFF, onSurface = 0xFF3B2D45,
                textPrimary = 0xFF3B2D45, textSecondary = 0xFF7D6B88,
                income = 0xFF2D7D64, expense = 0xFFBC475A, transfer = 0xFF466FBA,
                warning = 0xFF9C6234, success = 0xFF2D7D64,
            ),
            shape = ShapeConfig(radiusSmall = 999f, radiusMedium = 16f, radiusLarge = 24f),
            typography = TypographyConfig(scale = 1.0f, useMonospaceNumber = true),
        ),
    )

    val all: List<BuiltInTheme> = listOf(Intellectual, Romantic)

    val default: BuiltInTheme = Intellectual

    fun byKey(key: String?): BuiltInTheme = all.firstOrNull { it.key == key } ?: default
}
