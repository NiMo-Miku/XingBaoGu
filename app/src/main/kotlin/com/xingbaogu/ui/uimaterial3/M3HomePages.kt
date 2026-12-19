package com.xingbaogu.ui.uimaterial3

import com.xingbaogu.core.model.Asset
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.statistics.CategoryStat
import com.xingbaogu.ui.format.formatMonthZh
import com.xingbaogu.ui.format.label
import com.xingbaogu.ui.uimaterial3.DisplayPrefs
import com.xingbaogu.ui.format.formatDateTime
import com.xingbaogu.ui.format.formatClock
import com.xingbaogu.ui.vm.BillListViewModel
import com.xingbaogu.ui.vm.DailyWindow
import com.xingbaogu.ui.vm.LedgerSessionViewModel
import com.xingbaogu.ui.vm.StatisticsDimensionMode
import com.xingbaogu.ui.vm.StatisticsPeriod
import com.xingbaogu.ui.vm.StatisticsViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged


// 日期/时间 formatter 是线程安全且昂贵的：提到顶层只建一次，别在每次组合的每个 item 里 ofPattern。
private val m3DayHeaderFmt = DateTimeFormatter.ofPattern("MM月dd日 · EEEE", Locale.CHINA)

@Composable
fun M3BillHome(vm: BillListViewModel, state: BillListViewModel.UiState, bookName: String, onSwitchTab: (Int) -> Unit, onAdd: () -> Unit, onDetail: (LedgerEntryId) -> Unit, onSearch: () -> Unit, onCalendar: () -> Unit, onBudget: () -> Unit) {
    val prefs = homePreferences()
    val hidden = prefs.getStringSet("hidden_modules", emptySet()).orEmpty()
    val flow = "flow" !in hidden
    val summary = "overview" !in hidden
    val budget = homeBudget(prefs, state.bookId)
    var selectedEntry by remember(state.bookId) { mutableStateOf<LedgerEntryId?>(null) }
    val wide = LocalConfiguration.current.screenWidthDp >= 720 && flow
    val listState = androidx.compose.runtime.key(state.bookId) { rememberLazyListState() }
    val collapsed by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 96 } }
    // 折叠进度是逐帧变化的 State：只在独立子作用域里读（见 rememberDockCollapseProgress / M3HomeSummaryHost），
    // 这样 60fps 的折叠动画不会重跑本页整个 LazyColumn 的 item DSL，也不会连带可见的 M3LedgerRow 重组。
    val summaryProgress = rememberDockCollapseProgress()
    val onLoadMore = remember(vm) { { vm.loadMore() } }
    M3Page("账单", "$bookName · ${formatMonthZh(state.month)}", navigation = { M3BottomNavigation(0, onSwitchTab) }, navRail = { M3BottomNavigation(0, onSwitchTab) }, fab = {
         M3MorphFab(onAdd, expanded = !collapsed)
    }, actions = { HomeIcons(onSearch, onCalendar) }) { padding ->
        val groups = remember(state.items) {
            state.items.groupBy { Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate() }
        }
        val months = remember(groups) {
            buildMap<String, String> {
                groups.forEach { (day, entries) ->
                    val month = YearMonth.from(day).toString()
                    entries.forEach { put("${it.entryId.kind}-${it.entryId.id}", month) }
                }
            }
        }
        val loadMoreReady by rememberUpdatedState(state.error == null && !state.loadingMore && state.nextCursor != null)
        LaunchedEffect(listState, months, flow) {
            snapshotFlow {
                val layout = listState.layoutInfo
                val rows = layout.visibleItemsInfo
                HomeFlowSnapshot(
                    month = rows.firstNotNullOfOrNull { months[it.key.toString()] },
                    lastIndex = rows.lastOrNull()?.index ?: -1,
                    total = layout.totalItemsCount,
                    canLoadMore = loadMoreReady,
                )
            }.distinctUntilChanged().collect { snap ->
                if (flow && snap.month != null) vm.onVisibleMonthChanged(snap.month)
                if (flow && snap.lastIndex >= 0 && snap.canLoadMore && snap.lastIndex >= snap.total - 5) vm.loadMore()
            }
        }
        // 概览磁贴盖在流水之上（zIndex 高于流水）：滚动时流水从它下面穿过、被它遮住。
        var summaryHeightPx by remember(summary) { mutableIntStateOf(0) }
        val foldRows = summary && LocalAppearance.current.motion
        val summaryInset = with(androidx.compose.ui.platform.LocalDensity.current) { summaryHeightPx.toDp() }
        Box(Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxSize(), contentPadding = PaddingValues(top = summaryInset + (if (summary) 5.dp else 12.dp), bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (flow) {
                val firstDay = groups.keys.firstOrNull()
                if (firstDay == null) item(key = "home-flow-title") { M3SectionTitle("最近流水") }
                if (state.loading && state.items.isEmpty()) item(key = "home-flow-loading") {
                    M3Card { M3LoadingSkeleton(rows = 3) }
                }
                if (state.items.isEmpty() && !state.loading) item(key = "home-flow-empty") { M3Card { Text("还没有流水", style = MaterialTheme.typography.titleMedium); Text("记录第一笔，让日常收支一目了然。", Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                groups.forEach { (day, entries) ->
                    // 与统计口径一致：不计收支的不算，已退款部分从支出里扣掉。
                    val counted = entries.filterIsInstance<LedgerItem.Bill>().filterNot { it.bill.excludeFromTotal }
                    val expense = counted.filter { it.displayType == LedgerDisplayType.EXPENSE }.sumOf { it.bill.amount - (it.bill.refundAmount ?: 0.0) }
                    val income = counted.filter { it.displayType == LedgerDisplayType.INCOME }.sumOf { it.bill.amount }
                    val headerKey = "day-$day"
                    item(key = headerKey, contentType = "home-day") {
                        // 首日标题、日期、笔数和当日收支作为一个图层运动，后续日期各自成组。
                        Column(
                            modifier = if (foldRows) Modifier.foldIntoSummary(listState, headerKey, header = true) else Modifier,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (day == firstDay) M3SectionTitle("最近流水")
                            M3DayHeader(day, expense, income, entries.size)
                        }
                    }
                    items(entries, key = { "${it.entryId.kind}-${it.entryId.id}" }, contentType = { "home-ledger-row" }) { entry ->
                        val rowKey = "${entry.entryId.kind}-${entry.entryId.id}"
                        M3LedgerRow(entry, bookName, selected = wide && selectedEntry == entry.entryId,
                            modifier = if (foldRows) Modifier.foldIntoSummary(listState, rowKey) else Modifier,
                            onClick = { selectedEntry = entry.entryId; if (!wide) onDetail(entry.entryId) })
                    }
                }
                if (state.loadingMore) item(key = "home-flow-more-busy") { Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { M3LoadingDots() } }
                else if (state.nextCursor != null) item(key = "home-flow-more") { M3LoadMoreHint(onLoadMore) }
                item(key = "home-flow-tail") { Spacer(Modifier.height(LocalDockInset.current + 96.dp)) }
                    } else item(key = "home-flow-hidden") { Text("流水已隐藏，可在主题中恢复。") }
                }
        if (wide) {
            val entry = state.items.firstOrNull { it.entryId == selectedEntry }
            Card(Modifier.weight(.8f).fillMaxSize().padding(vertical = 10.dp), shape = RoundedCornerShape(32.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp)) {
                    M3SectionTitle("流水详情")
                    if (entry == null) Text("选择一笔流水，查看完整信息。", color = MaterialTheme.colorScheme.onSurfaceVariant) else {
                        M3LedgerDetail(entry, bookName)
                         val source = rememberM3OriginClick()
                         TextButton(onClick = { source.invoke { onDetail(entry.entryId) } }, modifier = source.modifier) { Text("查看完整详情") }
                    }
                }
            }
        }
        }
        if (summary) androidx.compose.foundation.layout.Box(
            Modifier.align(Alignment.TopStart).fillMaxWidth().zIndex(1f).onSizeChanged { summaryHeightPx = it.height },
        ) {
            M3HomeSummaryHost(state, summaryProgress, budget, prefs, onBudget)
        }
        }
    }
    }

