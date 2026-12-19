package com.xingbaogu.ui.uimaterial3

import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.xingbaogu.ui.format.formatMonthZh
import com.xingbaogu.ui.vm.BillListViewModel

@Composable
internal fun homePreferences(): SharedPreferences = LocalContext.current.getSharedPreferences("m3_home_preferences", 0)

internal fun homeBudget(prefs: SharedPreferences, bookId: Long): Double? {
    if (bookId <= 0L) return null
    val raw = prefs.getString("monthly_budget_$bookId", null) ?: prefs.getString("monthly_budget", null)
    return raw?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
}

private fun actionVector(calendar: Boolean) = ImageVector.Builder(if (calendar) "Calendar" else "Search", 24.dp, 24.dp, 24f, 24f).apply {
    path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
        if (calendar) {
            moveTo(3f, 5f); horizontalLineTo(21f); verticalLineTo(21f); horizontalLineTo(3f); close()
            moveTo(3f, 10f); horizontalLineTo(21f)
            moveTo(8f, 2f); verticalLineTo(8f); moveTo(16f, 2f); verticalLineTo(8f)
            moveTo(7f, 15f); horizontalLineTo(11f)
        } else {
            moveTo(17f, 10f); curveTo(17f, 19.33f, 3f, 19.33f, 3f, 10f)
            curveTo(3f, .67f, 17f, .67f, 17f, 10f); close()
            moveTo(15f, 15f); lineTo(21f, 21f)
        }
    }
}.build()

private fun modeVector(dark: Boolean) = ImageVector.Builder(if (dark) "LightMode" else "DarkMode", 24.dp, 24.dp, 24f, 24f).apply {
    if (dark) {
        // 独立描边，留出太阳中心和八条光芒之间的负空间。
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round) {
            moveTo(16.25f, 12f)
            curveTo(16.25f, 14.35f, 14.35f, 16.25f, 12f, 16.25f)
            curveTo(9.65f, 16.25f, 7.75f, 14.35f, 7.75f, 12f)
            curveTo(7.75f, 9.65f, 9.65f, 7.75f, 12f, 7.75f)
            curveTo(14.35f, 7.75f, 16.25f, 9.65f, 16.25f, 12f)
            close()
            moveTo(12f, 1.7f); lineTo(12f, 4.4f)
            moveTo(12f, 19.6f); lineTo(12f, 22.3f)
            moveTo(1.7f, 12f); lineTo(4.4f, 12f)
            moveTo(19.6f, 12f); lineTo(22.3f, 12f)
            moveTo(4.9f, 4.9f); lineTo(6.6f, 6.6f)
            moveTo(17.4f, 17.4f); lineTo(19.1f, 19.1f)
            moveTo(4.9f, 19.1f); lineTo(6.6f, 17.4f)
            moveTo(17.4f, 6.6f); lineTo(19.1f, 4.9f)
        }
    } else {
        path(fill = SolidColor(Color.Black)) {
            moveTo(20f, 15.5f); curveTo(16f, 17f, 11f, 15f, 10f, 11f); curveTo(9f, 7f, 11f, 4f, 14.5f, 3f); curveTo(9f, 2f, 4f, 6f, 4f, 11.5f); curveTo(4f, 17.5f, 10f, 21f, 15.5f, 19f); curveTo(17.5f, 18.3f, 19f, 17f, 20f, 15.5f); close()
        }
    }
}.build()

