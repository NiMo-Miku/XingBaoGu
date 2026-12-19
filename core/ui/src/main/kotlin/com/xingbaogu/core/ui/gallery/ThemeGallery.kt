package com.xingbaogu.core.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.xingbaogu.core.ui.astro.AstroBackdrop
import com.xingbaogu.core.ui.component.AmountKind
import com.xingbaogu.core.ui.component.AmountText
import com.xingbaogu.core.ui.component.AstroCard
import com.xingbaogu.core.ui.component.CardTone
import com.xingbaogu.core.ui.component.Overline
import com.xingbaogu.core.ui.component.SignMode
import com.xingbaogu.core.ui.theme.BuiltInTheme
import com.xingbaogu.core.ui.theme.BuiltInThemes
import com.xingbaogu.core.ui.theme.XingbaoguTheme

/**
 * 主题画廊：逐个主题在其天文背景上展示 汇总卡 / 色板 / 金额 / 账单行 / 分类色序。
 * 用于主题管理页预览、设计评审与截图。不依赖任何 UseCase。
 */
@Composable
fun ThemeGallery(
    modifier: Modifier = Modifier,
    themes: List<BuiltInTheme> = BuiltInThemes.all,
    animated: Boolean = true,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        themes.forEach { ThemePreview(it, animated = animated) }
    }
}

/** 单个主题的完整预览面板。自带 [XingbaoguTheme] 包裹，可放在任意主题环境下。 */
@Composable
fun ThemePreview(theme: BuiltInTheme, modifier: Modifier = Modifier, animated: Boolean = true) {
    XingbaoguTheme(theme) {
        val shapes = XingbaoguTheme.shapes
        AstroBackdrop(modifier.fillMaxWidth().clip(shapes.card), animated = animated) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PreviewHeader(theme)
                SummaryHeroCard()
                PaletteCard()
                BillRowsCard()
            }
        }
    }
}

@Composable
private fun PreviewHeader(theme: BuiltInTheme) {
    val c = XingbaoguTheme.colors
    Column {
        Overline(if (theme.isDark) "DARK · 暗色" else "LIGHT · 浅色", color = c.secondary)
        Spacer(Modifier.height(4.dp))
        Text(theme.name, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        Text(theme.tagline, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    }
}

@Composable
private fun SummaryHeroCard() {
    val c = XingbaoguTheme.colors
    val type = XingbaoguTheme.typography
    AstroCard(Modifier.fillMaxWidth(), tone = CardTone.Hero) {
        Overline("十二月 · 本月结余")
        Spacer(Modifier.height(6.dp))
        AmountText(5_260.42, AmountKind.NEUTRAL, style = type.amountHero, sign = SignMode.NONE, color = c.textPrimary)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Overline("支出")
                AmountText(3_239.58, AmountKind.EXPENSE, style = type.amountLarge, sign = SignMode.NONE)
            }
            Column(horizontalAlignment = Alignment.End) {
                Overline("收入")
                AmountText(8_500.00, AmountKind.INCOME, style = type.amountLarge, sign = SignMode.NONE)
            }
        }
        Spacer(Modifier.height(12.dp))
        BudgetOrbit(progress = 0.62f)
    }
}

/** 预算进度：一条轨道，进度端点是一颗发光的「行星」。 */
@Composable
private fun BudgetOrbit(progress: Float) {
    val c = XingbaoguTheme.colors
    val shapes = XingbaoguTheme.shapes
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("预算已用 62%", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Text("剩 ¥1,960", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(10.dp), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(shapes.pill).background(c.subtle))
            Box(Modifier.fillMaxWidth(progress).height(4.dp).clip(shapes.pill).background(c.primary))
            Row(Modifier.fillMaxWidth(progress), horizontalArrangement = Arrangement.End) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c.star).border(2.dp, c.primary, CircleShape))
            }
        }
    }
}

@Composable
private fun PaletteCard() {
    val c = XingbaoguTheme.colors
    AstroCard(Modifier.fillMaxWidth()) {
        Overline("色板")
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Swatch("主色", c.primary)
            Swatch("点缀", c.secondary)
            Swatch("收入", c.income)
            Swatch("支出", c.expense)
            Swatch("转账", c.transfer)
            Swatch("警示", c.warning)
        }
        Spacer(Modifier.height(12.dp))
        Overline("分类色序")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(8.dp).clip(XingbaoguTheme.shapes.pill)) {
            val weights = listOf(0.34f, 0.22f, 0.16f, 0.12f, 0.10f, 0.06f)
            weights.forEachIndexed { i, w -> Box(Modifier.weight(w).height(8.dp).background(c.category(i))) }
        }
    }
}

@Composable
private fun Swatch(label: String, color: Color) {
    val c = XingbaoguTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(32.dp).clip(XingbaoguTheme.shapes.item).background(color).border(1.dp, c.hairline, XingbaoguTheme.shapes.item))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
    }
}

@Composable
private fun BillRowsCard() {
    AstroCard(Modifier.fillMaxWidth()) {
        Overline("今天 · 12月8日 周二")
        Spacer(Modifier.height(6.dp))
        BillRow("餐", "午餐", "支付宝 · 公司楼下", 18.00, AmountKind.EXPENSE, 0)
        BillRow("薪", "工资", "招商银行", 8_500.00, AmountKind.INCOME, 1)
        BillRow("转", "转入余额宝", "招商银行 → 余额宝", 2_000.00, AmountKind.TRANSFER, 2)
    }
}

@Composable
private fun BillRow(glyph: String, title: String, sub: String, amount: Double, kind: AmountKind, cat: Int) {
    val c = XingbaoguTheme.colors
    val tint = c.category(cat)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(XingbaoguTheme.shapes.item).background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Text(glyph, style = MaterialTheme.typography.titleSmall, color = tint) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        AmountText(amount, kind)
    }
}
