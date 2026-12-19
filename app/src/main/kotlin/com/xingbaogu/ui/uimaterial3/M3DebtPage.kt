package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.DebtDetail
import com.xingbaogu.core.model.DebtKind
import com.xingbaogu.ui.format.formatDate
import com.xingbaogu.ui.vm.DebtViewModel
import com.xingbaogu.ui.vm.LedgerSessionViewModel
import java.time.ZoneId

/**
 * 借贷页：应收/应付汇总、未结清与已结清的借贷记录。
 * 「新增」打开记一笔的债务页签（锁定为该页签）；记还款会在关联账户上生成不计收支的账单，
 * 余额联动由领域用例在同一事务里完成。
 */
@Composable
internal fun M3DebtPage(
    back: () -> Unit,
    session: LedgerSessionViewModel.Session,
    onChanged: () -> Unit = {},
    onAdd: () -> Unit = {},
    vm: DebtViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsState()
    val message by vm.messages.collectAsState(initial = null)
    val snack = remember { SnackbarHostState() }
    var openDetail by remember { mutableStateOf<DebtDetail?>(null) }
    val bookId = session.activeBookId ?: 0L
    val assets = session.assets.filter { it.bookId == bookId && it.name != "无账户" }
    LaunchedEffect(bookId) { vm.bind(bookId) }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); if (it.startsWith("已")) onChanged() } }

    M3Page("借贷", "应收应付与还款记录", onBack = back, bottomBar = { SnackbarHost(snack) },
        fab = { M3MorphFab(onClick = onAdd, expanded = true, label = "新增") }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "debt-summary") {
                M3Hero {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        AccountMetric("应付", state.payable, Modifier.weight(1f))
                        AccountMetric("应收", state.receivable, Modifier.weight(1f))
                    }
                }
            }
            if (state.loading) item(key = "debt-loading") { M3LoadingSkeleton(3) }
            val open = state.open(DebtKind.LEND) + state.open(DebtKind.BORROW)
            if (!state.loading && open.isEmpty()) item(key = "debt-empty") {
                M3ListCard("暂无未结清的借贷", "点右下角「新增」记一笔借出或借入，还款时在这里登记。")
            }
            items(open, key = { "debt-${it.debt.id}" }, contentType = { "debt-row" }) { row -> DebtRow(row, onClick = { openDetail = row }) }
            val settled = state.settled()
            if (settled.isNotEmpty()) item(key = "debt-settled-title") {
                M3SectionTitle("已结清", trailing = { Text("${settled.size} 笔", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) })
            }
            items(settled, key = { "debt-${it.debt.id}" }, contentType = { "debt-row" }) { row -> DebtRow(row, onClick = { openDetail = row }) }
        }
    }
    // 详情跟随最新数据：记还款后未还金额与还款记录即时刷新。
    openDetail?.let { picked -> state.items.firstOrNull { it.debt.id == picked.debt.id }?.let { detail ->
        DebtDetailDialog(detail, assets, state.working, { openDetail = null },
            onRepay = { amount, time, assetId -> vm.repay(detail.debt.id, amount, time, assetId, null) {} },
            onDelete = { vm.delete(detail.debt.id) { openDetail = null } })
    } }
}

@Composable
private fun DebtRow(item: DebtDetail, onClick: () -> Unit) {
    val debt = item.debt
    val lend = debt.kind == DebtKind.LEND
    val due = debt.dueTime
    val overdue = due != null && !debt.settled && due < System.currentTimeMillis()
    val color = when {
        debt.settled -> MaterialTheme.colorScheme.onSurfaceVariant
        overdue -> MaterialTheme.colorScheme.error
        lend -> M3MoneyColors.income
        else -> M3MoneyColors.expense
    }
    M3FlowTile(onClick = onClick,
        leading = {
            androidx.compose.foundation.layout.Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Text(if (lend) "借出" else "借入", style = MaterialTheme.typography.labelLarge, color = color, fontWeight = FontWeight.Bold)
            }
        },
        title = {
            Text(debt.counterparty, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1)
            val dueText = due?.let { " · 还款日 ${formatDate(it)}" }.orEmpty()
            Text(
                (if (debt.settled) "已结清" else "未还 ${money(debt.remaining)}") + dueText + " · ${item.assetName}",
                style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1,
            )
        },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(money(debt.amount), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = color)
                if (!debt.settled && debt.repaid > 0.0) Text("已还 ${money(debt.repaid)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        })
}

@Composable
private fun DebtDateLine(label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.primary)
    }
}