@Composable
internal fun HomeIcons(search: () -> Unit, calendar: () -> Unit) {
    val appearance by M3AppearancePrefs.appearance.collectAsState()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (appearance.mode) { 1 -> false; 2 -> true; else -> systemDark }
    // 旧画面先从按钮中心揭开，再交替日月；首帧直接显示当前模式。
    val daylight by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (dark) 1f else 0f,
        animationSpec = if (appearance.motion) androidx.compose.animation.core.tween(440, delayMillis = 55)
            else androidx.compose.animation.core.snap(),
        label = "day-night-icon",
    )
    var anchor by remember { mutableStateOf<Offset?>(null) }
    IconButton(
        onClick = { M3ThemeSwitch.request(if (dark) 1 else 2, anchor) },
        modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow().center }
            .semantics { contentDescription = if (dark) "切换到浅色模式" else "切换到深色模式" },
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(remember { modeVector(false) }, null, Modifier.graphicsLayer {
                val exit = daylight
                alpha = (1f - exit * 1.65f).coerceAtLeast(0f)
                rotationZ = -55f * exit
                translationY = size.height * .32f * exit
                scaleX = 1f - .58f * exit
                scaleY = scaleX
            })
            Icon(remember { modeVector(true) }, null, Modifier.graphicsLayer {
                val rise = daylight
                alpha = (1f - (1f - rise) * 1.65f).coerceAtLeast(0f)
                rotationZ = 90f * (rise - 1f)
                translationY = size.height * .32f * (1f - rise)
                scaleX = .42f + .58f * rise
                scaleY = scaleX
            })
        }
    }
    val searchOrigin = rememberM3OriginClick()
    IconButton(onClick = { searchOrigin.invoke(search) }, modifier = searchOrigin.modifier) { Icon(remember { actionVector(false) }, "搜索账单") }
    val calendarOrigin = rememberM3OriginClick()
    IconButton(onClick = { calendarOrigin.invoke(calendar) }, modifier = calendarOrigin.modifier) { Icon(remember { actionVector(true) }, "日历") }
}

@Composable
internal fun m3IsDarkTheme(): Boolean = when (LocalAppearance.current.mode) {
    1 -> false
    2 -> true
    else -> androidx.compose.foundation.isSystemInDarkTheme()
}

