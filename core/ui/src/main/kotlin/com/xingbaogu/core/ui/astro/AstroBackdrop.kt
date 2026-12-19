package com.xingbaogu.core.ui.astro

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.xingbaogu.core.ui.theme.AstroStyle
import com.xingbaogu.core.ui.theme.XingbaoguColors
import com.xingbaogu.core.ui.theme.XingbaoguTheme

/**
 * 天文背景层。按当前主题的 [AstroStyle] 绘制：
 * 智性 = 星图仪（赤纬网、刻度环、星座连线），浪漫 = 暮光（星云、新月、环行星、流星）。
 *
 * 全部 Canvas 自绘，无位图资源。星点由固定种子生成，同一屏幕每次打开都一样。
 * [animated] = false 时完全静止（低电量、减少动态效果、截图测试）。
 */
@Composable
fun AstroBackdrop(
    modifier: Modifier = Modifier,
    style: AstroStyle = XingbaoguTheme.astro,
    density: Float = 1f,
    animated: Boolean = true,
    seed: Int = 7,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = XingbaoguTheme.colors
    val stars = remember(seed, density) { StarField.generate(seed, (90 * density).toInt()) }
    val phase = astroPhase(animated)
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawCanvas(colors)
            val t = phase.value
            when (style) {
                AstroStyle.STAR_CHART -> drawStarChart(colors, stars, t)
                AstroStyle.MOONLIGHT -> drawMoonlight(colors, stars, t)
            }
        }
        content()
    }
}

/** 0→1 循环相位，周期 24 秒。只驱动闪烁与缓慢旋转，幅度很小，不抢内容注意力。 */
@Composable
private fun astroPhase(animated: Boolean): State<Float> {
    if (!animated) return remember { mutableFloatStateOf(0.25f) }
    val transition = rememberInfiniteTransition(label = "astro")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart),
        label = "astroPhase",
    )
}

private fun DrawScope.drawCanvas(c: XingbaoguColors) {
    drawRect(Brush.verticalGradient(listOf(c.canvasTop, c.canvasMid, c.canvasBottom)))
}
