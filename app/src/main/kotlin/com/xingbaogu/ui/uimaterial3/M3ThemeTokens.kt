package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 按相对亮度求目标 L*，是本地近似色阶，不是 HCT 实现。
private fun Color.tone(level: Float): Color {
    val t = (level + 16f) / 116f
    val target = if (level > 8f) t * t * t else level / 903.3f
    val lighter = luminance() < target
    val end = if (lighter) Color.White else Color.Black
    var low = 0f
    var high = 1f
    repeat(10) {
        val mid = (low + high) / 2f
        if ((lerp(this, end, mid).luminance() < target) == lighter) low = mid else high = mid
    }
    return lerp(this, end, high)
}

internal fun ledgerScheme(a: M3Appearance, dark: Boolean, palette: M3Palette?, system: ColorScheme?): ColorScheme {
    val black = dark && a.pureBlack
    if (system != null) return if (!black) system else system.copy(
        background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black,
    )
    val (primary, secondary, tertiary) = when {
        palette != null -> Triple(Color(palette.primary), Color(palette.secondary), Color(palette.tertiary))
        a.style == 1 -> Triple(Color(0xFF73956A), Color(0xFF8294B9), Color(0xFFE09078))
        a.style == 2 -> Triple(Color(0xFF60778A), Color(0xFF79938B), Color(0xFFCC806D))
        else -> Triple(Color(a.seed).copy(alpha = 1f), Color(0xFF568B80), Color(0xFFDF7968))
    }
    val neutral = lerp(Color.Gray, primary, .10f)
    val paper = palette?.let { Color(if (dark) it.darkBackdrop else it.lightBackdrop) } ?: neutral
    val contrast = a.contrast.coerceIn(-1f, 1f)
    fun surface(light: Int, night: Int) = paper.tone((if (dark) night else light).toFloat())
    fun ink(light: Int, night: Int) = neutral.tone(if (dark) night + contrast * 6 else light - contrast * 6)
    fun accent(seed: Color) = seed.tone(if (dark) 80f + contrast * 5 else 36f - contrast * 4)
    fun onAccent(seed: Color) = if (dark) seed.tone(16f) else Color.White
    fun container(seed: Color) = seed.tone(if (dark) 27f else 92f)
    fun onContainer(seed: Color) = seed.tone(if (dark) 94f else 18f)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val canvas = if (black) Color.Black else surface(98, 6)
    val text = ink(11, 92)
    return base.copy(
        primary = accent(primary), onPrimary = onAccent(primary),
        primaryContainer = container(primary), onPrimaryContainer = onContainer(primary),
        secondary = accent(secondary), onSecondary = onAccent(secondary),
        secondaryContainer = container(secondary), onSecondaryContainer = onContainer(secondary),
        tertiary = accent(tertiary), onTertiary = onAccent(tertiary),
        tertiaryContainer = container(tertiary), onTertiaryContainer = onContainer(tertiary),
        background = canvas, onBackground = text, surface = canvas, onSurface = text,
        surfaceDim = if (black) Color.Black else surface(87, 6), surfaceBright = surface(98, 24),
        surfaceContainerLowest = if (black) Color.Black else surface(100, 4),
        surfaceContainerLow = surface(96, 10), surfaceContainer = surface(94, 12),
        surfaceContainerHigh = surface(92, 17), surfaceContainerHighest = surface(90, 22),
        surfaceVariant = surface(90, 24), onSurfaceVariant = ink(31, 80),
        outline = ink(48, 62), outlineVariant = surface(80, 32), surfaceTint = accent(primary),
        inversePrimary = primary.tone(if (dark) 36f else 80f),
        inverseSurface = surface(20, 90), inverseOnSurface = surface(95, 18),
    )
}

/** 反色只交换收支语义，不改变删除、验证错误或品牌辅助色。 */
internal object M3MoneyColors {
    private val light = Color(0xFFA32F25) to Color(0xFF006452)
    private val dark = Color(0xFFFFB4A8) to Color(0xFF81DFC3)
    @Composable private fun amount(income: Boolean): Color {
        val pair = if (LocalM3FluidTone.current.dark) dark else light
        return if (income != LocalAppearance.current.reverse) pair.second else pair.first
    }
    val expense: Color @Composable get() = amount(false)
    val income: Color @Composable get() = amount(true)
}

internal fun ledgerShapes(radius: Float): Shapes {
    val scale = .5f + .5f * radius.coerceIn(0f, 1f)
    fun corner(size: Int) = RoundedCornerShape(size.dp * scale)
    return Shapes(extraSmall = corner(4), small = corner(8), medium = corner(12), large = corner(16), extraLarge = corner(28))
}

// 保留 Material 字级和系统缩放，中文标题收紧字距，数字采用表格等宽特性。
private fun TextStyle.ledger(weight: FontWeight, line: Int) = copy(
    fontWeight = weight, lineHeight = line.sp, letterSpacing = 0.sp, fontFeatureSettings = "tnum",
)

internal val ledgerTypography = Typography().run {
    copy(
        displayLarge = displayLarge.ledger(FontWeight.SemiBold, 64),
        displayMedium = displayMedium.ledger(FontWeight.SemiBold, 52),
        displaySmall = displaySmall.ledger(FontWeight.SemiBold, 44),
        headlineLarge = headlineLarge.ledger(FontWeight.SemiBold, 40),
        headlineMedium = headlineMedium.ledger(FontWeight.SemiBold, 36),
        headlineSmall = headlineSmall.ledger(FontWeight.SemiBold, 32),
        titleLarge = titleLarge.ledger(FontWeight.SemiBold, 30),
        titleMedium = titleMedium.ledger(FontWeight.SemiBold, 24),
        titleSmall = titleSmall.ledger(FontWeight.Medium, 20),
        bodyLarge = bodyLarge.ledger(FontWeight.Normal, 24),
        bodyMedium = bodyMedium.ledger(FontWeight.Normal, 22),
        bodySmall = bodySmall.ledger(FontWeight.Normal, 18),
        labelLarge = labelLarge.ledger(FontWeight.Medium, 20),
        labelMedium = labelMedium.ledger(FontWeight.Medium, 18),
        labelSmall = labelSmall.ledger(FontWeight.Medium, 16),
    )
}
