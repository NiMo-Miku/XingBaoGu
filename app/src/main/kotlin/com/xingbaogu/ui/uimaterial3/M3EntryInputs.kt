package com.xingbaogu.ui.uimaterial3

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.ui.vm.BillEditViewModel
import com.xingbaogu.ui.vm.LedgerSessionViewModel

/** 记一笔页面的统一胶囊规格：同一高度（40.dp）、同一圆角（50%）、同一内边距。 */
internal val EntryPillHeight = 40.dp
internal val EntryPillShape = RoundedCornerShape(50)
private val EntryPillPadding = 14.dp

/**
 * 统一胶囊：一级/二级分类、标签、日期/账户/报销/手续费等全部共用这一种外形（高度统一）。
 * 颜色可由调用方覆写（containerColor / contentColor / border）以区分层级。
 */
@Composable
internal fun EntryPill(
    text: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    border: BorderStroke? = null,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(EntryPillHeight),
        shape = EntryPillShape,
        color = if (containerColor != Color.Unspecified) containerColor
            else if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (contentColor != Color.Unspecified) contentColor
            else if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = if (selected) 2.dp else 0.dp,
        border = border,
    ) {
        Box(Modifier.fillMaxHeight().padding(horizontal = EntryPillPadding), contentAlignment = Alignment.Center) {
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** 二级分类胶囊：和一级分类明显区分——未选 surfaceContainerLow + 1dp secondary 细描边，选中 secondaryContainer。 */
@Composable
private fun EntrySubCategoryPill(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    EntryPill(
        text = text,
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainerLow,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colors.secondary.copy(alpha = .6f)),
    )
}

/**
 * 标签面板里的小号标签胶囊（30.dp 高、labelSmall、10.dp 水平内边距），比 toolbar 的 EntryPill 明显小一号。
 * 颜色与 toolbar 胶囊区分：未选 surfaceContainerLow + 1dp secondary 细描边，选中 secondaryContainer。
 */
@Composable
internal fun TagPill(text: String, selected: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.height(30.dp),
        shape = RoundedCornerShape(50),
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerLow,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        tonalElevation = if (selected) 1.dp else 0.dp,
        border = if (selected) null else BorderStroke(1.dp, colors.secondary.copy(alpha = .6f)),
    ) {
        Box(Modifier.fillMaxHeight().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryCategoryGrid(state: BillEditViewModel.UiState, session: LedgerSessionViewModel.Session, vm: BillEditViewModel, add: () -> Unit, addChild: (ParentCategory) -> Unit, enabled: Boolean = true) {
    val parents = session.parents.filter { it.type.code == state.type.code && !it.hide }
    val columns = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) 2 else 3
    for (row in 0..parents.size / columns) {
        val group = parents.drop(row * columns).take(columns)
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(columns) { index ->
                val parent = group.getOrNull(index)
                if (parent == null && row * columns + index != parents.size) Spacer(Modifier.weight(1f))
                else {
                    val active = parent != null && parent.id == state.parentId
                    EntryPill(text = parent?.name ?: "＋", selected = active, enabled = enabled, modifier = Modifier.weight(1f), onClick = {
                        if (parent == null) add()
                        else if (active && state.categoryId != null) vm.selectCategory(parent.id, null)
                        else if (active) vm.clearCategory()
                        else vm.selectCategory(parent.id, null)
                    })
                }
            }
        }
        val selected = group.firstOrNull { it.id == state.parentId }
        val panel: @Composable (ParentCategory?) -> Unit = { parent ->
            if (parent == null) Spacer(Modifier.fillMaxWidth().height(0.dp)) else {
                val interactive = enabled && parent.id == state.parentId
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.Start),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    session.childrenOf(parent.id).filter { !it.hide && it.type == parent.type }.forEach { child ->
                        val checked = child.id == state.categoryId
                        EntrySubCategoryPill(child.name, checked, interactive) {
                            if (checked) vm.clearCategory(true) else vm.selectCategory(parent.id, child.id)
                        }
                    }
                    EntrySubCategoryPill("+", false, interactive) { addChild(parent) }
                }
            }
        }
        if (LocalAppearance.current.motion && state.expenseOptions) {
            AnimatedContent(
                targetState = selected, contentKey = { it?.id }, label = "expense-children",
                contentAlignment = Alignment.TopStart,
                transitionSpec = {
                    val duration = if (targetState == null) 175 else 265
                    val enter = fadeIn(tween(165, delayMillis = 45)) + slideInVertically(tween(235)) { -it / 5 }
                    val exit = fadeOut(tween(110)) + slideOutVertically(tween(155)) { -it / 6 }
                    (enter togetherWith exit).using(SizeTransform(clip = true) { _, _ -> tween(duration) })
                },
            ) { parent -> panel(parent) }
        } else panel(selected)
    }
}