private data class HomeFlowSnapshot(val month: String?, val lastIndex: Int, val total: Int, val canLoadMore: Boolean)

// LazyColumn 的 offset=0 在概览下方的内容起点。用相对位置而非时间驱动，反向滚动立即复原。
private fun Modifier.foldIntoSummary(list: androidx.compose.foundation.lazy.LazyListState, key: String, header: Boolean = false) = graphicsLayer {
    val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    val start = if (header) 0f else 16.dp.toPx()
    val t = if (item == null) 0f else ((start - item.offset) / (start + item.size * .88f)).coerceIn(0f, 1f)
    val fold = t * t * (3f - 2f * t)
    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, .12f)
    cameraDistance = 18f * density
    rotationX = -28f * fold
    scaleX = 1f - .18f * fold
    scaleY = scaleX
    alpha = 1f - fold
}

/** 在独立子作用域读取 LocalDockCollapsed（compositionLocalOf）：折叠翻转只重组这一个函数，不重跑整个首页。 */
@Composable
private fun rememberDockCollapseProgress(): State<Float> {
    val collapsed = LocalDockCollapsed.current
    val motion = LocalAppearance.current.motion
    return androidx.compose.animation.core.animateFloatAsState(
        if (collapsed) 1f else 0f,
        animationSpec = if (motion) androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 340f) else androidx.compose.animation.core.snap(),
        label = "home-summary-collapse",
    )
}