@Composable
internal fun HomeSummary(state: BillListViewModel.UiState, compactProgress: Float, budget: Double?, prefs: SharedPreferences, onBudget: () -> Unit) {
    val collapse = compactProgress.coerceIn(0f, 1f)
    val label = MaterialTheme.typography.labelLarge.copy(fontSize = (14f - collapse).sp, lineHeight = (20f - 2f * collapse).sp)
    val appearance = LocalAppearance.current
    val density = appearance.density
    val stats = state.stats
    val colors = MaterialTheme.colorScheme
    val expenseColor = M3MoneyColors.expense
    val incomeColor = M3MoneyColors.income
    // 概览卡保持主题主色（primaryContainer）底色；它的“悬浮感”来自盖在流水之上的层级（zIndex），
    // 不是靠换底色。外层仍留边距 + 大圆角 + 阴影。
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp + 8.dp * collapse, vertical = 10.dp),
        shape = RoundedCornerShape(36.dp - 7.dp * collapse),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.fillMaxWidth().summaryWash().drawBehind {
            val center = Offset(size.width * 1.04f, -size.height * .22f)
            repeat(3) { i ->
                drawCircle(colors.onPrimaryContainer.copy(alpha = .065f - i * .012f),
                    size.width * (.24f + i * .055f - collapse * .04f), center, style = Stroke(1.dp.toPx()))
            }
        }.padding(horizontal = 18.dp * density, vertical = androidx.compose.ui.unit.lerp(18.dp, 11.dp, collapse))) {
            Text(formatMonthZh(state.month) + " · 支出", style = label, color = colors.onPrimaryContainer)
            Text(stats?.let { money(it.totalExpense) } ?: "—", style = MaterialTheme.typography.displaySmall.copy(
                fontSize = (36f - 6f * collapse).sp, lineHeight = (44f - 8f * collapse).sp),
                color = expenseColor, maxLines = 1, softWrap = false)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val income = "收入 " + (stats?.let { money(it.totalIncome) } ?: "—")
                val expense = "结余 " + (stats?.let { money(it.balance, true) } ?: "—")
                val incomeFirst = prefs.getBoolean("income_first", false)
                if (incomeFirst) {
                    Text(income, Modifier.weight(1f), style = label, color = incomeColor, maxLines = 1)
                    Text(expense, Modifier.weight(1f), style = label, color = colors.onPrimaryContainer, maxLines = 1)
                } else {
                    Text(expense, Modifier.weight(1f), style = label, color = colors.onPrimaryContainer, maxLines = 1)
                    Text(income, Modifier.weight(1f), style = label, color = incomeColor, maxLines = 1)
                }
            }
            val reveal = (1f - collapse / .88f).coerceIn(0f, 1f)
            if (reveal > 0f) {
                val left = if (budget != null && stats != null) budget - stats.totalExpense else null
                val showBudget = prefs.getBoolean("show_budget_${state.bookId}", prefs.getBoolean("show_budget", true))
                val source = rememberM3OriginClick()
                val month = remember(state.month) { YearMonth.parse(state.month) }
                val today = LocalDate.now()
                val days = month.lengthOfMonth()
                val elapsed = when {
                    today < month.atDay(1) -> 0
                    today > month.atEndOfMonth() -> days
                    else -> today.dayOfMonth
                }
                val caption = when {
                    left != null && left < 0 -> "已超支 ${money(-left)}"
                    left != null -> "预算剩余 ${money(left)}"
                    budget != null -> "预算剩余 —"
                    elapsed == 0 -> "本月尚未开始"
                    today > month.atEndOfMonth() -> "本月共 $days 天"
                    else -> "本月已过 $elapsed 天"
                }
                val warning = left != null && left < 0
                val action = if (budget == null) "设置预算" else if (showBudget) "设置" else "设置显示"
                Column(Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                    val child = measurable.measure(constraints)
                    layout(child.width, (child.height * reveal).roundToInt()) { child.place(0, 0) }
                }.graphicsLayer { alpha = reveal * reveal }.then(source.modifier)
                    .clickable(enabled = reveal > .8f) { source.invoke(onBudget) }
                    .heightIn(min = 48.dp).padding(top = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(caption, Modifier.weight(1f), color = if (warning) expenseColor else colors.onPrimaryContainer)
                        Text("$action  ›", style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer)
                    }
                    if (showBudget || budget == null) {
                        val fraction = if (budget == null) elapsed.toFloat() / days else ((stats?.totalExpense ?: 0.0) / budget).toFloat()
                        M3ProgressRail(progress = fraction, modifier = Modifier.padding(top = 4.dp),
                            color = when { warning -> expenseColor; budget == null -> colors.primary.copy(alpha = .72f); else -> colors.primary },
                            highlight = true, reveal = { reveal })
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeSettings(open: () -> Unit) {
    val prefs = homePreferences()
    var hidden by remember { mutableStateOf(prefs.getStringSet("hidden_modules", emptySet()).orEmpty().toSet()) }
    var incomeFirst by remember { mutableStateOf(prefs.getBoolean("income_first", false)) }
    M3Card {
        M3SectionTitle("首页模块")
        listOf("overview" to "月收支概览", "flow" to "每日流水").forEach { (id, label) ->
            M3SettingsRow(label, id !in hidden) { enabled ->
                hidden = if (enabled) hidden - id else hidden + id
                prefs.edit().putStringSet("hidden_modules", hidden).apply()
            }
        }
        M3SettingsRow("收入排在支出前", incomeFirst) {
            incomeFirst = it; prefs.edit().putBoolean("income_first", it).apply()
        }
        val source = rememberM3OriginClick()
        TextButton(onClick = { source.invoke(open) }, modifier = source.modifier) { Text("月预算设置") }
    }
}

@Composable
internal fun HomeBudgetPage(bookId: Long, back: () -> Unit) {
    val prefs = homePreferences()
    var amount by remember(bookId) { mutableStateOf(homeBudget(prefs, bookId)?.toString().orEmpty()) }
    var show by remember(bookId) { mutableStateOf(prefs.getBoolean("show_budget_$bookId", prefs.getBoolean("show_budget", true))) }
    val valid = amount.toDoubleOrNull()?.let { it.isFinite() && it > 0 } == true
    M3Page("月预算设置", onBack = back) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            M3Hero {
                Text("每月支出上限", style = MaterialTheme.typography.headlineSmall)
                Text("预算按账本分别保存，首次使用时可沿用旧版预算。")
            }
            M3FormField(amount, { if (it.matches(Regex("[0-9]{0,12}([.][0-9]{0,2})?"))) amount = it }, "月预算（元）",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = amount.isNotEmpty() && !valid)
            M3SettingsRow("在月收支概览显示进度", show) { show = it }
            M3ActionButton("保存预算", onClick = {
                val editor = prefs.edit().putString("monthly_budget_$bookId", amount).putBoolean("show_budget_$bookId", show)
                editor.apply(); back()
            }, modifier = Modifier.fillMaxWidth(), enabled = valid && bookId > 0L)
            TextButton({ prefs.edit().putString("monthly_budget_$bookId", "").apply(); back() }, enabled = bookId > 0L) { Text("清除预算") }
        }
    }
}
