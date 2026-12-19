package com.xingbaogu.core.database.mapper

import com.xingbaogu.core.database.theme.contrastingText
import com.xingbaogu.core.database.theme.oppositeAppearance
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.model.theme.BackgroundConfig
import com.xingbaogu.core.model.theme.ColorScheme
import com.xingbaogu.core.model.theme.ShapeConfig
import com.xingbaogu.core.model.theme.ThemeConfig
import com.xingbaogu.core.model.theme.ThemeVariant
import com.xingbaogu.core.model.theme.TypographyConfig

/** V1 stores the document's light variant in a single theme row. */
internal fun ThemeConfig.toFlatTheme(updateTime: Long): Theme = Theme(
    name = name,
    colorPrimary = light.colors.primary.packedArgb(),
    colorSecondary = light.colors.secondary.packedArgb(),
    colorBackground = light.colors.background.packedArgb(),
    colorSurface = light.colors.surface.packedArgb(),
    colorTextPrimary = light.colors.textPrimary.packedArgb(),
    colorTextSecondary = light.colors.textSecondary.packedArgb(),
    colorIncome = light.colors.income.packedArgb(),
    colorExpense = light.colors.expense.packedArgb(),
    colorTransfer = light.colors.transfer.packedArgb(),
    backgroundImage = light.background.imagePath,
    backgroundAlpha = light.background.alpha,
    cornerRadius = light.shape.radiusMedium,
    fontScale = light.typography.scale,
    updateTime = updateTime,
)

internal fun Theme.toConfig(): ThemeConfig {
    val stored = ThemeVariant(
        colors = ColorScheme(
            primary = colorPrimary.argb(), onPrimary = colorPrimary.contrastingText(),
            secondary = colorSecondary.argb(), onSecondary = colorSecondary.contrastingText(),
            background = colorBackground.argb(), onBackground = colorTextPrimary.argb(),
            surface = colorSurface.argb(), onSurface = colorTextPrimary.argb(),
            textPrimary = colorTextPrimary.argb(), textSecondary = colorTextSecondary.argb(),
            income = colorIncome.argb(), expense = colorExpense.argb(), transfer = colorTransfer.argb(),
            warning = 0xFFF9A825, success = colorIncome.argb(),
        ),
        shape = ShapeConfig(radiusMedium = cornerRadius),
        typography = TypographyConfig(scale = fontScale),
        background = BackgroundConfig(imagePath = backgroundImage, alpha = backgroundAlpha),
    )
    return if (isDark) ThemeConfig(name, stored.oppositeAppearance(dark = false), stored)
    else ThemeConfig(name, stored, stored.oppositeAppearance(dark = true))
}

private fun Int.argb(): Long = toLong() and 0xFFFFFFFFL

private fun Long.packedArgb(): Int = toInt().also { require(this in Int.MIN_VALUE.toLong()..0xFFFFFFFFL) }
