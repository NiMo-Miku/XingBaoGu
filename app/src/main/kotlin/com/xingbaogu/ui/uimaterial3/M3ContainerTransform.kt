package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@Composable
internal fun M3OverlayMotion(
    origin: M3Origin?,
    visible: Boolean,
    enabled: Boolean,
    onExited: () -> Unit,
    content: @Composable () -> Unit,
) {
    val animate = enabled && origin != null
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(visible, animate) {
        val target = if (visible) 1f else 0f
        if (animate) progress.animateTo(target, tween(if (visible) 360 else 300, easing = FastOutSlowInEasing)) else progress.snapTo(target)
        if (!visible) onExited()
    }
    if (!visible && !animate) return
    val colors = MaterialTheme.colorScheme
    val tileRadius = LocalAppearance.current.radius.coerceIn(0f, 1f) * 8f + 8f
    val transform = if (animate && origin != null) Modifier.drawWithCache {
        val mask = Path()
        // 双列账户磁贴也可能只有 64dp 高；有实际形状时不能按尺寸猜成胶囊。
        val pill = origin.shape == null && origin.height <= 64.dp.toPx() && origin.width < size.width * .66f
        val outline = origin.shape?.createOutline(Size(origin.width, origin.height), layoutDirection, this)
        val startRadius = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x
            ?: if (pill) origin.height / 2f else tileRadius.dp.toPx()
        val startColor = origin.containerColor ?: if (pill) colors.primary else colors.surfaceContainerLow
        onDrawWithContent {
            val t = progress.value
            if (t >= .9999f) {
                drawContent()
            } else {
                // 同一进度插值四条边，先展开容器，再显现原尺寸正文，避免文字拉伸。
                val remaining = 1f - t
                val r = startRadius * remaining
                mask.reset()
                mask.addRoundRect(RoundRect(origin.left * remaining, origin.top * remaining,
                    size.width + (origin.left + origin.width - size.width) * remaining,
                    size.height + (origin.top + origin.height - size.height) * remaining, r, r))
                clipPath(mask) {
                    drawRect(lerp(startColor, colors.surface, t))
                    this@onDrawWithContent.drawContent()
                }
            }
        }
    } else Modifier
    Box(Modifier.fillMaxSize().then(transform)) {
        Surface(Modifier.fillMaxSize().graphicsLayer {
            val reveal = ((progress.value - .25f) / .55f).coerceIn(0f, 1f)
            alpha = reveal * reveal * (3f - 2f * reveal)
            translationY = (1f - progress.value) * 12.dp.toPx()
        }, color = colors.surface) {
            M3FluidBackdrop(Modifier.fillMaxSize()) { content() }
        }
    }
}
