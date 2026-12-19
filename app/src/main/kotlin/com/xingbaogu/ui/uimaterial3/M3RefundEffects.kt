package com.xingbaogu.ui.uimaterial3

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.sin

@Composable
internal fun Modifier.refundTrail(kind: M3TileEmphasis, fraction: Float, shape: Shape): Modifier {
    if (kind == M3TileEmphasis.NONE) return this
    val incoming = kind == M3TileEmphasis.REFUND_IN
    val partial = kind == M3TileEmphasis.PART_REFUND
    val tint = if (incoming) M3MoneyColors.income else MaterialTheme.colorScheme.tertiary
    val phase = if (LocalAppearance.current.motion) {
        rememberInfiniteTransition(label = "refund").animateFloat(0f, 1f,
            infiniteRepeatable(tween(4800, easing = LinearEasing)), label = "orbit")
    } else null
    return drawWithCache {
        val width = 1.5.dp.toPx()
        val inset = width / 2
        val radius = (shape.createOutline(size, layoutDirection, this) as? Outline.Rounded)
            ?.roundRect?.topLeftCornerRadius?.x ?: 0f
        val frame = Path().apply {
            addRoundRect(RoundRect(Rect(inset, inset, size.width - inset, size.height - inset),
                CornerRadius((radius - inset).coerceAtLeast(0f))), Path.Direction.CounterClockwise)
        }
        val measure = PathMeasure().apply { setPath(frame, true) }
        val length = measure.length * fraction.coerceIn(0f, 1f)
        val lit = Path().apply { measure.getSegment(0f, length, this) }
        val stroke = Stroke(width, cap = StrokeCap.Round)
        val haze = Brush.horizontalGradient(listOf(tint.copy(alpha = .015f), tint.copy(alpha = .09f)))
        val trail = Path()
        onDrawBehind {
            drawRect(haze)
            drawPath(frame, tint, alpha = if (partial) .16f else .38f, style = stroke)
            if (length <= 0f) return@onDrawBehind
            if (partial) {
                drawPath(lit, tint, alpha = .78f, style = stroke)
                drawCircle(tint, width * 1.35f, measure.getPosition(length))
            }
            val t = phase?.value ?: return@onDrawBehind
            // 每一段都限制在实退弧长内；整圈的两条尾迹错开半周。
            repeat(if (partial) 1 else 2) { index ->
                val head = (t + index * .5f) % 1f
                repeat(8) { step ->
                    val end = head - step * .018f
                    if (!partial || end > 0f) {
                        val b = if (end < 0f) end + 1f else end
                        val a = (b - .018f).coerceAtLeast(0f)
                        trail.rewind()
                        measure.getSegment((if (incoming) 1f-b else a) * length,
                            (if (incoming) 1f-a else b) * length, trail)
                        drawPath(trail, tint, alpha = 1f - step * .12f, style = stroke)
                    }
                }
            }
            val focus = Offset(size.width * .82f, size.height * .42f)
            val flow = (t / .8f).coerceAtMost(1f)
            val strength = sin(flow * Math.PI).toFloat().coerceAtLeast(0f)
            val x = focus.x * (if (incoming) flow else 1f - flow)
            drawCircle(tint, size.height * .52f, Offset(x, focus.y), alpha = strength * .055f)
            repeat(if (partial) 1 else 4) { i ->
                val spread = if (incoming) 1f - flow else flow
                drawCircle(tint, width * (.65f + i * .12f),
                    Offset(x + i * spread * width * 5, focus.y + (i - 1.5f) * spread * size.height * .24f),
                    alpha = strength * .46f)
            }
            if (incoming && t > .8f) {
                val ripple = (t - .8f) * 5f
                drawCircle(tint, size.height * ripple * .62f, focus, alpha = (1f - ripple) * .22f, style = stroke)
            }
        }
    }
}

@Composable
internal fun LedgerAmount(amount: String, income: Boolean, kind: M3TileEmphasis, refunded: Double) {
    val style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
    if (kind == M3TileEmphasis.NONE) {
        M3AmountText(amount, income, style = style)
        return
    }
    val incoming = kind == M3TileEmphasis.REFUND_IN
    val tint = if (incoming) M3MoneyColors.income else MaterialTheme.colorScheme.tertiary
    val motion = LocalAppearance.current.motion
    val reveal = remember(kind, motion, amount) { Animatable(if (motion) 0f else 1f) }
    if (motion && kind != M3TileEmphasis.PART_REFUND) {
        LaunchedEffect(reveal) { reveal.animateTo(1f, tween(720)) }
    }
    val effect = when (kind) {
        M3TileEmphasis.REFUNDED -> {
            val ink = M3MoneyColors.expense
            Modifier.graphicsLayer { alpha = .82f }.drawWithCache {
                onDrawWithContent {
                    drawContent()
                    drawLine(ink, Offset(size.width, center.y), Offset(size.width * (1f - reveal.value), center.y), 1.5.dp.toPx())
                }
            }
        }
        M3TileEmphasis.REFUND_IN -> Modifier.graphicsLayer {
            scaleX = 1f + .045f * sin(reveal.value * Math.PI).toFloat()
            scaleY = scaleX
        }
        else -> Modifier
    }
    Column(horizontalAlignment = Alignment.End) {
        M3AmountText(amount, income, modifier = effect, style = style)
        val text = when (kind) {
            M3TileEmphasis.REFUNDED -> "↶ 已全额退款"
            M3TileEmphasis.REFUND_IN -> "↳ 退款入账"
            else -> "↶ 已退 ${money(refunded)}"
        }
        Text(text, Modifier.background(tint.copy(alpha = .1f), CircleShape).padding(horizontal = 6.dp),
            style = MaterialTheme.typography.labelSmall, color = tint)
    }
}