/** 只有这里读 summaryProgress.value：逐帧重组被限制在摘要卡子树内（HomeSummary 只读，签名不能改）。 */
@Composable
private fun M3HomeSummaryHost(state: BillListViewModel.UiState, progress: State<Float>, budget: Double?, prefs: android.content.SharedPreferences, onBudget: () -> Unit) {
    HomeSummary(state, progress.value, budget, prefs, onBudget)
}

/** 无文字的「加载更早流水」触发：居中的小胶囊 + 绘制的向下 V 形（形状引导，不用文案）。 */
@Composable
private fun M3LoadMoreHint(onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = onClick)
                .semantics { contentDescription = "加载更早的流水" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().padding(11.dp)) {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(size.width * .18f, size.height * .36f)
                    lineTo(size.width * .5f, size.height * .68f)
                    lineTo(size.width * .82f, size.height * .36f)
                }
                drawPath(path, tint, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
private fun M3DayHeader(day: LocalDate, expense: Double, income: Double, count: Int) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 6.dp, top = 12.dp, bottom = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(day.format(m3DayHeaderFmt), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold); Text("$count 笔", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Column(horizontalAlignment = Alignment.End) { M3AmountText("−${money(expense)}", income = false, style = MaterialTheme.typography.bodySmall); M3AmountText("+${money(income)}", income = true, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun M3LedgerDetail(entry: LedgerItem, bookName: String) {
    when (entry) {
        is LedgerItem.Bill -> {
            val incoming = entry.displayType == LedgerDisplayType.INCOME
             Text(entry.m3ReimbursementDisplayTitle() ?: entry.childCategoryName.ifBlank { entry.parentCategoryName }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            M3AmountText((if (incoming) "+" else "−") + money(entry.bill.amount), income = incoming, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.displaySmall)
             val path = entry.m3CategoryPath()
             HorizontalDivider(Modifier.padding(vertical = 18.dp)); M3DetailLine("分类", path); M3DetailLine("时间", formatDateTime(entry.time)); M3DetailLine("账户", entry.assetName.ifBlank { "无账户" }); M3DetailLine("账本", bookName); M3DetailLine("备注", entry.bill.remark?.ifBlank { "无" } ?: "无")
        }
        is LedgerItem.Transfer -> {
            Text("账户转账", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); Text(money(entry.transfer.fromAmount), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
             HorizontalDivider(Modifier.padding(vertical = 18.dp)); M3DetailLine("转出", entry.fromAssetName); M3DetailLine("转入", entry.toAssetName); M3DetailLine("手续费", money(entry.transfer.serviceCharge)); M3DetailLine("时间", formatDateTime(entry.time))
        }
    }
}

@Composable
fun M3LedgerRow(entry: LedgerItem, bookName: String? = null, selected: Boolean = false, modifier: Modifier = Modifier, showTime: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val appearance = LocalAppearance.current
    val density = appearance.density
    // 行内文案（时间解析 + joinToString）只随条目变化，缓存起来避免每次重组重算。
    val displayKey = "${DisplayPrefs.onlyChildCategory}|${DisplayPrefs.swapRemarkCategory}|${DisplayPrefs.showRemark}|${DisplayPrefs.showAccount}"
    val visual = remember(entry, showTime, displayKey) {
        m3LedgerRowVisual(entry, showTime)
    }
    // 深色下 surfaceContainerLow 与 background 几乎同色（#1D1B20 vs #141218）→ 流水卡改 surfaceContainerHigh
    // 再加 1dp outlineVariant 描边拉开边界；浅色保持现状（surfaceContainerLow、无描边）。
    val tint = when (entry) {
        is LedgerItem.Transfer -> scheme.primary
        is LedgerItem.Bill -> if (entry.displayType == LedgerDisplayType.INCOME) M3MoneyColors.income else M3MoneyColors.expense
    }
    val bill = (entry as? LedgerItem.Bill)?.bill
    val refunded = bill?.refundAmount ?: 0.0
    val emphasis = when {
        entry !is LedgerItem.Bill -> M3TileEmphasis.NONE
        entry.displayType == LedgerDisplayType.INCOME && entry.bill.refundSourceBillId != null -> M3TileEmphasis.REFUND_IN
        entry.displayType != LedgerDisplayType.EXPENSE || refunded <= 0.0 -> M3TileEmphasis.NONE
        m3RefundRemaining(entry.bill.amount, refunded) <= 0.0 -> M3TileEmphasis.REFUNDED
        else -> M3TileEmphasis.PART_REFUND
    }
    M3FlowTile(modifier = modifier, onClick = onClick, selected = selected, emphasis = emphasis,
        refundFraction = if (emphasis == M3TileEmphasis.PART_REFUND) (refunded / requireNotNull(bill).amount).toFloat() else 1f,
        leading = { Surface(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(14.dp), color = tint.copy(alpha = 0.13f)) { Box(contentAlignment = Alignment.Center) { Text(visual.glyph, color = tint) } } },
        title = {
                Text(visual.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(visual.subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }, trailing = {
            if (entry is LedgerItem.Bill) {
                LedgerAmount(visual.amount, entry.displayType == LedgerDisplayType.INCOME, emphasis, refunded)
            } else {
                Text(visual.amount, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = tint)
            }
        })
}

private class M3LedgerRowVisual(val title: String, val subtitle: String, val amount: String, val glyph: String)

private fun m3LedgerRowVisual(entry: LedgerItem, showTime: Boolean): M3LedgerRowVisual {
    var title: String; var subtitle: String; var amount: String; var glyph: String
    when (entry) {
        is LedgerItem.Bill -> {
            val category = entry.m3CategoryPath()
            val remark = entry.bill.remark?.takeIf(String::isNotBlank)
            val fundIncome = remark?.startsWith("基金收益｜") == true
            title = entry.m3ReimbursementDisplayTitle() ?: if (fundIncome) "基金收益" else if (DisplayPrefs.swapRemarkCategory || remark == null) category else remark
            val detail = buildList {
                if (DisplayPrefs.showRemark && remark != null && title == category) add(remark)
                if (DisplayPrefs.showAccount && entry.assetName.isNotBlank()) add(entry.assetName)
            }
            val displayParts = if (title == category) detail else listOf(category) + detail
            subtitle = (listOfNotNull(if (showTime) formatClock(entry.time) else null) + displayParts)
                .filter { it.isNotBlank() }.joinToString(" · ")
            val incoming = entry.displayType == LedgerDisplayType.INCOME
            amount = (if (incoming) "+" else "−") + money(entry.bill.amount)
            glyph = entry.childCategoryName.firstOrNull()?.toString() ?: entry.parentCategoryName.firstOrNull()?.toString() ?: if (incoming) "↗" else "↘"
        }
        is LedgerItem.Transfer -> {
            title = "${entry.fromAssetName} → ${entry.toAssetName}"
            subtitle = (if (showTime) formatClock(entry.time) + " · " else "") + "转账 · 手续费 ${money(entry.transfer.serviceCharge)}"
            amount = money(entry.transfer.fromAmount); glyph = "⇄"
        }
    }
    return M3LedgerRowVisual(title, subtitle, amount, glyph)
}

internal fun LedgerItem.Bill.m3ReimbursementDisplayTitle(): String? =
    reimbursementSource?.let { "报销：${it.title}" }

@Composable
fun M3StatisticsHome(vm: StatisticsViewModel, state: StatisticsViewModel.UiState, onSwitchTab: (Int) -> Unit, onDetail: (LedgerEntryId) -> Unit) {
    var rangePickerOpen by remember { androidx.compose.runtime.mutableStateOf(false) }
    val palette = chartColors
    val rankReveal = chartEntrance()
    M3Page("统计", "收支分析", navigation = { M3BottomNavigation(1, onSwitchTab) }, navRail = { M3BottomNavigation(1, onSwitchTab) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = LocalDockInset.current).padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                listOf(StatisticsPeriod.DAILY to "日常", StatisticsPeriod.MONTH to "月度", StatisticsPeriod.YEAR to "年度", StatisticsPeriod.CUSTOM to "自定义").forEach { (period, label) ->
                    PeriodButton(label, state.period == period, Modifier.weight(1f)) { vm.setPeriod(period) }
                }
            }
            when (state.period) {
                StatisticsPeriod.DAILY -> Row { DailyWindow.values().forEach { window ->
                    PeriodButton(if (window == DailyWindow.LAST7) "近7天" else "本周", state.dailyWindow == window,
                        Modifier.weight(1f)) { vm.setDailyWindow(window) }
                } }
                StatisticsPeriod.MONTH -> M3TimeStrip(state.month, state.year, true, vm)
                StatisticsPeriod.YEAR -> M3TimeStrip(state.month, state.year, false, vm)
                StatisticsPeriod.CUSTOM -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${state.customStart ?: "选择起始日"}  –  ${state.customEnd ?: "选择截止日"}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { rangePickerOpen = true }) { Text("选择日期") }
                }
            }
            if (state.loading) Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) { M3LoadingDots() }
            val expense = state.expense; val income = state.income
            if (expense != null) {
                M3Card {
                    Text("收支概览", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                         StatAmount("支出", expense.totalExpense, M3MoneyColors.expense)
                         StatAmount("收入", income?.totalIncome ?: 0.0, M3MoneyColors.income)
                        StatAmount("结余", expense.balance, MaterialTheme.colorScheme.primary)
                    }
                    Text("日均 ${money(expense.dailyAverage)}", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.padding(vertical = 14.dp))
                    if (expense.trend.isNotEmpty()) {
                        M3TrendChart(expense.trend, state, vm::setCustomRange)
                        HorizontalDivider(Modifier.padding(vertical = 14.dp))
                    }
                    M3CategoryExplorer(state, vm, palette) { category, index, click ->
                        RankRow(category, index, palette, { rankReveal.value }, click)
                    }
                }
                val changedAssets = remember(state.assetStats) { state.assetStats.filter { it.inflow != 0.0 || it.outflow != 0.0 } }
                if (changedAssets.isNotEmpty()) {
                    M3SectionTitle("账户变动")
                    M3Card {
                        changedAssets.forEachIndexed { assetIndex, asset ->
                            Text(asset.name, style = MaterialTheme.typography.titleSmall)
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AccountMetric("期初", asset.openingBalance, Modifier.weight(1f))
                                AccountMetric("期末", asset.closingBalance, Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AccountMetric("流入", asset.inflow, Modifier.weight(1f), M3MoneyColors.income)
                                AccountMetric("流出", asset.outflow, Modifier.weight(1f), M3MoneyColors.expense)
                            }
                            if (assetIndex != changedAssets.lastIndex) HorizontalDivider(Modifier.padding(vertical = 5.dp))
                        }
                    }
                }
            } else if (!state.loading) M3Card { Text(if (state.error != null) "统计读取失败" else "该时段暂无记录") }
            state.billDialog?.let { dialog -> androidx.compose.material3.AlertDialog(
                onDismissRequest = vm::dismissBillDialog, title = { Text("${dialog.childName} · ${dialog.items.size} 笔") },
                text = {
                    LazyColumn(Modifier.height(380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (dialog.loading) item(key = "dialog-loading") { M3LoadingSkeleton(rows = 4) }
                        else if (dialog.items.isEmpty()) item(key = "dialog-empty") { Text("该分类暂无流水") }
                        items(dialog.items, key = { "${it.entryId.kind}-${it.entryId.id}" }) { entry ->
                            Text(Instant.ofEpochMilli(entry.time).atZone(ZoneId.systemDefault()).toLocalDate().toString(), style = MaterialTheme.typography.labelMedium)
                             androidx.compose.runtime.CompositionLocalProvider(LocalM3Origin provides null) {
                                 M3LedgerRow(entry) { vm.dismissBillDialog(); onDetail(entry.entryId) }
                             }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = vm::dismissBillDialog) { Text("关闭") } },
            ) }
            Spacer(Modifier.height(20.dp))
        }
    }
    if (rangePickerOpen) M3DateRangeDialog(
        initialStart = state.customStart,
        initialEnd = state.customEnd,
        onDismiss = { rangePickerOpen = false },
        onApply = { start, end -> vm.setCustomRange(start, end); rangePickerOpen = false },
    )
}

@Composable
private fun PeriodButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint by androidx.compose.animation.animateColorAsState(
        if (selected) scheme.secondaryContainer else scheme.secondaryContainer.copy(alpha = 0f),
        if (LocalAppearance.current.motion) androidx.compose.animation.core.tween(230) else androidx.compose.animation.core.snap(),
        label = "period-fill",
    )
    Surface(selected = selected, onClick = onClick, modifier = modifier.padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.large, color = tint,
        contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant) {
        Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AccountMetric(label: String, value: Double, modifier: Modifier, ink: Color = MaterialTheme.colorScheme.onSurface) {
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(money(value), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = ink)
    }
}

@Composable
private fun M3TrendChart(points: List<com.xingbaogu.core.model.statistics.TrendPoint>, state: StatisticsViewModel.UiState, onSelect: (LocalDate, LocalDate) -> Unit) {
    val safePoints = remember(points) {
        points.mapNotNull { point ->
            runCatching { LocalDate.parse(point.date) }.getOrNull()?.let { date ->
                val expense = point.expense.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
                val income = point.income.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
                point.copy(expense = expense, income = income) to date
            }
        }
    }
    if (safePoints.isEmpty()) {
        Text("该时段暂无趋势数据", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val chartPoints = remember(safePoints) { safePoints.map { it.first } }
    val maxValue = remember(chartPoints) { chartPoints.maxOfOrNull { maxOf(it.expense, it.income) }?.coerceAtLeast(1.0) ?: 1.0 }
    val incomeValues = remember(chartPoints) { chartPoints.map { it.income } }
    val expenseValues = remember(chartPoints) { chartPoints.map { it.expense } }
    var selected by remember(chartPoints) { androidx.compose.runtime.mutableIntStateOf(chartPoints.indexOfLast { it.expense > 0.0 || it.income > 0.0 }.coerceAtLeast(0)) }
    val scheme = MaterialTheme.colorScheme
    val growth = chartEntrance()
    val expenseColor = M3MoneyColors.expense
    val incomeColor = M3MoneyColors.income
    selected = selected.coerceIn(chartPoints.indices)
    val point = chartPoints[selected]
    val start = safePoints[selected].second
    val rawNext = safePoints.getOrNull(selected + 1)?.second
    val limit = when (state.period) {
        StatisticsPeriod.YEAR -> LocalDate.of(state.year, 12, 31)
        StatisticsPeriod.MONTH -> YearMonth.parse(state.month).atEndOfMonth()
        StatisticsPeriod.CUSTOM -> state.customEnd ?: start
        StatisticsPeriod.DAILY -> LocalDate.now().let { if (state.dailyWindow == DailyWindow.THIS_WEEK) it.with(java.time.DayOfWeek.MONDAY).plusDays(6) else it }
    }
    val overallStart = when (state.period) {
        StatisticsPeriod.DAILY -> LocalDate.now().let { if (state.dailyWindow == DailyWindow.THIS_WEEK) it.with(java.time.DayOfWeek.MONDAY) else it.minusDays(6) }
        StatisticsPeriod.MONTH -> YearMonth.parse(state.month).atDay(1)
        StatisticsPeriod.YEAR -> LocalDate.of(state.year, 1, 1)
        StatisticsPeriod.CUSTOM -> state.customStart ?: start
    }
    val next = rawNext ?: limit.plusDays(1)
    val first = maxOf(start, overallStart)
    val last = minOf(next.minusDays(1), limit)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("收支趋势", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text((if (first == last) "$first" else "$first 至 $last") + " ›",
             Modifier.clickable(enabled = !state.loading && first <= last, onClickLabel = "查看所选时段分类") { onSelect(first, last) }.padding(vertical = 14.dp),
            style = MaterialTheme.typography.labelLarge, color = scheme.primary)
    }
    Row(Modifier.fillMaxWidth()) {
         Text("支出 ${money(point.expense)}", Modifier.weight(1f), color = expenseColor)
         Text("收入 ${money(point.income)}", Modifier.weight(1f), color = incomeColor)
    }
    Canvas(Modifier.fillMaxWidth().height(84.dp).pointerInput(chartPoints) {
        detectTapGestures { tap ->
            if (size.width > 0) selected = (tap.x / size.width * chartPoints.size).toInt().coerceIn(chartPoints.indices)
        }
    }) {
        val step = size.width / chartPoints.size
        val inset = 6.dp.toPx()
        val cursor = (selected + .5f) * step
        drawLine(scheme.outlineVariant, Offset(cursor, 0f), Offset(cursor, size.height), 1.dp.toPx())
        fun curve(color: Color, values: List<Double>) {
            val spots = values.mapIndexed { i, amount ->
                Offset((i + .5f) * step, size.height - inset - (size.height - 2 * inset) * (amount / maxValue).toFloat() * growth.value)
            }
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(spots.first().x, spots.first().y)
                for (i in 1 until spots.size) {
                    val from = spots[i - 1]
                    val to = spots[i]
                    val middle = (from.x + to.x) / 2f
                    cubicTo(middle, from.y, middle, to.y, to.x, to.y)
                }
            }
            drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            path.lineTo(spots.last().x, size.height)
            path.lineTo(spots.first().x, size.height)
            path.close()
            drawPath(path, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(color.copy(alpha = .18f), Color.Transparent)))
            drawCircle(color, 4.dp.toPx(), spots[selected])
            drawCircle(scheme.surface, 2.dp.toPx(), spots[selected])
        }
         curve(incomeColor, incomeValues)
         curve(expenseColor, expenseValues)
    }
}

@Composable
private fun StatAmount(title: String, value: Double, color: Color) {
    Column(Modifier.width(105.dp)) { Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(money(value), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1) }
}

@Composable
private fun RankRow(category: CategoryStat, index: Int, palette: List<Color>, reveal: () -> Float, onClick: () -> Unit) {
    val color = palette[index % palette.size]
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${index + 1}", Modifier.width(25.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Row { Text(category.name, Modifier.weight(1f)); Text("${category.count} 笔", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            // 自绘圆角条 + 共享的入场进度（原来每行一个 LaunchedEffect+animateFloatAsState，逐帧重组整行；
            // 现在 reveal 的 value 只在 draw 块里读，动画只重绘条本身）。
            M3ProgressRail(progress = (category.percentage / 100.0).toFloat().coerceIn(0f, 1f), modifier = Modifier.padding(top = 4.dp), color = color, height = 6.dp, reveal = reveal)
        }
        Text(money(category.total), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun M3AssetsHome(session: LedgerSessionViewModel.Session, pending: Double, paid: Double, payable: Double = 0.0, receivable: Double = 0.0, onDebt: () -> Unit, onSwitchTab: (Int) -> Unit, onAdd: () -> Unit, onReimburse: () -> Unit, onTransfer: () -> Unit, onAccount: (Long) -> Unit) {
    val assets = session.assets.filter { it.name != "无账户" }
    val net = assets.filter { it.intoTotalAsset }.sumOf { it.balance }
    val debt = assets.filter { it.type == AssetType.CREDIT_ACCOUNT && it.intoTotalAsset }.sumOf { it.balance.coerceAtMost(0.0) }
    // 借出未收回是别人欠我的钱，留在总资产里；借入未归还计入总负债，并在净资产里扣除。
    val totalAssets = net - debt + receivable
    val totalLiabilities = kotlin.math.abs(debt) + payable
    val netWorth = totalAssets - totalLiabilities
    val scroll = rememberScrollState()
    M3Page("资产", "${assets.size} 个账户", fab = { M3MorphFab(onAdd, expanded = true, label = "新增账户") }, navigation = { M3BottomNavigation(2, onSwitchTab) }, navRail = { M3BottomNavigation(2, onSwitchTab) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(bottom = LocalDockInset.current).padding(horizontal = 18.dp)) {
            M3Hero {
                Text("净资产", color = MaterialTheme.colorScheme.onPrimaryContainer); Text(money(netWorth, true), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) { Text("总资产  ${money(totalAssets)}"); Text("总负债  ${money(totalLiabilities)}") }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val colors = MaterialTheme.colorScheme
                val tile = Modifier.weight(1f).fillMaxHeight()
                AssetSummaryTile("报销", "可报", pending, "已报", paid, colors.secondaryContainer, colors.onSecondaryContainer, tile, onReimburse)
                AssetSummaryTile("借贷", "应付", payable, "应收", receivable, colors.tertiaryContainer, colors.onTertiaryContainer, tile, onDebt)
            }
            listOf(AssetType.CASH_ACCOUNT, AssetType.FUND_ACCOUNT, AssetType.CREDIT_ACCOUNT, AssetType.RECHARGE_ACCOUNT, AssetType.INVESTMENT_ACCOUNT).forEach { type ->
                val group = assets.filter { it.type == type }
                if (group.isNotEmpty()) { M3SectionTitle(type.label(), trailing = { Text(money(group.sumOf { it.balance }, true), style = MaterialTheme.typography.labelMedium) }); group.forEach { asset -> M3AssetRow(asset) { onAccount(asset.id) } } }
            }
            if (assets.isEmpty()) M3Card { Text("还没有账户", style = MaterialTheme.typography.titleMedium); Text("可在账户列表中查看或新建账户。") }
            Spacer(Modifier.height(90.dp))
        }
    }
}

@Composable
private fun AssetSummaryTile(
    title: String, first: String, firstAmount: Double, second: String, secondAmount: Double,
    background: Color, foreground: Color, modifier: Modifier, onOpen: () -> Unit,
) {
    val source = rememberM3OriginClick()
    Card(
        onClick = { source.invoke(onOpen) }, modifier = modifier.then(source.modifier),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = background, contentColor = foreground),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("›", style = MaterialTheme.typography.titleLarge)
            }
            AccountMetric(first, firstAmount, Modifier.fillMaxWidth(), foreground)
            AccountMetric(second, secondAmount, Modifier.fillMaxWidth(), foreground)
        }
    }
}


@Composable
private fun M3AssetRow(asset: Asset, onClick: () -> Unit) {
            M3FlowTile(modifier = Modifier.padding(bottom = 8.dp), onClick = onClick,
        leading = { Surface(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) { Box(contentAlignment = Alignment.Center) { Text(asset.name.take(1), fontWeight = FontWeight.SemiBold) } } },
        title = {
                Text(asset.name, style = MaterialTheme.typography.titleSmall)
                Text(asset.remark ?: asset.type.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (asset.type == AssetType.CREDIT_ACCOUNT && (asset.creditLimit ?: 0.0) > 0.0) {
                    val limit = asset.creditLimit ?: 0.0
                    val used = (-asset.balance).coerceAtLeast(0.0).coerceAtMost(limit)
                    val ratio = (used / limit).toFloat().coerceIn(0f, 1f)
                    M3ProgressRail(progress = ratio, modifier = Modifier.padding(top = 5.dp), color = if (ratio >= .85f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, height = 6.dp)
                    Text("已用 ${money(used)} / 额度 ${money(limit)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
        }, trailing = { Text(money(asset.balance, true), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold) })
}

@Composable
fun M3MineHome(bookName: String, billCount: Long, days: Long, onSwitchTab: (Int) -> Unit, onEntry: (String) -> Unit) {
    val entries = listOf("基础设置" to "账单展示与偏好", "我的习惯" to "分类与账户使用习惯", "分类管理" to "管理收支分类", "账本管理" to "切换、新建和整理账本", "标签管理" to "维护账单标签", "自动记账" to "通知、短信与屏幕识别", "备份与恢复" to "ZIP 备份恢复与 CSV 导入导出", "WebDAV 配置" to "远程备份连接", "主题" to "Material You 与颜色", "网络与行情" to "联网和基金收益同步", "关于" to "版本与隐私说明")
    M3Page("我的", bookName, navigation = { M3BottomNavigation(3, onSwitchTab) }, navRail = { M3BottomNavigation(3, onSwitchTab) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = LocalDockInset.current).padding(horizontal = 18.dp)) {
            M3Hero {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("杏鲍菇账本", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); Text("把日子过成喜欢的样子", Modifier.padding(top = 4.dp)) }
                    Surface(Modifier.size(74.dp), shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.tertiaryContainer, shadowElevation = 5.dp) { androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) { Text("✿", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onTertiaryContainer) } }
                }
            }
            if (billCount > 0) M3Card(Modifier.padding(top = 14.dp)) { Text("记账旅程", style = MaterialTheme.typography.titleMedium); Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) { Text("累计记录  $billCount 笔"); Text("坚持  $days 天") } }
            M3SectionTitle("偏好与管理")
            entries.forEach { (title, hint) ->
                val source = rememberM3OriginClick()
                Card(onClick = { source.invoke { onEntry(title) } }, Modifier.fillMaxWidth().padding(bottom = 8.dp).then(source.modifier), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) { Text(title.take(1), Modifier.padding(horizontal = 12.dp, vertical = 10.dp), fontWeight = FontWeight.SemiBold) }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(title, style = MaterialTheme.typography.titleSmall); Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } }
            Spacer(Modifier.height(14.dp))
        }
    }
}
