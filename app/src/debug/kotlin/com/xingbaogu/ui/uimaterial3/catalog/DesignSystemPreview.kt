package com.xingbaogu.ui.uimaterial3.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.xingbaogu.ui.uimaterial3.*
import java.time.LocalDate

// 选择 debug 构建变体，打开 Design 或 Split。交互预览只更新本地示例状态。
@Preview(name = "浅色", group = "01 · 账本", widthDp = 390)
@Composable
private fun LedgerLight() = LedgerSample(false)

@Preview(name = "夜间账本", group = "01 · 账本", widthDp = 390)
@Composable
private fun LedgerDark() = LedgerSample(true)

@Composable
private fun LedgerSample(dark: Boolean) {
    var reverse by remember { mutableStateOf(false) }
    Sheet("账单", dark, reverse) {
        M3Hero {
            Text("十二月结余", style = MaterialTheme.typography.labelLarge)
            Text("¥ 8,268.00", style = MaterialTheme.typography.displaySmall)
        }
        M3SectionTitle("12 月 17 日")
        M3ListCard("午餐", "餐饮 · 12:30") { M3AmountText("−32.00", false) }
        M3ListCard("工资", "银行卡 · 09:00") { M3AmountText("+8,300.00", true) }
        M3SettingsRow("收支反色", reverse, "交换收入与支出的颜色") { reverse = it }
    }
}

@Preview(name = "共用流水与账户磁贴", group = "01 · 账本", widthDp = 390)
@Composable
private fun FlowTiles() = Sheet("流水与账户磁贴") {
    M3FlowTile(leading = { Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) { Text("餐", Modifier.padding(10.dp), color = MaterialTheme.colorScheme.onErrorContainer) } }, title = {
        Text("午餐", style = MaterialTheme.typography.bodyLarge)
        Text("今天 12:30 · 餐饮", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }, trailing = { M3AmountText("−32.00", false) })
    M3FlowTile(leading = { Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) { Text("工", Modifier.padding(10.dp)) } }, title = {
        Text("工资卡", style = MaterialTheme.typography.bodyLarge)
        Text("银行卡 · 主要账户", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }, trailing = { Text("¥128,400.00", style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) })
}

@Preview(name = "常规", group = "02 · 控件", widthDp = 390)
@Preview(name = "窄屏 · 大字", group = "02 · 控件", widthDp = 340, fontScale = 1.3f)
@Composable
private fun Controls() = Sheet("记一笔") {
    var income by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("地铁月票") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        M3Pill("支出", !income) { income = false }
        M3Pill("收入", income) { income = true }
    }
    M3AmountText(if (income) "+120.00" else "−120.00", income, style = MaterialTheme.typography.headlineMedium)
    M3FormField(note, { note = it }, "备注")
    M3FormField("−1", {}, "金额", isError = true, supportingText = { Text("金额应大于零") })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        M3ActionButton("清空", { note = "" }, Modifier.weight(1f), outlined = true)
        M3ActionButton("填入示例", { note = "地铁月票" }, Modifier.weight(1f))
    }
    M3ActionButton("保存", {}, Modifier.fillMaxWidth(), enabled = false)
}