/** 借贷详情：本金、还款记录，可继续记还款或删除整笔借贷。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DebtDetailDialog(
    item: DebtDetail,
    assets: List<Asset>,
    working: Boolean,
    dismiss: () -> Unit,
    onRepay: (Double, Long, Long) -> Unit,
    onDelete: () -> Unit,
) {
    val debt = item.debt
    val lend = debt.kind == DebtKind.LEND
    val due = debt.dueTime
    var repay by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var amount by remember(debt.repaid) { mutableStateOf(String.format(java.util.Locale.CHINA, "%.2f", debt.remaining)) }
    var time by remember { mutableStateOf(System.currentTimeMillis()) }
    var assetId by remember(assets) { mutableStateOf(assets.firstOrNull { it.id == debt.assetId }?.id ?: assets.firstOrNull()?.id ?: 0L) }
    val parsed = amount.toDoubleOrNull()?.takeIf { it > 0.0 && it <= debt.remaining + 1e-9 }
    if (confirmDelete) {
        AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("删除这笔借贷？") },
            text = { Text("本金账单和 ${item.repayments.size} 笔还款账单会一起删除，关联账户的余额将回滚。") },
            confirmButton = { Button(onClick = { confirmDelete = false; onDelete() }) { Text("确认删除") } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("取消") } })
        return
    }
    AlertDialog(onDismissRequest = { if (!working) dismiss() }, title = { Text("${if (lend) "借出给" else "向"}${debt.counterparty}") }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            Text("本金 ${money(debt.amount)} · ${if (debt.settled) "已结清" else "未还 ${money(debt.remaining)}"}", style = MaterialTheme.typography.titleMedium)
            Text("借款日 ${formatDate(debt.time)}" + (due?.let { " · 还款日 ${formatDate(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("关联账户 ${item.assetName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            debt.note?.takeIf(String::isNotBlank)?.let { Text(it, Modifier.padding(top = 4.dp)) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            M3SectionTitle("还款记录", trailing = { Text("${item.repayments.size} 笔", style = MaterialTheme.typography.labelMedium) })
            if (item.repayments.isEmpty()) Text("还没有还款", color = MaterialTheme.colorScheme.onSurfaceVariant)
            item.repayments.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("${formatDate(r.time)}${r.note?.let { n -> " · $n" }.orEmpty()}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text((if (lend) "+" else "−") + money(r.amount), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                }
            }
            if (!debt.settled) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                if (repay) {
                    M3FormField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "本次还款", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                    DebtDateLine("还款日期", formatDate(time)) { pickTime = true }
                    FlowRow { assets.forEach { FilterChip(assetId == it.id, { assetId = it.id }, label = { Text(it.name) }) } }
                } else Button(onClick = { repay = true }, enabled = !working) { Text("记一笔还款") }
            }
        }
    }, confirmButton = {
        if (repay) Button(onClick = { parsed?.let { onRepay(it, time, assetId) } }, enabled = !working && parsed != null && assetId > 0L) { Text("确认还款") }
        else TextButton(onClick = { confirmDelete = true }, enabled = !working) { Text("删除") }
    }, dismissButton = { TextButton({ if (!working) dismiss() }, enabled = !working) { Text("关闭") } })
    if (pickTime) M3DateTimePicker(initialMillis = time, onConfirm = { time = it; pickTime = false }, onDismiss = { pickTime = false })
}
