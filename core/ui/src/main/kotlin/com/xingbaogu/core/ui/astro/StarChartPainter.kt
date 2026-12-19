package com.xingbaogu.core.ui.astro

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.xingbaogu.core.ui.theme.XingbaoguColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 智性天文 · 星图仪。
 * 右上角一枚黄铜星盘（刻度环 + 赤纬圈 + 缓慢旋转的指针），
 * 全屏稀疏星点，加一组原创「苇」星座连线。线条全部 hairline，冷静克制。
 */
internal fun DrawScope.drawStarChart(c: XingbaoguColors, stars: List<Star>, t: Float) {
    val w = size.width
    val h = size.height
    val unit = min(w, h)

    // 深空光晕：左上冷蓝，右下极淡黄铜，制造纵深
    drawCircle(
        Brush.radialGradient(listOf(c.glow, Color.Transparent), Offset(w * 0.15f, h * 0.05f), unit * 0.9f),
        unit * 0.9f, Offset(w * 0.15f, h * 0.05f),
    )
    drawCircle(
        Brush.radialGradient(listOf(c.secondary.copy(alpha = 0.06f), Color.Transparent), Offset(w, h * 0.85f), unit * 0.8f),
        unit * 0.8f, Offset(w, h * 0.85f),
    )

    // 星盘
    val center = Offset(w * 0.86f, h * 0.10f)
    val r = unit * 0.42f
    val ring = c.primary.copy(alpha = 0.16f)
    val brass = c.secondary.copy(alpha = 0.32f)
    val dash = PathEffect.dashPathEffect(floatArrayOf(2f, 8f))
    drawCircle(ring, r, center, style = Stroke(1f))
    drawCircle(ring, r * 0.72f, center, style = Stroke(1f, pathEffect = dash))
    drawCircle(ring, r * 0.44f, center, style = Stroke(1f))
    drawCircle(brass, r * 1.08f, center, style = Stroke(1.2f))
    // 72 道刻度，每 6 道一长刻
    rotate(t * 360f / 8f, center) {
        for (i in 0 until 72) {
            val a = (i * 5.0) * PI / 180.0
            val long = i % 6 == 0
            val r0 = r * 1.08f
            val r1 = r0 - if (long) unit * 0.028f else unit * 0.012f
            drawLine(
                if (long) brass else ring,
                Offset(center.x + (r0 * cos(a)).toFloat(), center.y + (r0 * sin(a)).toFloat()),
                Offset(center.x + (r1 * cos(a)).toFloat(), center.y + (r1 * sin(a)).toFloat()),
                strokeWidth = if (long) 1.4f else 1f,
            )
        }
    }
    // 子午线 + 赤道
    drawLine(ring, Offset(center.x - r * 1.2f, center.y), Offset(center.x + r * 1.2f, center.y), 1f)
    drawLine(ring, Offset(center.x, center.y - r * 1.2f), Offset(center.x, center.y + r * 1.2f), 1f)
    // 指针：一圈 24 秒
    val pa = t * 2 * PI - PI / 2
    drawLine(
        c.secondary.copy(alpha = 0.55f), center,
        Offset(center.x + (r * 0.9f * cos(pa)).toFloat(), center.y + (r * 0.9f * sin(pa)).toFloat()),
        1.4f, StrokeCap.Round,
    )
    drawCircle(c.secondary.copy(alpha = 0.7f), 2.4f, center)

    drawStars(stars, c.star, t, maxRadius = 1.6f)

    // 「苇」星座
    val pts = ReedConstellation.map { (x, y) -> Offset(x * w - w * 0.38f, y * h + h * 0.30f) }
    ReedEdges.forEach { (a, b) -> drawLine(c.primary.copy(alpha = 0.22f), pts[a], pts[b], 1f) }
    pts.forEachIndexed { i, p ->
        val glow = 0.6f + 0.4f * StarField.brightness(Star(0f, 0f, 0.2f, i / 7f), t)
        drawCircle(c.primary.copy(alpha = 0.18f * glow), 5f, p)
        drawCircle(c.star.copy(alpha = 0.85f * glow), 1.8f, p)
    }
}

/** 通用星点绘制。亮星加一圈柔光。 */
internal fun DrawScope.drawStars(stars: List<Star>, color: Color, t: Float, maxRadius: Float) {
    val w = size.width
    val h = size.height
    stars.forEach { s ->
        val b = StarField.brightness(s, t)
        val p = Offset(s.x * w, s.y * h)
        val radius = 0.5f + s.magnitude * maxRadius
        if (s.magnitude > 0.45f) drawCircle(color.copy(alpha = 0.12f * b), radius * 3.2f, p)
        drawCircle(color.copy(alpha = (0.25f + 0.65f * s.magnitude) * b), radius, p)
    }
}
