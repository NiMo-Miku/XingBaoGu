package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.xingbaogu.core.model.statistics.CategoryStat
import com.xingbaogu.core.model.statistics.StatisticsDimension
import com.xingbaogu.ui.vm.StatisticsDimensionMode
import com.xingbaogu.ui.vm.StatisticsViewModel

internal val chartColors: List<Color>
    @Composable get() = with(MaterialTheme.colorScheme) { listOf(tertiary, secondary, primary, error, inversePrimary) }

@Composable
internal fun M3TimeStrip(month: String, year: Int, monthly: Boolean, vm: StatisticsViewModel) {
    val now = remember { YearMonth.now() }
    val count = if (monthly) 120 else 21
    val initial = if (monthly) java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.parse(month), now).toInt() else now.year - year
    val scroll = rememberLazyListState(initial.coerceIn(0, count - 1))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (monthly) {
            val visible by remember(scroll) { derivedStateOf { now.minusMonths(scroll.firstVisibleItemIndex.toLong()).year } }
            Text("${visible}年", Modifier.padding(end = 8.dp), color = MaterialTheme.colorScheme.primary)
        }
        LazyRow(Modifier.weight(1f), state = scroll, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(count) { i ->
                val date = now.minusMonths(i.toLong())
                val y = now.year - i
                if (monthly && i > 0 && date.monthValue == 12) Text("${date.year}年", Modifier.padding(12.dp))
                val label = if (monthly) when (i) { 0 -> "本月"; 1 -> "上月"; else -> "${date.monthValue}月" }
                    else when (i) { 0 -> "今年"; 1 -> "去年"; else -> "${y}年" }
                FilterChip(if (monthly) date.toString() == month else y == year,
                    { if (monthly) vm.selectMonth(date.toString()) else vm.selectYear(y) }, { Text(label) })
            }
        }
    }
}

private data class ArcPart(val category: CategoryStat, val from: Float, val to: Float, val index: Int)
private data class Band(val dim: StatisticsDimension, val radius: Float, val parts: List<ArcPart>)

@Composable
internal fun M3CategoryExplorer(
    state: StatisticsViewModel.UiState, vm: StatisticsViewModel, palette: List<Color>,
    rank: @Composable (CategoryStat, Int, () -> Unit) -> Unit,
) {
    val expense = state.expense ?: return
    val income = state.income ?: return
    val out = StatisticsDimension.EXPENSE
    val inc = StatisticsDimension.INCOME
    val all = StatisticsDimensionMode.ALL
    val parent = state.drillParentId
    var origin by remember(state.bookId) { mutableStateOf(state.dimensionMode) }
    val mode = if (parent == null) state.dimensionMode else origin
    val active = if (mode == StatisticsDimensionMode.INCOME) inc else out
    fun close() {
        vm.backToRanking()
        vm.setDimensionMode(origin)
    }
    fun choose(c: CategoryStat, dim: StatisticsDimension) {
        val id = c.categoryId ?: return
        if (id == parent && dim == active) close()
        else {
            origin = mode
            vm.drillToDimension(dim, id, c.name)
        }
    }
    BackHandler(LocalM3PageActive.current && parent != null && state.billDialog == null) { close() }
    if (parent != null) TextButton({ close() }) { Text("‹ 返回一级 · ${state.drillParentName}") }
    else Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(all to "全部", StatisticsDimensionMode.EXPENSE to "支出", StatisticsDimensionMode.INCOME to "收入").forEach { (key, name) ->
            FilterChip(mode == key, { vm.setDimensionMode(key) }, { Text(name) })
        }
    }
    val groups = buildList {
        if (mode != StatisticsDimensionMode.INCOME) add(out to expense.categories)
        if (mode != StatisticsDimensionMode.EXPENSE) add(inc to income.categories)
    }
    val dual = parent == null && mode == all
    val data = if (parent == null) groups else listOf(active to state.drillCategories)
    val maxTotal = maxOf(expense.totalExpense, income.totalIncome)
    val bands = data.mapIndexed { i, (dim, cats) ->
        val total = if (dim == out) expense.totalExpense else income.totalIncome
        val fraction = when {
            !dual -> 1.0
            maxTotal <= 0 -> 0.0
            else -> (total / maxTotal).coerceIn(0.0, 1.0)
        }
        val sum = cats.sumOf { it.total.coerceAtLeast(0.0) }
        var degrees = 0f
        val parts = cats.mapIndexedNotNull { index, c ->
            if (sum <= 0 || c.total <= 0 || fraction <= 0) null else {
                val begin = degrees
                degrees += (360 * fraction * (c.total / sum)).toFloat()
                ArcPart(c, begin, degrees, index)
            }
        }
        Band(dim, if (i == 0) .41f else .245f, parts)
    }
    val motion = LocalAppearance.current.motion
    val sweep = chartEntrance()
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val pick by rememberUpdatedState<(CategoryStat, StatisticsDimension) -> Unit> { c, dim ->
        if (parent == null) choose(c, dim) else c.categoryId?.let { vm.openBillDialog(it, c.name) }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(192.dp).pointerInput(bands) {
            detectTapGestures { p ->
                val dx = p.x - size.width / 2f
                val dy = p.y - size.height / 2f
                val radius = kotlin.math.sqrt(dx * dx + dy * dy) / minOf(size.width, size.height)
                val band = bands.firstOrNull { kotlin.math.abs(radius - it.radius) <= .06f } ?: return@detectTapGestures
                val angle = ((Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())) + 450) % 360).toFloat()
                band.parts.firstOrNull { angle >= it.from && angle < it.to }?.let { pick(it.category, band.dim) }
            }
        }) {
            val side = size.minDimension
            val style = Stroke(side * .12f)
            bands.forEach { band ->
                val r = side * band.radius
                drawCircle(track, r, style = style)
                band.parts.forEach { part ->
                    drawArc(palette[part.index % palette.size], part.from - 90f, (minOf(part.to, 360f * sweep.value) - part.from).coerceAtLeast(0f), false,
                        Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = style)
                }
            }
        }
        if (bands.all { it.parts.isEmpty() }) Text(if (parent == null) "暂无收支" else "暂无明细")
    }
    if (dual) Text("外圈支出 · 内圈收入", style = MaterialTheme.typography.labelMedium)
    groups.forEach { (dim, categories) ->
        Text(if (dim == out) "支出排行" else "收入排行", style = MaterialTheme.typography.titleMedium)
        categories.forEachIndexed { index, c ->
            rank(c, index) { choose(c, dim) }
            if (parent != null && c.categoryId == parent && dim == active) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("${c.name} · 分类明细", color = MaterialTheme.colorScheme.primary)
                        state.drillCategories.firstOrNull { it.categoryId == null }?.let { onlyParent ->
                            rank(onlyParent, -1) {
                                state.drillParentId?.let { vm.openParentOnlyBillDialog(it, onlyParent.name) }
                            }
                        }
                        state.drillCategories.filter { it.categoryId != null }.forEachIndexed { n, child ->
                            rank(child, n) { child.categoryId?.let { vm.openBillDialog(it, child.name) } }
                        }
                        TextButton({ close() }) { Text("收起") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun chartEntrance(): androidx.compose.runtime.State<Float> {
    val enabled = LocalAppearance.current.motion
    val progress = androidx.compose.runtime.remember(enabled) { androidx.compose.animation.core.Animatable(if (enabled) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(progress) {
        if (enabled) progress.animateTo(1f, androidx.compose.animation.core.tween(700))
    }
    return progress.asState()
}
