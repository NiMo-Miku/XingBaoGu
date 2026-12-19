package com.xingbaogu.ui.uimaterial3

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 无文字加载指示（Material 3 动效 / 形状引导）。
 *
 * 性能约定：所有动画只有一个 [rememberInfiniteTransition] 时钟，其 State 只在 graphicsLayer /
 * draw 块内读取，因此每帧只失效一个图层或一次 draw，不会触发任何重组或重新测量。
 * `LocalAppearance.current.motion` 关闭时返回静态（仍可见）的形态。
 */

/** 一个 0..1 相位时钟；只在 draw / graphicsLayer 块内读它的 value。 */
@Composable
internal fun m3LoadingPhase(motion: Boolean, durationMillis: Int, label: String): State<Float> =
    if (motion) {
        rememberInfiniteTransition(label = label).animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis, easing = LinearEasing), RepeatMode.Restart),
            label = "$label-phase",
        )
    } else remember { mutableFloatStateOf(0.5f) }

/** Compact variant for inline loading. */
@Composable
fun M3LoadingDots(modifier: Modifier = Modifier, size: Dp = 8.dp) {
    M3LoadingOrb(modifier.size(size * 3.5f))
}

/** 无文字骨架条，流光扫过；行宽随机递减，motion 关闭时是静态占位条。 */
@Composable
fun M3LoadingSkeleton(rows: Int = 3, modifier: Modifier = Modifier) {
    val motion = LocalAppearance.current.motion
    val scheme = MaterialTheme.colorScheme
    val base = scheme.onSurface.copy(alpha = 0.08f)
    val shimmer = scheme.primary.copy(alpha = 0.22f)
    val phase = m3LoadingPhase(motion, 1500, "m3-loading-skeleton")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(rows) { index ->
            val fraction = when {
                rows <= 1 -> 1f
                index == 0 -> 0.85f
                index == rows - 1 -> 0.55f
                else -> 1f
            }
            Box(
                Modifier.fillMaxWidth(fraction).height(14.dp).clip(RoundedCornerShape(50)).drawBehind {
                    drawRect(base)
                    if (motion) {
                        val band = size.width * 0.55f
                        val x = -band + phase.value * (size.width + band)
                        drawRect(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, shimmer, Color.Transparent),
                                startX = x,
                                endX = x + band,
                            )
                        )
                    }
                }
            )
        }
    }
}

/** Seven closed contours with matching angular samples for continuous morphs. */
@Composable
fun M3LoadingOrb(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val phase = m3LoadingPhase(LocalAppearance.current.motion, 4550, "shape-loader")
    val outline = remember { androidx.compose.ui.graphics.Path() }
    val forms = remember {
        val lobes = intArrayOf(6, 4, 8, 3, 5, 9, 4)
        val depth = floatArrayOf(.13f, .082f, .105f, .15f, .135f, .08f, .155f)
        Array(7) { k -> FloatArray(144) { i ->
            val angle = Math.PI * i / 72
            val wave = kotlin.math.cos(angle * lobes[k]).toFloat()
            .84f + depth[k] * wave + (if (k == 1 || k == 3) .025f * wave * wave else 0f)
        } }
    }
    val axes = remember { Array(144) { i ->
        val a = Math.PI * i / 72
        Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
    } }
    Canvas(modifier.size(48.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }) {
        val clock = phase.value * 7f
        val k = clock.toInt() % 7
        val f = clock - clock.toInt()
        val t = androidx.compose.animation.core.FastOutSlowInEasing.transform((f / .84f).coerceAtMost(1f))
        val radius = size.minDimension * .40625f * (1f - .075f * 4f * t * (1f - t))
        outline.reset()
        axes.forEachIndexed { i, axis ->
            val a = forms[k][i]
            val point = center + axis * (radius * (a + (forms[(k+1)%7][i] - a) * t))
            if (i == 0) outline.moveTo(point.x, point.y) else outline.lineTo(point.x, point.y)
        }
        outline.close()
        rotate(phase.value * 720f + (t - f) * 36f) { drawPath(outline, color) }
    }
}

/**
 * 有比例语义的圆角进度条（替代 LinearProgressIndicator）：轨道 + 渐变填充，全部自绘。
 * `reveal` 是入场进度（默认恒 1）：在 draw 块里读它的 value，动画期间不会重组/重排。
 */
@Composable
internal fun M3ProgressRail(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 7.dp,
    highlight: Boolean = false,
    reveal: () -> Float = { 1f },
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val safe = progress.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50))
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(safe, 0f..1f) }
            .drawBehind {
                drawRoundRect(color = track, alpha = if (highlight) .58f else 1f, cornerRadius = CornerRadius(size.height / 2f))
                val fraction = (safe * reveal()).coerceIn(0f, 1f)
                if (fraction > 0f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(color.copy(alpha = 0.55f), color),
                            endX = size.width,
                        ),
                        size = Size(size.width * fraction, size.height),
                        cornerRadius = CornerRadius(size.height / 2f),
                    )
                    if (highlight && size.width * fraction >= size.height) {
                        drawCircle(Color.White.copy(alpha = .55f), size.height * .26f,
                            androidx.compose.ui.geometry.Offset(size.width * fraction - size.height / 2, size.height / 2))
                    }
                }
            }
    )
}
