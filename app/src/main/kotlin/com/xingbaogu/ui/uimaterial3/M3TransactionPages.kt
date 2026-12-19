package com.xingbaogu.ui.uimaterial3

import com.xingbaogu.ui.uimaterial3.M3DetailLine as Line

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.DebtKind
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.domain.usecase.bill.DefaultIncomeCategories
import com.xingbaogu.ui.vm.BillDetailViewModel
import com.xingbaogu.ui.vm.BillEditViewModel
import com.xingbaogu.ui.vm.BillEditViewModel.EntryTab
import com.xingbaogu.ui.vm.LedgerSessionViewModel
import com.xingbaogu.ui.vm.ReimburseViewModel
import kotlinx.coroutines.flow.collect
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.xingbaogu.ui.format.formatDateTime

private val shortDateFmt = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.CHINA)
private fun shortDate(v: Long) = Instant.ofEpochMilli(v).atZone(ZoneId.systemDefault()).toLocalDateTime().format(shortDateFmt)
private val EntryChipRowHeight = 44.dp
private val Operators = setOf("÷", "×", "−", "+")
private val AmountKeys = listOf(
    listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"),
    listOf("1", "2", "3", "−"), listOf("0", ".", "⌫", "+"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun M3BillEditor(vm: BillEditViewModel, state: BillEditViewModel.UiState, session: LedgerSessionViewModel.Session, onCategoryCreated: () -> Unit, onBack: () -> Unit, onRepeat: (Boolean) -> Unit, canSubmit: () -> Boolean) {
    val editing = state.original != null || state.originalTransfer != null
    var addParent by remember { mutableStateOf<ParentCategory?>(null) }
    var dateDialog by remember { mutableStateOf(false) }
    var dueDialog by remember { mutableStateOf(false) }
    var addTag by remember { mutableStateOf(false) }
    var addCategory by remember { mutableStateOf(false) }
    var picker by remember(state.bookId, state.tab) { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(enabled = picker != null) { picker = null }
    fun togglePicker(slot: String) { picker = if (picker == slot) null else slot }
    var termDialog by remember { mutableStateOf(false) }
    val credit = state.expenseOptions && (state.paymentParts.keys + listOfNotNull(state.assetId)).any { session.asset(it)?.type == AssetType.CREDIT_ACCOUNT }
    LaunchedEffect(state.original?.id, credit) {
        if (credit && state.original != null && state.installments == null) {
            val suffix = Regex("【信贷分期：([0-9]+)期】$").find(state.remark)
            suffix?.groupValues?.get(1)?.toIntOrNull()?.let {
                vm.setInstallments(it)
                vm.setRemark(state.remark.removeSuffix(suffix.value).removeSuffix("\n"))
            }
        }
        if (!credit && state.installments != null) vm.setInstallments(null)
    }
    val term = state.installments
    val ready = !state.saving && !state.done
    val categoryReady = ready
    val haptics = LocalHapticFeedback.current
    val motion = LocalAppearance.current.motion
    val spacing = LocalAppearance.current.density
    val amountScale by animateFloatAsState(if (state.amountText.isNotBlank()) 1f else .96f, if (motion) spring(dampingRatio = .48f, stiffness = 360f) else androidx.compose.animation.core.snap(), label = "amount-emphasis")
    val none = session.assets.firstOrNull { it.bookId == state.bookId && it.name == "无账户" }
    fun submit(again: Boolean) {
        if (!canSubmit()) return
        if (credit && term == null) { termDialog = true; return }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onRepeat(again)
        vm.save(none?.id, credit)
    }
    M3Page(if (state.original != null || state.originalTransfer != null) "编辑流水" else "记一笔", session.activeBook?.name) { pad ->
        Column(Modifier.fillMaxSize().padding(pad), verticalArrangement = Arrangement.spacedBy(0.dp)) {
          // 先为底部键盘和保存栏预留高度，分类仅使用金额下方剩余的空间。
          Column(Modifier.weight(.42f).fillMaxWidth().padding(horizontal = 12.dp * spacing), verticalArrangement = Arrangement.spacedBy(4.dp * spacing)) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // 编辑既有流水或从借贷页进入时只保留当前页签：占满整行、保持选中配色、不可切换。
                    val tabs = if (state.singleTab) listOf(state.tab) else EntryTab.entries
                    tabs.forEachIndexed { i, tab ->
                        val selected = state.tab == tab
                        val shape = when {
                            tabs.size == 1 -> RoundedCornerShape(24.dp)
                            i == 0 -> RoundedCornerShape(24.dp, 12.dp, 12.dp, 24.dp)
                            i == tabs.lastIndex -> RoundedCornerShape(12.dp, 24.dp, 24.dp, 12.dp)
                            else -> RoundedCornerShape(14.dp)
                        }
                        val fill by androidx.compose.animation.animateColorAsState(
                            if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            if (motion) androidx.compose.animation.core.tween(200) else androidx.compose.animation.core.snap(), label = "entry-tab")
                        Surface(Modifier.weight(1f).clip(shape).clickable(enabled = ready && tabs.size > 1 && !selected) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.setTab(tab) }, shape = shape, color = fill) {
                            Text(tab.label, Modifier.padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Surface(shape = RoundedCornerShape(topStart = 36.dp, topEnd = 24.dp, bottomEnd = 36.dp, bottomStart = 24.dp), color = MaterialTheme.colorScheme.primaryContainer, tonalElevation = 2.dp) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 96.dp)
                        .pointerInput(ready) { if (ready) detectTapGestures(onLongPress = { vm.clearAmount() }) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    val expr = state.amountText.any { it in "+-*/×÷−" }
                    val amount = if (expr) vm.evaluate()?.let { String.format(Locale.CHINA, "%.2f", it) } ?: "—"
                        else state.amountText.ifBlank { "0.00" }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("￥", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                        Box(Modifier.weight(1f).heightIn(min = 56.dp).horizontalScroll(rememberScrollState(), reverseScrolling = true), contentAlignment = Alignment.CenterStart) {
                            val number: @Composable (String) -> Unit = { value ->
                                Text(value, Modifier.scale(amountScale), style = MaterialTheme.typography.displaySmall, maxLines = 1)
                            }
                            if (motion) AnimatedContent(amount, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "amount") { number(it) }
                            else number(amount)
                        }
                        IconButton({ vm.clearAmount() }, enabled = ready, modifier = Modifier.size(36.dp).holdRepeat(ready) { vm.clearAmount() }) {
                            Text("×", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = if (ready) .7f else .3f))
                        }
                    }
                    if (expr) Text(
                        state.amountText,
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), reverseScrolling = true),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                    // 仅提示，不阻止保存；信用账户按可用额度判断。债务页签不提示。
                    val total = (if (expr) vm.evaluate() else state.amountText.toDoubleOrNull())?.takeIf { it > 0.0 }
                    val parts = if (state.paymentParts.isNotEmpty()) state.paymentParts.toList() else listOfNotNull(state.assetId?.let { it to (total ?: 0.0) })
                    if (state.expenseOptions && total != null) {
                        parts.firstOrNull { (id, share) ->
                            val asset = session.asset(id) ?: return@firstOrNull false
                            asset.name != "无账户" && (asset.balance + (asset.creditLimit ?: 0.0)) < (if (state.paymentParts.isNotEmpty()) share else total)
                        }?.let { (id, _) ->
                            val asset = session.asset(id)
                            if (asset != null) Text(
                                "余额不足（${asset.name} 余额 ${money(asset.balance, signed = true, explicitPositive = true)}）",
                                Modifier.fillMaxWidth().padding(top = 2.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                when (state.tab) {
                EntryTab.TRANSFER -> {
                    val colors = MaterialTheme.colorScheme
                    val dark = m3IsDarkTheme()
                    val outgoing = if (dark) Color(0xFFE6B38F) else Color(0xFF995325)
                    val incoming = if (dark) Color(0xFF9FBFF7) else Color(0xFF315C97)
                    val base = colors.surfaceContainerLow
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("转出" to state.assetId, "转入" to state.toAssetId).forEach { (title, id) ->
                            val account = id?.let(session::asset)
                            val accent = if (title == "转出") outgoing else incoming
                            Surface(onClick = { picker = title }, enabled = ready, modifier = Modifier.weight(1f),
                                shape = MaterialTheme.shapes.large,
                                color = androidx.compose.ui.graphics.lerp(base, accent, if (dark) .13f else .10f),
                                contentColor = colors.onSurface) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(if (title == "转出") "↗  转出账户" else "↙  转入账户", style = MaterialTheme.typography.labelLarge, color = accent)
                                    M3ProfileIcon(account?.iconUrl.orEmpty(), account?.name.orEmpty(), 44.dp)
                                    Text(account?.name ?: "选择账户", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                     account?.let { Text("余额 ${money(it.balance, signed = true)}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
                                }
                            }
                        }
                    }
                }
                // 债务页签：方向与对方；账户、还款日、备注在下方胶囊行。
                EntryTab.DEBT -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val lend = state.debtKind == DebtKind.LEND
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(state.debtKind == DebtKind.LEND, { vm.setDebtKind(DebtKind.LEND) }, label = { Text("借出 · 应收") }, enabled = ready)
                        FilterChip(state.debtKind == DebtKind.BORROW, { vm.setDebtKind(DebtKind.BORROW) }, label = { Text("借入 · 应付") }, enabled = ready)
                    }
                    Text("借出的钱从账户出去算应收；借入的钱进账户算应付。不计入收支统计。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    M3FormField(state.counterparty, vm::setCounterparty, if (lend) "借给谁" else "向谁借")
                }
                else -> EntryCategoryGrid(state, session, vm, { addCategory = true }, { addParent = it }, categoryReady)
                }
            }
          }
          Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                (state.error ?: state.habitHint)?.let { Text(it, color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, maxLines = 1) }
                // 固定 44.dp 行高：备注胶囊在原行内原位展开（右侧胶囊被挤开），标签面板在行上方浮出，都不改行高。
                Box(Modifier.fillMaxWidth().height(EntryChipRowHeight), contentAlignment = Alignment.CenterStart) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val debt = state.tab == EntryTab.DEBT
                        if (state.tab == EntryTab.TRANSFER) {
                            EntryPill("手续费 ￥${state.feeText.ifBlank { "0" }}", selected = picker == "手续费", onClick = { togglePicker("手续费") })
                        } else {
                            // 债务必须落到真实账户：未选或仍是「无账户」时都提示选择。
                            val account = state.assetId?.takeIf { !debt || it != none?.id }?.let(session::assetName)
                            EntryPill(if (state.paymentParts.isNotEmpty()) "组合支付 · ${state.paymentParts.size} 个账户" else account ?: (if (debt) null else none?.name) ?: "选择账户", enabled = ready, onClick = { togglePicker("账户") })
                        }
                        if (debt) {
                            EntryPill(state.dueTime?.let { "还款日 ${shortDate(it)}" } ?: "还款日", selected = state.dueTime != null, onClick = { dueDialog = true })
                            if (state.dueTime != null) EntryPill("清除还款日", onClick = { vm.setDueTime(null) })
                        }
                        if (credit) EntryPill(term?.let { "$it 期" } ?: "必选分期", onClick = { termDialog = true })
                        EntryPill(shortDate(state.time), onClick = { dateDialog = true })
                        EntryRemarkSearch(expanded = picker == "备注", state = state, session = session, vm = vm, onOpen = { picker = "备注" }, onClose = { if (picker == "备注") picker = null })
                        if (state.expenseOptions) EntryPill(if (state.reimbursable) "可报销 ✓" else "报销", selected = state.reimbursable, onClick = { vm.setReimbursable(!state.reimbursable) })
                        // 债务没有标签（DebtDraft 不收），不显示标签胶囊。
                        if (!debt) EntryPill(session.tags.filter { it.id in state.tagIds }.joinToString("，") { it.name }.ifEmpty { "标签" }, selected = picker == "标签", onClick = { togglePicker("标签") })
                    }
                    if (picker == "标签") {
                        val gap = with(androidx.compose.ui.platform.LocalDensity.current) { (EntryChipRowHeight + 4.dp).roundToPx() }
                        val panelWidth = LocalConfiguration.current.screenWidthDp.dp * .8f
                        Popup(
                            alignment = Alignment.BottomCenter,
                            offset = IntOffset(0, -gap),
                            onDismissRequest = { picker = null },
                            properties = PopupProperties(focusable = true, usePlatformDefaultWidth = false),
                        ) {
                            // 向上展开的 80% 屏宽胶囊式面板：大圆角 + 阴影，底部锚定从下往上展开（motion 关闭时直接出现）。
                            val panel: @Composable () -> Unit = {
                                Surface(
                                    shape = RoundedCornerShape(28.dp),
                                    tonalElevation = 4.dp,
                                    shadowElevation = 12.dp,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.width(panelWidth),
                                ) {
                                    FlowRow(
                                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        session.tags.forEach { tag -> TagPill(tag.name, selected = tag.id in state.tagIds, onClick = { vm.toggleTag(tag.id) }) }
                                        TagPill("+", onClick = { addTag = true })
                                    }
                                }
                            }
                            if (motion) {
                                val transition = remember { MutableTransitionState(false).apply { targetState = true } }
                                Column {
                                    AnimatedVisibility(
                                        visibleState = transition,
                                        enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                                        exit = fadeOut(),
                                    ) { panel() }
                                }
                            } else panel()
                        }
                    }
                }
                val keyColors = MaterialTheme.colorScheme
                AmountKeys.forEach { keys ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) { keys.forEach { k ->
                        val operator = k in Operators
                        val shape = if (operator) MaterialTheme.shapes.large else MaterialTheme.shapes.medium
                        val enabled = ready && state.paymentParts.isEmpty() && (picker != "手续费" || !operator)
                        val act: () -> Unit = {
                            if (picker == "手续费") {
                                val current = state.feeText
                                val next = when (k) {
                                    "⌫" -> current.dropLast(1).ifBlank { "0" }
                                    "." -> current + k
                                    else -> (if (current == "0") "" else current) + k
                                }
                                if (next.matches(Regex("[0-9]{1,12}([.][0-9]{0,2})?"))) vm.setFeeText(next)
                            } else if (k == "⌫") vm.backspace() else vm.appendAmount(if (k == "−") "-" else k)
                        }
                        val key = Modifier.weight(1f).padding(vertical = 2.dp).height(48.dp)
                        if (k == "⌫") {
                            var pressed by remember { mutableStateOf(false) }
                            Surface(shape = shape,
                                color = if (pressed) keyColors.secondary else keyColors.secondaryContainer,
                                contentColor = if (pressed) keyColors.onSecondary else keyColors.onSecondaryContainer,
                                modifier = key.semantics {
                                    contentDescription = "退格"
                                    if (enabled) onClick { act(); true } else disabled()
                                }.holdRepeat(enabled, onPressChange = { down ->
                                    pressed = down
                                    if (down) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }) { act() }) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(k, style = MaterialTheme.typography.titleLarge, modifier = Modifier.scale(if (pressed) .90f else 1f))
                                }
                            }
                        } else {
                            Surface(
                                onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); act() },
                                modifier = key, enabled = enabled, shape = shape,
                                color = if (operator) keyColors.primaryContainer else keyColors.surface,
                                contentColor = (if (operator) keyColors.onPrimaryContainer else keyColors.onSurface)
                                    .copy(alpha = if (enabled) 1f else .38f),
                            ) {
                                Box(contentAlignment = Alignment.Center) { Text(k, style = MaterialTheme.typography.titleLarge) }
                            }
                        }
                    } } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onBack, enabled = !state.saving) { Text("取消") }
                    if (!editing) OutlinedButton({ submit(true) }, Modifier.weight(1f).height(52.dp), enabled = ready, contentPadding = PaddingValues(2.dp)) { Text("保存并再记") }
                    Button({ submit(false) }, Modifier.weight(1f).height(52.dp), enabled = ready, contentPadding = PaddingValues(2.dp)) { Text(if (state.saving) "保存中…" else "保存") }
                }
            }
          }
        }
    }
    if (picker in listOf("账户", "转出", "转入")) EntryAssetSheet(picker.orEmpty(), state, session, vm) { picker = null }
    if (addTag) EntryDialog("新增标签", "标签名", dismiss = { addTag = false }) { vm.addTag(it); addTag = false }
    if (addCategory) EntryDialog("新增一级分类", "分类名", dismiss = { addCategory = false }) { vm.addParent(it, onCategoryCreated); addCategory = false }
    if (termDialog && credit) {
        var input by remember { mutableStateOf(term?.toString().orEmpty()) }
        val count = input.toIntOrNull()?.takeIf { it > 0 }
        AlertDialog(onDismissRequest = { termDialog = false }, title = { Text("选择分期期数") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("一次付清选 1 期。期数会写入备注，不会自动拆账。")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 3, 6, 12, 24).forEach { n -> FilterChip(count == n, { input = n.toString() }, label = { Text("$n 期") }) }
                }
                M3FormField(input, { input = it.filter(Char::isDigit) }, "期数", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        }, confirmButton = { TextButton({ vm.setInstallments(count); termDialog = false }, enabled = count != null) { Text("确定") } })
    }
    addParent?.let { p -> EntryDialog("新增「${p.name}」二级分类", "分类名称", dismiss = { addParent = null }) { vm.addChild(p, it, onCategoryCreated); addParent = null } }
    if (dateDialog) BillDateDialog(state.time, { dateDialog = false }) { vm.setTime(it); dateDialog = false }
    if (dueDialog) BillDateDialog(state.dueTime ?: state.time, { dueDialog = false }) { vm.setDueTime(it); dueDialog = false }
}

