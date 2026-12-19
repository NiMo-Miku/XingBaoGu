package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.xingbaogu.core.model.asset.FundInfo
import com.xingbaogu.ui.vm.AccountDetailViewModel
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 收益开关立即保存，资料表单仍由页面顶部保存。 */
@Composable
internal fun M3AccountIncomeSection(assetId: Long, vm: AccountDetailViewModel, onChanged: () -> Unit) {
    val state by vm.state.collectAsState()
    val message by vm.messages.collectAsState()
    val enabled = state.asset?.isInterestBearing == true
    var binding by remember(assetId) { mutableStateOf(false) }
    var manual by remember(assetId) { mutableStateOf(false) }
    M3Card {
        ListItem(
            headlineContent = { Text("收益同步", fontWeight = FontWeight.SemiBold) },
            supportingContent = { Text("自动记录货币基金收益 · 开关即时生效") },
            trailingContent = {
                Switch(enabled, { vm.setIncomeEnabled(it, onChanged) }, enabled = !state.working)
            },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth(),
        )
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        ListItem(
            headlineContent = { Text(state.fundName?.ifBlank { state.fundCode.orEmpty() } ?: "尚未绑定基金") },
            supportingContent = { Text(state.fundCode?.let { "基金代码 $it" } ?: "按基金名称或 6 位代码查找") },
            leadingContent = { Icon(Icons.Outlined.AccountBalance, contentDescription = null) },
            trailingContent = { Text(if (state.fundCode == null) "绑定" else "更换", color = MaterialTheme.colorScheme.primary) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth().clickable(enabled = !state.working) {
                vm.consumeMessage()
                vm.searchFunds("")
                binding = true
            },
        )
        if (enabled) {
            val recent = state.interest.maxByOrNull { it.date }
            Text("近 30 日累计收益", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            M3AmountText("+${money(state.interest.sumOf { it.interest })}", income = true,
                modifier = Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineMedium)
            if (recent != null) {
                Text("最近收益日 ${recent.date} · 万份收益 ${String.format(Locale.CHINA, "%.4f", recent.tenThousandYield)}",
                    Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("暂无收益记录，绑定基金后可同步或补录。", Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                M3ActionButton("立即同步", { vm.sync(onChanged) }, Modifier.weight(1f),
                    enabled = !state.working && state.fundCode != null)
                M3ActionButton("补录收益", { vm.consumeMessage(); manual = true }, Modifier.weight(1f),
                    enabled = !state.working, outlined = true)
            }
            if (state.working) M3LoadingDots(Modifier.padding(top = 8.dp))
            if (state.lastSyncTime > 0L) {
                val last = Instant.ofEpochMilli(state.lastSyncTime).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))
                Text("最近检查 $last${state.lastSyncDate?.let { " · 已补齐至 $it" }.orEmpty()}",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("收益发布后自动补算；按收益所属日计算，新账单记在次日 00:00。系统后台限制时，下次打开应用继续补算。",
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("开启后自动计入此账户，需同时允许联网和行情同步。", Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (binding) M3FundBindingSheet(vm, onChanged) { binding = false; vm.clearFundSearch() }
    if (manual) {
        var date by remember(assetId) { mutableStateOf(LocalDate.now().minusDays(1).toString()) }
        var value by remember(assetId) { mutableStateOf("") }
        val parsedDate = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
        val existing = state.interest.firstOrNull { it.date == date.trim() }
        val parsedYield = value.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..5.0 }
        val valid = parsedDate?.isBefore(LocalDate.now()) == true && parsedYield != null
        AlertDialog(
            onDismissRequest = { if (!state.working) manual = false },
            title = { Text("补录万份收益") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    M3FormField(date, { date = it }, "收益所属日（yyyy-MM-dd）")
                    M3FormField(value, { value = it }, "万份收益（0～5）",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Text(parsedDate?.let { "新账单入账时间：${it.plusDays(1)} 00:00" } ?: "请选择早于今天的收益日期。",
                        style = MaterialTheme.typography.bodySmall)
                    existing?.let {
                        Text("该日已有收益 ${money(it.interest)}，万份收益 ${it.tenThousandYield}；无需重复补录。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
            confirmButton = {
                TextButton(enabled = valid && !state.working, onClick = {
                    vm.recordManual(date.trim(), parsedYield!!) { manual = false; onChanged() }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(enabled = !state.working, onClick = { manual = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun M3FundBindingSheet(vm: AccountDetailViewModel, onChanged: () -> Unit, onDismiss: () -> Unit) {
    val search by vm.fundSearch.collectAsState()
    val state by vm.state.collectAsState()
    val message by vm.messages.collectAsState()
    // 点击结果即绑定；手输完整 6 位代码时由键盘的搜索动作触发。
    val typedCode = search.query.trim().takeIf { it.matches(Regex("[0-9]{6}")) }
    fun bind(code: String, name: String) {
        if (!state.working) vm.bindFund(code, name, onDone = onDismiss, onSynced = onChanged)
    }
    ModalBottomSheet(onDismissRequest = { if (!state.working) onDismiss() }) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Text("绑定货币基金", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = search.query,
                onValueChange = { vm.searchFunds(it) },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                label = { Text("基金名称或 6 位代码") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (search.query.isNotEmpty()) IconButton(onClick = { vm.searchFunds("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "清空搜索")
                    }
                },
                singleLine = true, enabled = !state.working, shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { typedCode?.let { bind(it, "") } }),
            )
            Text(if (search.query.isBlank()) "常用货币基金" else "搜索结果", Modifier.padding(top = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (search.query.isNotBlank() && !search.loading && search.error == null)
                Text("点击结果即完成绑定", Modifier.padding(bottom = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (search.loading) M3LoadingDots(Modifier.padding(8.dp))
            search.error?.let { Text(it, Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(search.results, key = { it.fundCode }) { fund ->
                    ListItem(
                        headlineContent = { Text(fund.fundName) },
                        supportingContent = { Text(fund.fundCode) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.clickable(enabled = !state.working) { bind(fund.fundCode, fund.fundName) },
                    )
                }
                if (!search.loading && search.results.isEmpty() && search.error == null) item {
                    Text("未找到货币基金，试试完整名称或基金代码。", Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.working) M3ActionButton("正在绑定…", {}, Modifier.fillMaxWidth().padding(top = 16.dp), enabled = false)
            message?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
