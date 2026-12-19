package com.xingbaogu.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingbaogu.core.ui.theme.XingbaoguTheme

/** 卡片层级：[Plain] 普通列表卡，[Hero] 首页汇总等主视觉卡。 */
enum class CardTone { Plain, Hero }

/**
 * 天文卡片。半透明底叠在 [com.xingbaogu.core.ui.astro.AstroBackdrop] 上，透出星空。
 * - 暗色：不用阴影（docs/10 §7.2「阴影改为描边」），顶部一道冷光高光线
 * - 浅色：柔和彩色投影 + 白色内高光，像暮光里的磨砂玻璃
 */
@Composable
fun AstroCard(
    modifier: Modifier = Modifier,
    tone: CardTone = CardTone.Plain,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = XingbaoguTheme.colors
    val shape = XingbaoguTheme.shapes.card
    val fill = if (tone == CardTone.Hero) c.cardStrong else c.card
    val elevated = if (c.isDark) {
        modifier
    } else {
        modifier.shadow(
            elevation = if (tone == CardTone.Hero) 14.dp else 6.dp,
            shape = shape,
            ambientColor = c.primary.copy(alpha = 0.18f),
            spotColor = c.secondary.copy(alpha = 0.30f),
        )
    }
    val highlight = if (c.isDark) c.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.95f)
    Box(
        elevated
            .clip(shape)
            .background(fill)
            .then(
                if (tone == CardTone.Hero) {
                    Modifier.background(
                        Brush.linearGradient(listOf(c.glow, Color.Transparent), Offset.Zero, Offset(900f, 900f)),
                    )
                } else {
                    Modifier
                },
            )
            .border(1.dp, c.border, shape)
            .drawWithCache {
                val brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, highlight, Color.Transparent),
                )
                onDrawWithContent {
                    drawContent()
                    drawLine(brush, Offset(size.width * 0.08f, 1f), Offset(size.width * 0.92f, 1f), 1.5f)
                }
            },
    ) {
        CompositionLocalProvider(LocalContentColor provides c.textPrimary) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

/** 小号字距拉开的分区标签，如「本月结余」「NET WORTH」。 */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier, color: Color = XingbaoguTheme.colors.textSecondary) {
    Text(
        text = text,
        modifier = modifier,
        style = XingbaoguTheme.typography.overline,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
