package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.filled.KeyboardDoubleArrowRight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private val WheelItemHeight = 40.dp
private const val WheelVisibleCount = 5
private val CalendarCellHeight = 44.dp

/**
 * 日期时间选择：上半是月历（可切月/年，点日期），下半是「时 / 分」滚轮。
 * 前身 M3WheelTimePicker 的五列滚轮已改为「日历选日期 + 滚轮选时间」。
 *
 * @param initialMillis 初始时间（epoch 毫秒）
 * @param onConfirm 点「确定」时回调新的 epoch 毫秒
 * @param onDismiss 点「取消」或点对话框外部时回调
 */
@Composable
fun M3DateTimePicker(initialMillis: Long, onConfirm: (Long) -> Unit, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val start = remember(initialMillis, zone) { Instant.ofEpochMilli(initialMillis).atZone(zone) }
    val today = LocalDate.now(zone)
    var date by remember(start) { mutableStateOf(start.toLocalDate()) }
    var month by remember(start) { mutableStateOf(YearMonth.from(start)) }
    var hour by remember(start) { mutableIntStateOf(start.hour) }
    var minute by remember(start) { mutableIntStateOf(start.minute) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val rowHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        maxOf(WheelItemHeight, type.titleMedium.lineHeight.toDp() + 8.dp)
    }
    fun select(next: LocalDate) {
        date = next
        month = YearMonth.from(next)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp).widthIn(max = 420.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerLow,
        ) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Column(Modifier.fillMaxWidth().background(colors.primaryContainer).padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Text("账单时间", style = type.labelLarge, color = colors.onPrimaryContainer)
                        Text(String.format(java.util.Locale.CHINA, "%d年%d月%d日  %02d:%02d",
                            date.year, date.monthValue, date.dayOfMonth, hour, minute),
                            style = type.titleLarge, color = colors.onPrimaryContainer)
                    }
                    Column(Modifier.padding(horizontal = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ month = month.minusYears(1) }) { Icon(Icons.Filled.KeyboardDoubleArrowLeft, "上一年") }
                            IconButton({ month = month.minusMonths(1) }) { Icon(Icons.Filled.ChevronLeft, "上个月") }
                            Text("${month.year}年${month.monthValue}月", Modifier.weight(1f), textAlign = TextAlign.Center, style = type.titleSmall)
                            IconButton({ month = month.plusMonths(1) }) { Icon(Icons.Filled.ChevronRight, "下个月") }
                            IconButton({ month = month.plusYears(1) }) { Icon(Icons.Filled.KeyboardDoubleArrowRight, "下一年") }
                        }
                        DateMonthGrid(month, date, today, ::select)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("时间", Modifier.weight(1f).padding(start = 10.dp), style = type.titleSmall)
                            TextButton({ select(today.minusDays(1)) }) { Text("昨天") }
                            TextButton({ select(today) }) { Text("今天") }
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                            Box(Modifier.align(Alignment.Center).fillMaxWidth().height(rowHeight)
                                .background(colors.secondaryContainer, MaterialTheme.shapes.medium))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                WheelColumn(24, hour, { it.toString().padStart(2, '0') }, { hour = it }, Modifier.weight(1f), rowHeight, 3)
                                Text(":", style = type.titleMedium, color = colors.onSecondaryContainer)
                                WheelColumn(60, minute, { it.toString().padStart(2, '0') }, { minute = it }, Modifier.weight(1f), rowHeight, 3)
                            }
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(top = 10.dp), color = colors.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onDismiss) { Text("取消") }
                    M3ActionButton("确定", { onConfirm(date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()) })
                }
            }
        }
    }
}

/** 浏览月份不修改已选日期；固定六周，月末或闰年翻页不会误改日期。 */
@Composable
private fun DateMonthGrid(month: YearMonth, selected: LocalDate, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val offset = month.atDay(1).dayOfWeek.value - 1
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        "一二三四五六日".forEachIndexed { i, day ->
            Text(day.toString(), Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium, color = if (i >= 5) colors.primary else colors.onSurfaceVariant)
        }
    }
    repeat(6) { week ->
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { column ->
                val n = week * 7 + column - offset + 1
                val cell = Modifier.weight(1f).heightIn(min = CalendarCellHeight)
                if (!month.isValidDay(n)) Spacer(cell) else {
                    val date = month.atDay(n)
                    val chosen = date == selected
                    val now = date == today
                    Box(cell.clip(CircleShape).selectable(chosen) { onDay(date) }.semantics {
                        contentDescription = "${date.year}年${date.monthValue}月${n}日" + if (now) "，今天" else ""
                    }, contentAlignment = Alignment.Center) {
                        val disc = when {
                            chosen -> Modifier.background(colors.primary, CircleShape)
                            now -> Modifier.border(1.dp, colors.primary, CircleShape)
                            else -> Modifier
                        }
                        Box(Modifier.size(38.dp).then(disc), contentAlignment = Alignment.Center) {
                            Text(n.toString(), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                color = when { chosen -> colors.onPrimary; now -> colors.primary; else -> colors.onSurface })
                        }
                    }
                }
            }
        }
    }
}

/** 找到当前视口正中间那一项的 index；还没完成首次布局时返回 null（不能用 0 冒充，否则会误改值）。 */
private fun centeredIndex(state: LazyListState): Int? {
    val info = state.layoutInfo
    if (info.visibleItemsInfo.isEmpty()) return null
    val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - mid) }?.index
}

@Composable
private fun WheelColumn(
    count: Int,
    selected: Int,
    label: (Int) -> String,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = WheelItemHeight,
    visibleCount: Int = WheelVisibleCount,
) {
    val state = remember(count) { LazyListState(selected.coerceIn(0, (count - 1).coerceAtLeast(0))) }
    val fling = rememberSnapFlingBehavior(state)
    val scope = rememberCoroutineScope()
    val motion = LocalAppearance.current.motion
    val latest by rememberUpdatedState(onSelected)
    val center: Int? by remember(state) { derivedStateOf { centeredIndex(state) } }

    LaunchedEffect(state, count) {
        snapshotFlow { center }.distinctUntilChanged().collect { index ->
            if (index == null) return@collect
            if (index in 0 until count) latest(index)
        }
    }

    val zoneHeight = itemHeight * ((visibleCount - 1) / 2)
    Box(modifier.height(itemHeight * visibleCount)) {
        LazyColumn(
            state = state,
            flingBehavior = fling,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = zoneHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(count, key = { it }) { index ->
                Box(Modifier.fillMaxWidth().height(itemHeight).selectable(index == center) {
                    scope.launch { if (motion) state.animateScrollToItem(index) else state.scrollToItem(index) }
                }.semantics { contentDescription = "$index" + if (count == 24) "时" else "分" }, contentAlignment = Alignment.Center) {
                    Text(
                        label(index),
                        maxLines = 1,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (index == center) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (index == center) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f),
                    )
                }
            }
        }
    }
}
