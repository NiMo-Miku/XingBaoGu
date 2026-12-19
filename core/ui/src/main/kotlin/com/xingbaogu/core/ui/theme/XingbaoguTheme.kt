package com.xingbaogu.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.xingbaogu.core.model.theme.BackgroundConfig
import com.xingbaogu.core.model.theme.ThemeConfig
import com.xingbaogu.core.model.theme.ThemeVariant

/**
 * 天文背景的世界观。内置主题各绑定一种；自定义主题按明暗自动选择。
 * - [STAR_CHART]：星图仪——赤纬圈、刻度环、星座连线（暗色·智性）
 * - [MOONLIGHT]：暮光月相——星云柔光、新月、环行星、流星（浅色·浪漫）
 */
enum class AstroStyle {
    STAR_CHART,
    MOONLIGHT;

    companion object {
        fun forDark(isDark: Boolean): AstroStyle = if (isDark) STAR_CHART else MOONLIGHT
    }
}

/** 自定义主题的深色策略（docs/10 §7.1）。内置主题只有一种基调，不受此影响。 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

val LocalBackgroundConfig = staticCompositionLocalOf { BackgroundConfig() }
val LocalAstroStyle = staticCompositionLocalOf { AstroStyle.STAR_CHART }

/** 按模式与系统状态选出生效变体。纯函数。 */
fun ThemeConfig.resolve(mode: ThemeMode, systemDark: Boolean): Pair<ThemeVariant, Boolean> {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    return (if (dark) this.dark else light) to dark
}

/** 应用内置主题。切换参数即时重组，无需重启（docs/10 §4.3）。 */
@Composable
fun XingbaoguTheme(
    theme: BuiltInTheme = BuiltInThemes.default,
    content: @Composable () -> Unit,
) {
    XingbaoguTheme(theme.variant, theme.isDark, theme.astroStyle, content)
}

/** 应用用户自定义主题（含 light/dark 双变体）。 */
@Composable
fun XingbaoguTheme(
    config: ThemeConfig,
    mode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val (variant, dark) = config.resolve(mode, isSystemInDarkTheme())
    XingbaoguTheme(variant, dark, AstroStyle.forDark(dark), content)
}

/** 直接指定变体：主题编辑器实时预览、缩略图用。 */
@Composable
fun XingbaoguTheme(
    variant: ThemeVariant,
    isDark: Boolean,
    astroStyle: AstroStyle = AstroStyle.forDark(isDark),
    content: @Composable () -> Unit,
) {
    val colors = remember(variant.colors, isDark) { xingbaoguColorsOf(variant.colors, isDark) }
    val material = remember(colors) { colors.toMaterial(variant.colors) }
    val shapes = remember(variant.shape) { xingbaoguShapesOf(variant.shape) }
    val materialShapes = remember(variant.shape) { variant.shape.toMaterialShapes() }
    val type = remember(variant.typography) { xingbaoguTypographyOf(variant.typography) }
    val materialType = remember(variant.typography) { variant.typography.toMaterialTypography() }

    MaterialTheme(colorScheme = material, shapes = materialShapes, typography = materialType) {
        CompositionLocalProvider(
            LocalXingbaoguColors provides colors,
            LocalXingbaoguShapes provides shapes,
            LocalXingbaoguTypography provides type,
            LocalBackgroundConfig provides variant.background,
            LocalAstroStyle provides astroStyle,
            content = content,
        )
    }
}

/** 杏鲍菇扩展令牌访问器：`XingbaoguTheme.colors.income`。 */
object XingbaoguTheme {
    val colors: XingbaoguColors
        @Composable @ReadOnlyComposable get() = LocalXingbaoguColors.current
    val shapes: XingbaoguShapes
        @Composable @ReadOnlyComposable get() = LocalXingbaoguShapes.current
    val typography: XingbaoguTypography
        @Composable @ReadOnlyComposable get() = LocalXingbaoguTypography.current
    val background: BackgroundConfig
        @Composable @ReadOnlyComposable get() = LocalBackgroundConfig.current
    val astro: AstroStyle
        @Composable @ReadOnlyComposable get() = LocalAstroStyle.current
}