@Composable
fun M3BillDetail(vm: BillDetailViewModel, state: BillDetailViewModel.UiState, session: LedgerSessionViewModel.Session, onBack: () -> Unit, onEdit: (Long) -> Unit, onChanged: () -> Unit, onOpenBill: (Long) -> Unit) {
    val reimburse: ReimburseViewModel = hiltViewModel(); val rs by reimburse.state.collectAsState(); val rm by reimburse.messages.collectAsState()
    val snack = remember { SnackbarHostState() }
    var target by remember { mutableStateOf<LedgerItem.Bill?>(null) }; var refundTarget by remember { mutableStateOf<LedgerItem.Bill?>(null) }; var assetPick by remember { mutableStateOf<LedgerItem.Bill?>(null) }; var remarkEdit by remember { mutableStateOf<LedgerItem.Bill?>(null) }; var timeEdit by remember { mutableStateOf<LedgerItem.Bill?>(null) }; var deleting by remember { mutableStateOf(false) }
    val bill = state.item as? LedgerItem.Bill
    LaunchedEffect(bill?.bill?.bookId) { bill?.let { reimburse.bind(it.bill.bookId) } }
    LaunchedEffect(rm) { rm?.let { snack.showSnackbar(it); reimburse.consumeMessage() } }
    LaunchedEffect(vm) { vm.messages.collect { if (it == "已更新") onChanged() } }
    M3Page("账单详情", state.item?.let { if (state.kind == LedgerEntryKind.TRANSFER) "转账 · ${formatDateTime(it.time)}" else "流水 · ${formatDateTime(it.time)}" }, onBack = onBack, bottomBar = { SnackbarHost(snack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                state.loading -> M3Card { Text("正在读取…"); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.notFound || state.item == null -> M3Card { Text("账单不存在或已删除", color = MaterialTheme.colorScheme.error); TextButton(onBack) { Text("返回") } }
                state.kind == LedgerEntryKind.BILL && state.item is LedgerItem.Bill -> {
                    val item = state.item as LedgerItem.Bill; val income = item.displayType == LedgerDisplayType.INCOME
                    M3Card {
                        Text(if (income) "收入" else "支出", color = if (income) M3MoneyColors.income else M3MoneyColors.expense)
                         val title = item.reimbursementSource?.let { "报销：${it.title}" } ?: item.bill.remark?.takeIf(String::isNotBlank) ?: item.childCategoryName.ifBlank { item.parentCategoryName }
                         Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                         val categoryPath = item.m3CategoryPath(" › ")
                         if (categoryPath.isNotBlank() && categoryPath != title) Text(categoryPath, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        M3AmountText((if (income) "+" else "−") + money(item.bill.amount), income = income, style = MaterialTheme.typography.displaySmall)
                    }
                    M3Card {
                         M3SectionTitle("明细"); Line("账单日期", formatDateTime(item.bill.time), true) { timeEdit = item }
                        if (item.bill.paymentParts.isEmpty()) Line("收支账户", item.assetName, true) { assetPick = item }
                        else item.bill.paymentParts.forEach { (id, value) -> Line(session.assetName(id), money(value), true) { onEdit(state.id) } }
                        Line("备注", item.bill.remark ?: "无", true) { remarkEdit = item }
                        Line("标签", item.tags.joinToString("、") { "#${it.name}" }.ifBlank { "无" }); Line("不计收支", if (item.bill.excludeFromTotal) "是" else "否"); Line("不计预算", if (item.bill.excludeFromBudget) "是" else "否")
                        if (item.displayType == LedgerDisplayType.EXPENSE && (item.bill.reimbursable || item.bill.reimbursed)) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) { Text(if (item.bill.reimbursed) "已报销" else "可报销", Modifier.weight(1f)); if (!item.bill.reimbursed) Button({ target = item }) { Text("报销") } }
                            if (item.bill.reimbursed) {
                                Text(item.bill.remark?.takeIf(String::isNotBlank) ?: item.childCategoryName.ifBlank { item.parentCategoryName }, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall)
                        Text("${money(item.bill.reimbursementAmount ?: 0.0)} · 入账账户：${session.assetName(item.bill.reimbursementAssetId ?: 0L)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        item.reimbursementSource?.let { Line("来源账单", it.title, true) { onOpenBill(it.billId) } }
                        val refunded = item.bill.refundAmount ?: 0.0
                        if (item.displayType == LedgerDisplayType.EXPENSE && refunded > 0.0) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            val remaining = m3RefundRemaining(item.bill.amount, refunded)
                            Text(if (remaining > 0.0) "已退款 ${money(refunded)} · 未退 ${money(remaining)}" else "已全额退款", color = MaterialTheme.colorScheme.tertiary)
                            Text("这笔支出按净额 ${money(remaining)} 计入统计", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        item.bill.refundSourceBillId?.let { source -> Line("退款来源账单", "账单 #$source", true) { onOpenBill(source) } }
                         Line("地点", item.bill.poiAddress ?: "无"); Line("记录时间", formatDateTime(item.bill.createTime)); Line("所属账本", session.books.firstOrNull { it.id == item.bill.bookId }?.name ?: "-")
                    }
                }
                state.kind == LedgerEntryKind.TRANSFER && state.item is LedgerItem.Transfer -> {
                    val item = state.item as LedgerItem.Transfer
                    M3Card { Text("账户转账", color = MaterialTheme.colorScheme.primary); Text("${item.fromAssetName} → ${item.toAssetName}", style = MaterialTheme.typography.headlineSmall); Text(money(item.transfer.fromAmount), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary) }
                     M3Card { M3SectionTitle("转账明细"); Line("转账日期", formatDateTime(item.transfer.time)); Line("转出", "${item.fromAssetName} · ${money(item.transfer.fromAmount)}"); Line("转入", "${item.toAssetName} · ${money(item.transfer.toAmount)}"); Line("手续费", money(item.transfer.serviceCharge)); Line("备注", item.transfer.remark ?: "无", true) { onEdit(state.id) }; Line("记录时间", formatDateTime(item.transfer.createTime)); Line("所属账本", session.books.firstOrNull { it.id == item.transfer.bookId }?.name ?: "-") }
                }
                else -> M3Card { Text("流水类型与详情数据不一致", color = MaterialTheme.colorScheme.error) }
            }
            if (!state.loading && state.item != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val source = rememberM3OriginClick()
                val expenseBill = (state.item as? LedgerItem.Bill)?.bill
                val refundable = expenseBill != null && expenseBill.type == BillType.EXPENSE && !expenseBill.reimbursable && !expenseBill.reimbursed &&
                    m3RefundRemaining(expenseBill.amount, expenseBill.refundAmount ?: 0.0) > 0.0
                M3ActionButton("编辑", { source.invoke { onEdit(state.id) } }, Modifier.weight(1f).then(source.modifier)); M3ActionButton("删除", { deleting = true }, Modifier.weight(1f), outlined = true); M3ActionButton("返回", onBack, Modifier.weight(1f), outlined = true)
                if (refundable) M3ActionButton("退款", { refundTarget = state.item as LedgerItem.Bill }, Modifier.weight(1f))
            }
        }
    }
    assetPick?.let { b ->
        M3AccountPickerSheet(
            assets = session.assets.filter { it.bookId == b.bill.bookId },
            selectedId = b.bill.assetId,
            onDismiss = { assetPick = null },
            onPick = vm::changeAsset,
        )
    }
    remarkEdit?.let { b -> EntryDialog("修改备注", "备注", b.bill.remark.orEmpty(), { remarkEdit = null }, allowBlank = true) { vm.changeRemark(it); remarkEdit = null } }
    timeEdit?.let { b -> BillDateDialog(b.bill.time, { timeEdit = null }) { vm.changeTime(it); timeEdit = null } }
    target?.let { b -> ReimburseDialogM3(b, session.assets.filter { it.bookId == b.bill.bookId }, rs.working, { if (!rs.working) target = null }) { amount, asset -> reimburse.doReimburse(b.bill.id, amount, asset) { target = null; onChanged() } } }
    refundTarget?.let { b ->
        RefundDialogM3(b, session.assets.filter { it.bookId == b.bill.bookId }, vm.working, { if (!vm.working) refundTarget = null }) { amount, asset ->
            vm.refund(amount, asset) { refundTarget = null; onChanged() }
        }
    }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("删除这笔流水？") }, text = { Text("删除后会同步调整相关账户余额。") }, confirmButton = { Button({ deleting = false; vm.delete() }) { Text("确认删除") } }, dismissButton = { TextButton({ deleting = false }) { Text("取消") } })
}

@Composable
private fun BillDateDialog(initial: Long, dismiss: () -> Unit, confirm: (Long) -> Unit) {
    // 记账页与账单详情共用的滚轮日期时间选择器。
    M3DateTimePicker(initialMillis = initial, onConfirm = confirm, onDismiss = dismiss)
}

@Composable
private fun EntryDialog(title: String, label: String, initial: String = "", dismiss: () -> Unit, allowBlank: Boolean = false, save: (String) -> Unit) {
    M3TextInputDialog(title, label, dismiss, initial, allowBlank, save)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ReimburseDialogM3(b: LedgerItem.Bill, assets: List<Asset>, working: Boolean, dismiss: () -> Unit, confirm: (Double, Long) -> Unit) {
    var amount by remember(b.bill.id) { mutableStateOf(b.bill.amount.toString()) }
    val options = assets
    var asset by remember(b.bill.id, options) { mutableStateOf(b.bill.assetId.takeIf { id -> options.any { it.id == id } } ?: options.firstOrNull()?.id ?: 0L) }
    val parsed = amount.toDoubleOrNull()?.takeIf { it > 0 }
    AlertDialog(onDismissRequest = { if (!working) dismiss() }, title = { Text("确认报销") }, text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        Text("账单金额 ${money(b.bill.amount)}")
        M3FormField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "报销金额", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        Text("收款账户", Modifier.padding(top = 8.dp))
        FlowRow { options.forEach { FilterChip(asset == it.id, { asset = it.id }, label = { Text(it.name) }) } }
        if (parsed == null) Text("请输入有效金额", color = MaterialTheme.colorScheme.error)
    } }, confirmButton = { M3ActionButton(if (working) "处理中…" else "确认", { parsed?.let { confirm(it, asset) } }, enabled = !working && asset > 0 && parsed != null) }, dismissButton = { TextButton(dismiss, enabled = !working) { Text("取消") } })
}

/** 未退金额按分取整，与领域层 [com.xingbaogu.domain.usecase.bill.refundRemaining] 口径一致。 */
internal fun m3RefundRemaining(amount: Double, refunded: Double): Double =
    (kotlin.math.floor((amount - refunded) * 100.0 + 0.5) / 100.0).coerceAtLeast(0.0)

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun RefundDialogM3(b: LedgerItem.Bill, assets: List<Asset>, working: Boolean, dismiss: () -> Unit, confirm: (Double, Long?) -> Unit) {
    val remaining = m3RefundRemaining(b.bill.amount, b.bill.refundAmount ?: 0.0)
    var amount by remember(b.bill.id, remaining) { mutableStateOf(String.format(java.util.Locale.CHINA, "%.2f", remaining)) }
    var asset by remember(b.bill.id, assets) { mutableStateOf(b.bill.assetId.takeIf { id -> assets.any { it.id == id } } ?: assets.firstOrNull()?.id ?: 0L) }
    val parsed = amount.toDoubleOrNull()?.takeIf { it > 0 && it <= remaining + 1e-9 }
    AlertDialog(onDismissRequest = { if (!working) dismiss() }, title = { Text("记一笔退款") }, text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        Text("账单金额 ${money(b.bill.amount)} · 未退 ${money(remaining)}")
        M3FormField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "退款金额", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        Text("退款进入的账户", Modifier.padding(top = 8.dp))
        FlowRow { assets.forEach { FilterChip(asset == it.id, { asset = it.id }, label = { Text(it.name) }) } }
        if (parsed == null) Text("请输入 0 到未退金额之间的数值", color = MaterialTheme.colorScheme.error)
    } }, confirmButton = { M3ActionButton(if (working) "处理中…" else "确认退款", { parsed?.let { confirm(it, asset.takeIf { id -> id != b.bill.assetId }) } }, enabled = !working && asset > 0 && parsed != null) }, dismissButton = { TextButton(dismiss, enabled = !working) { Text("取消") } })
}

/**
 * 长按重复：按下立即执行一次；按住 350ms 后每 70ms 再执行一次，松手/取消立即停止。
 * 手势只负责按下/松手的状态切换；重复循环放在 LaunchedEffect(pressed) 里，松手后随 key 变化自动取消，不泄漏。
 */
@Composable
private fun Modifier.holdRepeat(
    enabled: Boolean,
    onPressChange: (Boolean) -> Unit = {},
    initialDelayMs: Long = 350L,
    intervalMs: Long = 70L,
    action: () -> Unit,
): Modifier {
    val latest by rememberUpdatedState(action)
    val press by rememberUpdatedState(onPressChange)
    val pressedState = remember { mutableStateOf(false) }
    val pressed = pressedState.value
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        delay(initialDelayMs)
        while (isActive) { latest(); delay(intervalMs) }
    }
    return this.pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            latest()
            press(true)
            pressedState.value = true
            try {
                waitForUpOrCancellation()
            } finally {
                pressedState.value = false
                press(false)
            }
        }
    }
}