@Composable
internal fun EntryRemarkSearch(
    expanded: Boolean,
    state: BillEditViewModel.UiState,
    session: LedgerSessionViewModel.Session,
    vm: BillEditViewModel,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    val history by produceState(emptyList<BillEditViewModel.RemarkChoice>(), state.bookId, state.tab) {
        // 转账和债务没有分类，也不取备注历史，避免借贷本金的「借出给某某」混进备注建议。
        value = if (state.tab == BillEditViewModel.EntryTab.TRANSFER || state.tab == BillEditViewModel.EntryTab.DEBT) emptyList()
            else vm.recentRemarks(state.bookId, state.type)
    }
    fun update(text: String) {
        vm.setRemark(text)
        val match = history.firstOrNull { it.text == text.trim() } ?: return
        val parent = session.parent(match.parent)?.takeIf { !it.hide && it.type.code == state.type.code } ?: return
        if (match.child == null || session.childrenOf(parent.id).any { it.id == match.child && !it.hide && it.type == parent.type }) {
            vm.selectCategory(match.parent, match.child)
        }
    }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val motion = LocalAppearance.current.motion
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) focus.requestFocus() else hadFocus = false
    }
    // 备注胶囊留在原 chip 行里原位展开：同高（EntryPillHeight）的输入框，宽度用 animateContentSize 从胶囊宽度长到 196dp，
    // 右边的报销/标签胶囊被自然挤开；按“完成”、失焦或收起时缩回胶囊。行高恒为 EntryPillHeight。
    Box(Modifier.height(EntryPillHeight).then(if (motion) Modifier.animateContentSize() else Modifier)) {
        if (!expanded) {
            EntryPill(state.remark.ifBlank { "备注" }, selected = state.remark.isNotBlank(), onClick = onOpen)
        } else {
            Row(Modifier.height(EntryPillHeight), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = state.remark,
                    onValueChange = ::update,
                    modifier = Modifier.width(196.dp).height(EntryPillHeight).focusRequester(focus)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) hadFocus = true
                            else if (hadFocus) { hadFocus = false; onClose() }
                        },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onClose() }),
                    decorationBox = { inner ->
                        Surface(shape = EntryPillShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxSize()) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    if (state.remark.isEmpty()) Text("备注", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    inner()
                                }
                                Text("完成", Modifier.clickable { onClose() }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    },
                )
                history.filter { state.remark.isNotBlank() && it.text.contains(state.remark.trim(), true) && it.text != state.remark }.take(3).forEach { option ->
                    EntryPill(option.text, onClick = { update(option.text); onClose() })
                }
            }
        }
    }
}

@Composable
internal fun EntryAssetSheet(slot: String, state: BillEditViewModel.UiState, session: LedgerSessionViewModel.Session, vm: BillEditViewModel, dismiss: () -> Unit) {
    // 转账和债务必须落到真实账户，与借贷页一致排除「无账户」；四个页签共用 assetId，转账时即转出账户。
    val realAccountOnly = state.tab == BillEditViewModel.EntryTab.TRANSFER || state.tab == BillEditViewModel.EntryTab.DEBT
    val accounts = session.assets.filter { a -> a.bookId == state.bookId && (!realAccountOnly || a.name != "无账户") &&
        (slot != "转出" || a.id != state.toAssetId) && (slot != "转入" || a.id != state.assetId) }
    val current = when (slot) {
        "转出" -> state.assetId
        "转入" -> state.toAssetId
        else -> state.assetId ?: accounts.firstOrNull { it.name == "无账户" }?.id
    }
    var split by remember { mutableStateOf(state.paymentParts.isNotEmpty()) }
    val parts = remember { mutableStateMapOf<Long, String>().apply {
        state.paymentParts.forEach { (id, amount) -> put(id, amount.toBigDecimal().toPlainString()) }
    } }
    val total = parts.values.fold(java.math.BigDecimal.ZERO) { sum, raw -> sum + (raw.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) }
    M3AccountPickerSheet(
        assets = accounts,
        selectedId = current,
        onDismiss = dismiss,
        title = if (slot == "账户") "选择账户" else "选择${slot}账户",
        splitIds = if (split) parts.keys else null,
        header = {
            if (state.expenseOptions) M3SettingsRow("组合支付", split) { split = it }
        },
        amountField = { asset ->
            M3FormField(
                value = parts[asset.id].orEmpty(),
                onValueChange = { raw -> if (raw.matches(Regex("[0-9]{0,10}([.][0-9]{0,2})?"))) parts[asset.id] = raw },
                label = "${asset.name} 支付金额",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        footer = {
            if (split) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("合计 ￥${total.toPlainString()}", Modifier.weight(1f))
                    M3ActionButton(
                        text = "确认分配",
                        onClick = { vm.assignParts(parts.toSortedMap().mapValues { it.value.toDouble() }); dismiss() },
                        enabled = parts.size >= 2 && parts.all { (id, raw) ->
                            (raw.toDoubleOrNull() ?: 0.0) > 0 && accounts.any { it.id == id && !it.hide && it.name != "无账户" }
                        },
                    )
                }
            }
        },
    ) { id ->
        when {
            split -> if (id in parts) parts.remove(id) else parts[id] = ""
            slot == "转入" -> vm.selectToAsset(id)
            else -> vm.selectAsset(id)
        }
    }
}
