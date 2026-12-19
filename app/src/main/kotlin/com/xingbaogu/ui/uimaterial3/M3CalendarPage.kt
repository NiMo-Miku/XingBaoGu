package com.xingbaogu.ui.uimaterial3

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.xingbaogu.BuildConfig
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.core.model.habit.HabitEntry
import com.xingbaogu.ui.format.*
import com.xingbaogu.ui.uimaterial3.DisplayPrefs
import com.xingbaogu.ui.vm.*
import com.xingbaogu.ui.uimaterial3.LocalAppearance
import com.xingbaogu.ui.uimaterial3.M3AppearancePrefs
import java.time.YearMonth
import java.util.Locale

@Composable internal fun CalendarM3(bookId: Long, back: () -> Unit, detail: (LedgerItem) -> Unit, vm: CalendarViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState(); LaunchedEffect(bookId) { vm.bind(bookId); vm.refresh() }; val ym = runCatching { YearMonth.parse(s.month) }.getOrDefault(YearMonth.now()); val days = s.data?.days?.associateBy { it.date }.orEmpty()
    M3Page("日历", onBack = back, actions = { TextButton(onClick = { vm.shiftMonth(-1) }) { Text("‹") }; TextButton(onClick = { vm.shiftMonth(1) }) { Text("›") } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { M3Card { Row(verticalAlignment = Alignment.CenterVertically) { Text(formatMonthZh(s.month), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); TextButton(onClick = vm::refresh) { Text("刷新") } } } }
        if (s.loading && s.data == null) item { M3LoadingSkeleton(2) }; s.error?.let { item { Text(it.message(), color = MaterialTheme.colorScheme.error) } }
        item { CalendarGridM3(ym, days, s.selectedDate, vm::selectDate) }
        s.selectedDate?.let { date -> item { M3SectionTitle(date, trailing = { TextButton(onClick = vm::clearSelection) { Text("收起") } }) }; if (s.dayLoading) item { M3LoadingSkeleton(2) }; items(s.dayItems, key = { "${it.entryId.kind}-${it.entryId.id}" }) { e -> M3LedgerRow(e, showTime = true) { detail(e) } } }
    } }
}
@Composable private fun CalendarGridM3(ym: YearMonth, days: Map<String, com.xingbaogu.core.model.statistics.DailyTotals>, selected: String?, pick: (java.time.LocalDate) -> Unit) {
    M3Card { Row { listOf("一", "二", "三", "四", "五", "六", "日").forEach { Text(it, Modifier.weight(1f)) } }; val offset = ym.atDay(1).dayOfWeek.value - 1
        repeat((offset + ym.lengthOfMonth() + 6) / 7) { row -> Row { repeat(7) { col -> val n = row * 7 + col - offset + 1
            if (n !in 1..ym.lengthOfMonth()) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) else {
                val date = ym.atDay(n)
                val active = selected == date.toString()
                val d = days[date.toString()]
                val colors = MaterialTheme.colorScheme
                Surface(onClick = { pick(date) }, modifier = Modifier.weight(1f).padding(1.dp),
                    shape = MaterialTheme.shapes.medium, color = if (active) colors.primary else colors.surfaceContainerLow) {
                    Column(Modifier.height(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$n", fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                        if (d != null && d.expense > 0) Text("-${calendarMoneyM3(d.expense)}", style = MaterialTheme.typography.bodySmall, color = if (active) colors.onPrimary else M3MoneyColors.expense)
                        if (d != null && d.income > 0) Text("+${calendarMoneyM3(d.income)}", style = MaterialTheme.typography.bodySmall, color = if (active) colors.onPrimary else M3MoneyColors.income)
                    }
                }
            }
        } } }
    }
}
private fun calendarMoneyM3(v: Double) = String.format(Locale.CHINA, "%.0f", kotlin.math.abs(v))
