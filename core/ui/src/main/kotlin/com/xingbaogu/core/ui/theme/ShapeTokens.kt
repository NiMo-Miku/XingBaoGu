package com.xingbaogu.core.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.xingbaogu.core.model.theme.ShapeConfig

/**
 * 杏鲍菇语义形状。ShapeConfig 只有小/中/大三档圆角，这里映射到具体用途。
 * - pill：标签、筛选胶囊（radiusSmall；radiusSmall ≥ 999 视为全圆）
 * - item：列表项、输入框（radiusMedium）
 * - card：卡片（radiusLarge）
 * - sheet：底部弹层顶部圆角（radiusLarge × 1.3）
 */
@Immutable
data class XingbaoguShapes(
    val pill: Shape,
    val item: Shape,
    val card: Shape,
    val sheet: Shape,
    val radiusSmall: Float,
    val radiusMedium: Float,
    val radiusLarge: Float,
)

val LocalXingbaoguShapes = staticCompositionLocalOf { xingbaoguShapesOf(ShapeConfig()) }

private const val FULL_ROUND_THRESHOLD = 999f

fun xingbaoguShapesOf(config: ShapeConfig): XingbaoguShapes {
    val small = config.radiusSmall.coerceAtLeast(0f)
    val medium = config.radiusMedium.coerceIn(0f, 48f)
    val large = config.radiusLarge.coerceIn(0f, 48f)
    return XingbaoguShapes(
        pill = if (small >= FULL_ROUND_THRESHOLD) CircleShape else RoundedCornerShape(small.dp),
        item = RoundedCornerShape(medium.dp),
        card = RoundedCornerShape(large.dp),
        sheet = RoundedCornerShape(topStart = (large * 1.3f).dp, topEnd = (large * 1.3f).dp),
        radiusSmall = small,
        radiusMedium = medium,
        radiusLarge = large,
    )
}

/** Material 3 形状阶梯。全圆胶囊不进 M3 阶梯，避免按钮变成圆片。 */
fun ShapeConfig.toMaterialShapes(): Shapes {
    val small = radiusSmall.coerceIn(0f, 24f)
    val medium = radiusMedium.coerceIn(0f, 48f)
    val large = radiusLarge.coerceIn(0f, 48f)
    return Shapes(
        extraSmall = RoundedCornerShape((small / 2f).dp),
        small = RoundedCornerShape(small.dp),
        medium = RoundedCornerShape(medium.dp),
        large = RoundedCornerShape(large.dp),
        extraLarge = RoundedCornerShape((large * 1.4f).dp),
    )
}
