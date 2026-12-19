package com.xingbaogu.core.ui.astro

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import com.xingbaogu.core.ui.theme.XingbaoguColors
import kotlin.math.min

/**
 * 浪漫天文 · 暮光月相。
 * 三团星云柔光（薰衣草 / 玫瑰 / 杏）、右上一弯新月、左侧一颗带环小行星、
 * 菱形闪光星尘，以及每个周期划过一次的流星。整体柔焦、低对比，衬托而不喧宾夺主。
 */
internal fun DrawScope.drawMoonlight(c: XingbaoguColors, stars: List<Star>, t: Float) {
    val w = size.width
    val h = size.height
    val unit = min(w, h)
    val apricot = Color(0xFFF6D3B5)

    nebula(lerp(c.primary, Color.White, 0.55f).copy(alpha = 0.40f), Offset(w * 0.10f, h * 0.08f), unit * 0.85f)
    nebula(c.secondary.copy(alpha = 0.34f), Offset(w * 0.95f, h * 0.18f), unit * 0.80f)
    nebula(apricot.copy(alpha = 0.40f), Offset(w * 0.50f, h * 0.98f), unit * 0.95f)

    crescent(c, Offset(w * 0.82f, h * 0.11f), unit * 0.085f)
    ringedPlanet(c, Offset(w * 0.12f, h * 0.36f), unit * 0.035f)

    stars.forEachIndexed { i, s ->
        val b = StarField.brightness(s, t)
        val p = Offset(s.x * w, s.y * h)
        if (i % 9 == 0) sparkle(c.star.copy(alpha = 0.75f * b), p, 3f + 5f * s.magnitude)
        else drawCircle(c.star.copy(alpha = (0.30f + 0.5f * s.magnitude) * b), 0.8f + s.magnitude * 1.4f, p)
    }

    shootingStar(c, t)
}

private fun DrawScope.nebula(color: Color, center: Offset, radius: Float) {
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
}

/** 新月：满月减去偏移圆，外加一层月晕。 */
private fun DrawScope.crescent(c: XingbaoguColors, center: Offset, r: Float) {
    val halo = lerp(c.warning, Color.White, 0.6f)
    drawCircle(Brush.radialGradient(listOf(halo.copy(alpha = 0.45f), Color.Transparent), center, r * 3f), r * 3f, center)
    val full = Path().apply { addOval(Rect(center, r)) }
    val bite = Path().apply { addOval(Rect(Offset(center.x + r * 0.42f, center.y - r * 0.22f), r * 0.92f)) }
    val moon = Path().apply { op(full, bite, PathOperation.Difference) }
    drawPath(moon, Brush.linearGradient(listOf(Color(0xFFFFF4E4), lerp(halo, c.secondary, 0.3f)), Offset(center.x - r, center.y - r), Offset(center.x + r, center.y + r)))
}

/** 带环小行星：后半环 → 球体 → 前半环，形成穿插。 */
private fun DrawScope.ringedPlanet(c: XingbaoguColors, center: Offset, r: Float) {
    val body = Brush.linearGradient(
        listOf(lerp(c.primary, Color.White, 0.55f), lerp(c.secondary, Color.White, 0.25f)),
        Offset(center.x - r, center.y - r), Offset(center.x + r, center.y + r),
    )
    val ringColor = c.primary.copy(alpha = 0.40f)
    val ringSize = Size(r * 4.2f, r * 1.3f)
    val ringTopLeft = Offset(center.x - ringSize.width / 2, center.y - ringSize.height / 2)
    rotate(-18f, center) {
        drawArc(ringColor, 180f, 180f, false, ringTopLeft, ringSize, style = Stroke(1.6f))
    }
    drawCircle(body, r, center)
    rotate(-18f, center) {
        drawArc(ringColor, 0f, 180f, false, ringTopLeft, ringSize, style = Stroke(1.6f))
    }
}

/** 四角菱形闪光，比圆点更有「星光」的童话感。 */
private fun DrawScope.sparkle(color: Color, p: Offset, r: Float) {
    val k = r * 0.22f
    val path = Path().apply {
        moveTo(p.x, p.y - r)
        quadraticTo(p.x + k, p.y - k, p.x + r, p.y)
        quadraticTo(p.x + k, p.y + k, p.x, p.y + r)
        quadraticTo(p.x - k, p.y + k, p.x - r, p.y)
        quadraticTo(p.x - k, p.y - k, p.x, p.y - r)
        close()
    }
    drawPath(path, color)
}

/** 流星：只在周期的 0.55–0.67 段出现，从右上划向左下，尾迹渐隐。 */
private fun DrawScope.shootingStar(c: XingbaoguColors, t: Float) {
    val start = 0.55f
    val end = 0.67f
    if (t !in start..end) return
    val k = (t - start) / (end - start)
    val alpha = if (k < 0.2f) k / 0.2f else 1f - (k - 0.2f) / 0.8f
    val head = Offset(size.width * (0.92f - 0.5f * k), size.height * (0.04f + 0.18f * k))
    val tail = Offset(head.x + size.width * 0.16f, head.y - size.height * 0.06f)
    drawLine(
        Brush.linearGradient(listOf(c.star.copy(alpha = 0.9f * alpha), Color.Transparent), head, tail),
        head, tail, strokeWidth = 1.8f, cap = StrokeCap.Round,
    )
    drawCircle(Color.White.copy(alpha = alpha), 2f, head)
}