@Preview(name = "深色 · 大字磁贴", group = "02 · 控件", widthDp = 390, fontScale = 1.3f)
@Composable
private fun DarkLargeTiles() = Sheet("深色大字磁贴", dark = true) {
    M3FlowTile(
        leading = { Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) { Text("餐", Modifier.padding(10.dp), color = MaterialTheme.colorScheme.onErrorContainer) } },
        title = { Text("午餐", style = MaterialTheme.typography.titleLarge); Text("餐饮 · 今天 12:30", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailing = { M3AmountText("−32.00", false, style = MaterialTheme.typography.headlineSmall) },
    )
    M3FlowTile(
        leading = { Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) { Text("工", Modifier.padding(10.dp), color = MaterialTheme.colorScheme.onPrimaryContainer) } },
        title = { Text("工资卡", style = MaterialTheme.typography.titleLarge); Text("银行卡 · 主要账户", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailing = { Text("¥128,400.00", style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
    )
}

@Preview(name = "加载状态", group = "02 · 控件", widthDp = 390)
@Composable
private fun LoadingStates() = Sheet("加载状态") {
    M3SectionTitle("点状加载")
    M3LoadingDots(size = 10.dp)
    M3SectionTitle("骨架加载")
    M3LoadingSkeleton(rows = 4)
    M3SectionTitle("流体加载")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { M3LoadingOrb() }
}

@Preview(name = "账户磁贴 · 单选与组合支付", group = "04 · 弹层", widthDp = 390)
@Preview(name = "账户磁贴 · 窄屏大字", group = "04 · 弹层", widthDp = 340, fontScale = 1.3f)
@Composable
private fun AccountTiles() = Sheet("选择账户") {
    var split by remember { mutableStateOf(false) }
    var picks by remember { mutableStateOf(setOf(0)) }
    M3SettingsRow("组合支付", split) {
        split = it
        picks = setOf(picks.firstOrNull() ?: 0)
    }
    val accounts = listOf("日常消费" to 328.80, "工资卡" to 25640.50, "信用卡" to -728.25, "现金" to 90.0)
    accounts.indices.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { index ->
                val (name, balance) = accounts[index]
                M3AccountPickerTile(name, "", balance, index in picks, split, Modifier.weight(1f).fillMaxHeight()) {
                    picks = when {
                        !split -> setOf(index)
                        index in picks -> picks - index
                        else -> picks + index
                    }
                }
            }
        }
    }
}

@Preview(name = "日历选择", group = "04 · 弹层", widthDp = 390)
@Composable
private fun CalendarSelection() {
    M3Theme(M3Appearance(mode = 1, motion = false, haptics = false)) {
        M3DateRangeDialog(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 17), {}, { _, _ -> })
    }
}

@Preview(name = "弹窗", group = "04 · 弹层", widthDp = 390)
@Composable
private fun DialogStates() {
    M3Theme(M3Appearance(mode = 1, motion = false, haptics = false)) {
        M3TextInputDialog("修改备注", "备注", {}, initial = "地铁月票", allowBlank = true, onSave = {})
    }
}

@Preview(name = "导航", group = "05 · 导航", widthDp = 390)
@Composable
private fun NavigationStates() = Sheet("主导航") {
    var selected by remember { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        M3BottomNavigation(selected = selected, onSelect = { selected = it }, collapsed = false)
    }
    M3SectionTitle("滚动收起")
    M3BottomNavigation(selected = selected, onSelect = { selected = it }, collapsed = true)
}

@Preview(name = "浅色", group = "03 · 颜色与字级", widthDp = 390)
@Composable
private fun LightTokens() = Tokens(false)

@Preview(name = "深色", group = "03 · 颜色与字级", widthDp = 390)
@Composable
private fun DarkTokens() = Tokens(true)

@Composable
private fun Tokens(dark: Boolean) = Sheet("颜色与字级", dark) {
    val colors = MaterialTheme.colorScheme
    listOf(
        Triple("主色", colors.primary, colors.onPrimary),
        Triple("辅助色", colors.secondary, colors.onSecondary),
        Triple("强调色", colors.tertiary, colors.onTertiary),
        Triple("错误", colors.error, colors.onError),
        Triple("容器", colors.surfaceContainerHigh, colors.onSurface),
    ).forEach { (name, fill, ink) ->
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = fill, contentColor = ink) {
            Text(name, Modifier.padding(12.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
    M3Card {
        val type = MaterialTheme.typography
        Text("¥ 12,345.67", style = type.displaySmall)
        Text("月度报告", style = type.titleLarge)
        Text("支出分类", style = type.titleMedium)
        Text("餐饮与交通", style = type.bodyLarge)
        Text("更新于今天 12:30", style = type.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun Sheet(
    title: String,
    dark: Boolean = false,
    reverse: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    M3Theme(M3Appearance(mode = if (dark) 2 else 1, reverse = reverse, motion = false, haptics = false)) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
            }
        }
    }
}
