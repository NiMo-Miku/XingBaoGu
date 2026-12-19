package com.xingbaogu.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.xingbaogu.core.model.theme.TypographyConfig

/**
 * 金额专用字形。useMonospaceNumber=true 时启用 OpenType `tnum`（等宽数字），
 * 保留系统无衬线字形，金额列纵向对齐又不显得像代码。不打包任何字体文件。
 */
@Immutable
data class XingbaoguTypography(
    /** 首页结余、资产总额等大数字。 */
    val amountHero: TextStyle,
    val amountLarge: TextStyle,
    val amountMedium: TextStyle,
    val amountSmall: TextStyle,
    /** 小号大写标签，如「本月支出」「NET WORTH」。 */
    val overline: TextStyle,
)

val LocalXingbaoguTypography = staticCompositionLocalOf { xingbaoguTypographyOf(TypographyConfig()) }

private const val TABULAR = "tnum, lnum"

private fun TextUnit.scaled(s: Float): TextUnit = (value * s).sp

private fun style(size: Float, line: Float, weight: FontWeight, s: Float, track: Float = 0f) = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = weight,
    fontSize = size.sp.scaled(s),
    lineHeight = line.sp.scaled(s),
    letterSpacing = track.sp,
)

private fun clampScale(config: TypographyConfig): Float = config.scale.coerceIn(0.8f, 1.4f)

fun xingbaoguTypographyOf(config: TypographyConfig): XingbaoguTypography {
    val s = clampScale(config)
    val feature = if (config.useMonospaceNumber) TABULAR else null
    fun amount(size: Float, line: Float, weight: FontWeight, track: Float) =
        style(size, line, weight, s, track).copy(fontFeatureSettings = feature)
    return XingbaoguTypography(
        amountHero = amount(34f, 40f, FontWeight.SemiBold, -0.6f),
        amountLarge = amount(24f, 30f, FontWeight.SemiBold, -0.3f),
        amountMedium = amount(16f, 22f, FontWeight.Medium, 0f),
        amountSmall = amount(13f, 18f, FontWeight.Medium, 0f),
        overline = style(11f, 14f, FontWeight.Medium, s, 1.2f),
    )
}

/** Material 3 字阶，整体乘以 scale（限制在 0.8–1.4）。 */
fun TypographyConfig.toMaterialTypography(): Typography {
    val s = clampScale(this)
    return Typography(
        displayLarge = style(52f, 60f, FontWeight.Light, s, -0.5f),
        displayMedium = style(42f, 50f, FontWeight.Light, s),
        displaySmall = style(34f, 42f, FontWeight.Normal, s),
        headlineLarge = style(30f, 38f, FontWeight.Normal, s),
        headlineMedium = style(26f, 34f, FontWeight.Normal, s),
        headlineSmall = style(22f, 30f, FontWeight.Medium, s),
        titleLarge = style(20f, 28f, FontWeight.Medium, s),
        titleMedium = style(16f, 24f, FontWeight.Medium, s, 0.1f),
        titleSmall = style(14f, 20f, FontWeight.Medium, s, 0.1f),
        bodyLarge = style(16f, 24f, FontWeight.Normal, s, 0.2f),
        bodyMedium = style(14f, 20f, FontWeight.Normal, s, 0.2f),
        bodySmall = style(12f, 16f, FontWeight.Normal, s, 0.3f),
        labelLarge = style(14f, 20f, FontWeight.Medium, s, 0.1f),
        labelMedium = style(12f, 16f, FontWeight.Medium, s, 0.4f),
        labelSmall = style(11f, 16f, FontWeight.Medium, s, 0.5f),
    )
}
