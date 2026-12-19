package com.xingbaogu.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.ColorScheme as MaterialColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.xingbaogu.core.model.theme.ColorScheme as ModelColorScheme

/**
 * 杏鲍菇扩展色板。Material 3 没有收支语义与天文背景层，这里补齐。
 * 全部由 [ModelColorScheme] 的 15 个基础色派生，自定义主题无需额外字段。
 */
@Immutable
data class XingbaoguColors(
    val isDark: Boolean,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val background: Color,
    val surface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val income: Color,
    val expense: Color,
    val transfer: Color,
    val warning: Color,
    val success: Color,
    /** 天文背景渐变：顶部 → 中部 → 底部。 */
    val canvasTop: Color,
    val canvasMid: Color,
    val canvasBottom: Color,
    /** 半透明卡片底，叠在天文背景上。 */
    val card: Color,
    val cardStrong: Color,
    val subtle: Color,
    val border: Color,
    val hairline: Color,
    /** 星点 / 光晕 / 行星环等装饰色。 */
    val star: Color,
    val glow: Color,
    /** 分类图表色序，按索引循环取用。 */
    val categorical: List<Color>,
) {
    fun category(index: Int): Color = categorical[Math.floorMod(index, categorical.size)]
}

val LocalXingbaoguColors = staticCompositionLocalOf { xingbaoguColorsOf(BuiltInThemes.Intellectual.variant.colors, isDark = true) }

/** ARGB Long → Compose Color。 */
fun Long.argb(): Color = Color(this)

fun xingbaoguColorsOf(scheme: ModelColorScheme, isDark: Boolean): XingbaoguColors {
    val primary = scheme.primary.argb()
    val secondary = scheme.secondary.argb()
    val background = scheme.background.argb()
    val surface = scheme.surface.argb()
    val textSecondary = scheme.textSecondary.argb()
    val warning = scheme.warning.argb()
    val transfer = scheme.transfer.argb()
    return XingbaoguColors(
        isDark = isDark,
        primary = primary,
        onPrimary = scheme.onPrimary.argb(),
        secondary = secondary,
        background = background,
        surface = surface,
        textPrimary = scheme.textPrimary.argb(),
        textSecondary = textSecondary,
        textMuted = lerp(textSecondary, background, 0.38f),
        income = scheme.income.argb(),
        expense = scheme.expense.argb(),
        transfer = transfer,
        warning = warning,
        success = scheme.success.argb(),
        canvasTop = if (isDark) lerp(background, primary, 0.10f) else lerp(background, primary, 0.08f),
        canvasMid = background,
        canvasBottom = if (isDark) lerp(background, Color.Black, 0.25f) else lerp(background, secondary, 0.10f),
        card = surface.copy(alpha = if (isDark) 0.78f else 0.74f),
        cardStrong = lerp(surface, primary, if (isDark) 0.06f else 0.04f).copy(alpha = 0.92f),
        subtle = primary.copy(alpha = if (isDark) 0.08f else 0.12f),
        border = primary.copy(alpha = if (isDark) 0.18f else 0.30f),
        hairline = primary.copy(alpha = if (isDark) 0.11f else 0.18f),
        star = if (isDark) Color(0xFFEAF1FC) else lerp(secondary, Color(0xFFF2C79E), 0.45f),
        glow = if (isDark) primary.copy(alpha = 0.16f) else secondary.copy(alpha = 0.30f),
        categorical = listOf(
            transfer,
            primary,
            warning,
            secondary,
            lerp(primary, secondary, 0.5f),
            lerp(scheme.income.argb(), primary, 0.35f),
        ),
    )
}

/** 映射为 Material 3 配色，供 M3 组件（按钮、输入框等）直接使用。 */
fun XingbaoguColors.toMaterial(scheme: ModelColorScheme): MaterialColorScheme {
    val onSecondary = scheme.onSecondary.argb()
    val onBackground = scheme.onBackground.argb()
    val onSurface = scheme.onSurface.argb()
    val primaryContainer = lerp(surface, primary, if (isDark) 0.24f else 0.18f)
    val secondaryContainer = lerp(surface, secondary, if (isDark) 0.22f else 0.24f)
    val surfaceVariant = lerp(surface, primary, if (isDark) 0.08f else 0.06f)
    val outline = border.compositeOver(surface)
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = textPrimary,
        inversePrimary = lerp(primary, background, 0.5f),
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = textPrimary,
        tertiary = warning,
        onTertiary = onPrimary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = textSecondary,
        surfaceTint = primary,
        error = expense,
        onError = if (isDark) background else Color.White,
        outline = outline,
        outlineVariant = hairline.compositeOver(surface),
        scrim = Color.Black.copy(alpha = 0.5f),
        surfaceBright = lerp(surface, Color.White, if (isDark) 0.06f else 0f),
        surfaceDim = lerp(surface, Color.Black, if (isDark) 0.2f else 0.05f),
        surfaceContainerLowest = if (isDark) lerp(background, Color.Black, 0.2f) else Color.White,
        surfaceContainerLow = lerp(background, surface, 0.5f),
        surfaceContainer = surface,
        surfaceContainerHigh = lerp(surface, primary, if (isDark) 0.05f else 0.03f),
        surfaceContainerHighest = surfaceVariant,
    )
}
