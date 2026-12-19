package com.xingbaogu.ui.uimaterial3

import com.xingbaogu.ui.vm.balanceCents
import com.xingbaogu.ui.vm.adjustmentDelta
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.hilt.navigation.compose.hiltViewModel
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.ui.format.label
import com.xingbaogu.ui.uimaterial3.AccountPreset
import com.xingbaogu.ui.uimaterial3.ACCOUNT_PRESET_GROUPS
import com.xingbaogu.ui.vm.AccountDetailViewModel
import com.xingbaogu.ui.vm.LedgerSessionViewModel
import com.xingbaogu.ui.vm.SafeExpr
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
internal data class M3AccountSeed(val name: String, val type: AssetType, val iconKey: String?)
private val m3AccountDayFmt = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)
@Composable
fun M3AccountDetailPage(
	asset: Asset,
	onBack: () -> Unit,
	onChanged: () -> Unit,
	onOpenBill: (LedgerEntryId) -> Unit,
	onAddBill: (Long) -> Unit,
	onTransfer: (Long) -> Unit,
	onRepay: (Long) -> Unit,
	vm: AccountDetailViewModel = hiltViewModel(),
) {
	LaunchedEffect(asset) { vm.load(asset) }
	val state by vm.state.collectAsState()
	val message by vm.messages.collectAsState()
	val current = state.asset?.takeIf { it.id == asset.id } ?: asset
	var adjusting by remember(asset.id) { mutableStateOf(false) }
	var editing by remember { mutableStateOf(false) }
	BackHandler(enabled = editing && LocalM3PageActive.current) { editing = false }
	if (editing) {
		M3AccountEditor(
			asset = current,
			vm = vm,
			onBack = { editing = false },
			onSaved = { editing = false; onChanged() },
			onChanged = onChanged,
			onDeleted = { onChanged(); editing = false; onBack() },
		)
		return
	}
	M3Page(
		title = current.name,
		subtitle = current.type.label(),
		onBack = onBack,
		actions = {
			if (current.id > 0L) TextButton(onClick = { vm.startMigration() }, enabled = !state.working) { Text("迁移") }
			TextButton(onClick = { editing = true }) { Text("编辑") }
		},
	) { padding ->
		val listState = rememberLazyListState()
		val canLoadMore = rememberUpdatedState(state.nextCursor != null && !state.billsLoading)
		val billGroups = remember(state.bills) { state.bills.groupBy { Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate() } }
		LaunchedEffect(listState) {
			snapshotFlow {
				val info = listState.layoutInfo
				(info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
			}.distinctUntilChanged().collect { (last, count) ->
				if (count > 0 && last >= count - 4 && canLoadMore.value) vm.loadMoreBills()
			}
		}
		LazyColumn(
			state = listState,
			modifier = Modifier.fillMaxSize().padding(padding),
			contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			item {
				Card(
					modifier = Modifier.fillMaxWidth(),
					shape = RoundedCornerShape(32.dp),
					colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
				) {
					Column(Modifier.padding(24.dp)) {
						Text("账户余额", color = MaterialTheme.colorScheme.onPrimaryContainer)
						TextButton(
							onClick = { adjusting = true },
							enabled = !state.working,
							modifier = Modifier.semantics { contentDescription = "调整账户余额，当前余额 ${m3Money(current.balance, signed = true)}" },
							contentPadding = PaddingValues(0.dp),
						) {
                            Text(m3Money(current.balance, signed = true), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
						}
                        if (current.type == AssetType.CREDIT_ACCOUNT) {
                            Text("信用额度  " + (current.creditLimit?.let { m3Money(it) } ?: "未设置"), style = MaterialTheme.typography.bodyMedium)
                            Text("账单日  ${current.billDay?.let { "每月${it}日" } ?: "未设置"}")
                            Text("还款日  ${current.repayDay?.let { "每月${it}日" } ?: "未设置"}")
                            val source = rememberM3OriginClick()
                            FilledTonalButton(onClick = { source.invoke { onRepay(current.id) } }, modifier = source.modifier) { Text("还款") }
                        }
					}
				}
			}
			item {
				Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
					val billSource = rememberM3OriginClick()
					val transferSource = rememberM3OriginClick()
					M3ActionButton("记一笔", onClick = { billSource.invoke { onAddBill(current.id) } }, modifier = Modifier.weight(1f).then(billSource.modifier))
					TextButton(onClick = { transferSource.invoke { onTransfer(current.id) } }, modifier = Modifier.weight(1f).then(transferSource.modifier)) { Text("转账") }
				}
			}
			message?.let { notice -> item { Text(notice) } }
			item { M3SectionTitle("账户变动", trailing = { Text("${state.bills.size} 条", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }) }
			if (state.bills.isEmpty() && !state.billsLoading) {
				item { M3Card { Text("还没有流水", style = MaterialTheme.typography.titleMedium); Text("与此账户关联的收支和转账会显示在这里。", Modifier.padding(top = 5.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) } }
			}
			val groups = billGroups
			groups.forEach { (day, entries) ->
				item(key = "account-day-$day", contentType = "account-day") { Text(day.format(m3AccountDayFmt), Modifier.padding(start = 4.dp, top = 6.dp), style = MaterialTheme.typography.labelLarge) }
				items(entries, key = { "${it.entryId.kind}-${it.entryId.id}" }, contentType = { "account-ledger-row" }) { entry ->
					Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            M3LedgerRow(entry) { onOpenBill(entry.entryId) }
                        }
                    }
				}
			}
			if (state.billsLoading) item(key = "account-bills-loading") { M3LoadingSkeleton(rows = 2, modifier = Modifier.padding(vertical = 8.dp)) }
			item(key = "account-bills-tail") { Spacer(Modifier.height(16.dp)) }
		}
	}
	if (adjusting) {
        var value by remember(current.id) { mutableStateOf(balanceCents(current.balance).toPlainString()) }
        val parsed = SafeExpr.eval(value)?.takeIf { it.isFinite() }?.let { balanceCents(it).toDouble() }
        AlertDialog(onDismissRequest = { adjusting = false }, title = { Text("调整账户余额") }, text = {
            Column {
                OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp), label = { Text("新余额") }, singleLine = true, shape = MaterialTheme.shapes.medium)
                parsed?.let {
                    val difference = adjustmentDelta(current.balance, it)
                    Text(if (difference.signum() == 0) "余额无变化" else "差额将记为收支：${m3Money(difference.toDouble(), true)}")
                }
            }
        }, confirmButton = { Button(enabled = parsed != null, onClick = { parsed?.let { vm.setBalance(it, onChanged) }; adjusting = false }) { Text("确认调整") } },
            dismissButton = { TextButton({ adjusting = false }) { Text("取消") } })
    }
	state.migration?.let { migration -> M3AccountMigrationDialogs(current, migration, state.working, vm, onChanged) }
    if (message != null) LaunchedEffect(message) {
		kotlinx.coroutines.delay(4000)
		vm.consumeMessage()
	}
}

/** 先选目标账户，再二次确认；确认后由 ViewModel 在单事务里改挂账单与余额。 */
@Composable
private fun M3AccountMigrationDialogs(
	current: Asset,
	migration: AccountDetailViewModel.AccountMigrationUi,
	working: Boolean,
	vm: AccountDetailViewModel,
	onChanged: () -> Unit,
) {
	val pending = migration.pending
	if (pending == null) {
		AlertDialog(
			onDismissRequest = vm::cancelMigration,
			title = { Text("迁移“${current.name}”的账单") },
			text = {
				Column {
					Text("选择接收账户。迁移会改写账单与转账的账户归属，并同步两个账户的余额。", style = MaterialTheme.typography.bodyMedium)
					if (migration.targets.isEmpty()) {
						Text("同账本里没有其他账户可以接收。", Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
					}
					Column(Modifier.padding(top = 10.dp).heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
						migration.targets.forEach { target ->
							M3FlowTile(
								onClick = { vm.chooseMigrationTarget(target) },
								leading = { M3ProfileIcon(target.iconUrl.orEmpty(), target.name, 36.dp) },
								title = {
									Text(target.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
									Text(target.type.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
								},
								trailing = { Text(m3Money(target.balance, signed = true), style = MaterialTheme.typography.labelMedium) },
								modifier = Modifier.padding(bottom = 8.dp),
							)
						}
					}
				}
			},
			confirmButton = { TextButton(onClick = vm::cancelMigration) { Text("取消") } },
		)
		return
	}
	AlertDialog(
		onDismissRequest = vm::dismissMigrationConfirm,
		title = { Text("确认迁移到“${pending.name}”？") },
		text = {
			Column {
				Text("“${current.name}”名下的全部账单与转账都会改挂到“${pending.name}”。")
				Text("账户本身保留，不会被删除或改名；迁移后原账户余额归零。", Modifier.padding(top = 8.dp))
				Text("此操作不能撤销。", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)
			}
		},
		confirmButton = {
			Button(
				enabled = !working,
				onClick = { vm.confirmMigration(onChanged) },
			) { Text("确认迁移") }
		},
		dismissButton = { TextButton(enabled = !working, onClick = vm::dismissMigrationConfirm) { Text("返回") } },
	)
}
@Composable
internal fun M3NewAccountPage(
	session: LedgerSessionViewModel.Session,
	onBack: () -> Unit,
	onPicked: (M3AccountSeed) -> Unit = {},
) {
	val bookId = session.activeBookId ?: session.activeBook?.id ?: 0L
	M3Page("新增账户", "选择类型或常用预设", onBack = onBack) { padding ->
		if (bookId <= 0L) {
			Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.Center) {
				M3Card { Text("请先创建或选择账本", style = MaterialTheme.typography.titleMedium); TextButton(onClick = onBack) { Text("返回") } }
			}
		} else {
			LazyColumn(
				Modifier.fillMaxSize().padding(padding),
				contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				item { M3Hero { Text("为账户选一个起点", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); Text("预设只填入名称和类型，保存前都可以修改。", Modifier.padding(top = 6.dp)) } }
				ACCOUNT_PRESET_GROUPS.forEach { (type, presets) ->
					item(key = "preset-title-${type.code}") { M3SectionTitle(type.label()) }
					presets.chunked(2).forEachIndexed { rowIndex, row ->
						item(key = "preset-${type.code}-$rowIndex") {
							Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
								row.forEach { preset ->
									M3PresetCard(preset, Modifier.weight(1f)) { onPicked(M3AccountSeed(preset.name, preset.type, preset.key)) }
								}
								if (row.size == 1) Spacer(Modifier.weight(1f))
							}
						}
					}
					item(key = "custom-${type.code}") {
						val source = rememberM3OriginClick()
						TextButton(onClick = { source.invoke { onPicked(M3AccountSeed("", type, null)) } }, modifier = Modifier.fillMaxWidth().then(source.modifier)) {
							Text("＋ 自定义${type.label()}")
						}
					}
				}
				item { Text("现金账户由账本默认提供，不能重复新增。", Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
			}
		}
	}
}

/** 预设选好后的新建账户编辑页；由 M3Root 以页面栈方式打开，因此复用来源展开动画。 */
@Composable
internal fun M3NewAccountEditorPage(
	seed: M3AccountSeed,
	session: LedgerSessionViewModel.Session,
	onBack: () -> Unit,
	onSaved: () -> Unit,
	vm: AccountDetailViewModel = hiltViewModel(),
) {
	val bookId = session.activeBookId ?: session.activeBook?.id ?: 0L
	val draft = remember(seed, bookId) {
		val now = System.currentTimeMillis()
		Asset(
			id = 0L, bookId = bookId, name = seed.name, type = seed.type, balance = 0.0,
			iconUrl = seed.iconKey, groupName = seed.type.label(), createTime = now, updateTime = now,
		)
	}
	LaunchedEffect(draft) { vm.load(draft) }
	val state by vm.state.collectAsState()
	val editorAsset = state.asset?.takeIf { loaded ->
		loaded.id == 0L && loaded.bookId == draft.bookId && loaded.name == draft.name &&
			loaded.type == draft.type && loaded.iconUrl == draft.iconUrl
	}
	if (editorAsset != null) {
		M3AccountEditor(
			asset = editorAsset,
			vm = vm,
			onBack = onBack,
			onSaved = onSaved,
			onChanged = {},
			formKey = seed,
		)
	} else {
		M3Page("新建账户", seed.type.label(), onBack = onBack) { padding ->
			Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { M3LoadingOrb() }
		}
	}
}
@Composable
private fun M3PresetCard(preset: AccountPreset, modifier: Modifier = Modifier, onClick: () -> Unit) {
	M3FlowTile(
		modifier = modifier,
		onClick = onClick,
		leading = { M3ProfileIcon(preset.key, preset.name, 40.dp) },
		title = { Text(preset.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
		trailing = {},
	)
}
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun M3AccountEditor(
	asset: Asset,
	vm: AccountDetailViewModel,
	onBack: () -> Unit,
	onSaved: () -> Unit,
	onChanged: () -> Unit,
	onDeleted: () -> Unit = onSaved,
	formKey: Any = asset.id,
) {
	val state by vm.state.collectAsState()
	val message by vm.messages.collectAsState()
	var name by remember(formKey) { mutableStateOf(asset.name) }
	var shortName by remember(formKey) { mutableStateOf(asset.shortName.orEmpty()) }
	var remark by remember(formKey) { mutableStateOf(asset.remark.orEmpty()) }
	var cardNumber by remember(formKey) { mutableStateOf(asset.cardNumber.orEmpty()) }
	var iconKey by remember(formKey) { mutableStateOf(asset.iconUrl.orEmpty()) }
	var type by remember(formKey) { mutableStateOf(asset.type) }
	var intoTotal by remember(formKey) { mutableStateOf(asset.intoTotalAsset) }
	val interestBearing = state.asset?.isInterestBearing ?: asset.isInterestBearing
	var creditLimit by remember(formKey) { mutableStateOf(asset.creditLimit?.toString().orEmpty()) }
	var billDay by remember(formKey) { mutableStateOf(asset.billDay?.toString().orEmpty()) }
	var repayDay by remember(formKey) { mutableStateOf(asset.repayDay?.toString().orEmpty()) }
	var deleteConfirm by remember { mutableStateOf(false) }
	val validCredit = type != AssetType.CREDIT_ACCOUNT || (
        (creditLimit.isBlank() || creditLimit.toDoubleOrNull()?.let { it.isFinite() && it >= 0 } == true) &&
        (billDay.isBlank() || (billDay.toIntOrNull() ?: 0) in 1..31) &&
        (repayDay.isBlank() || (repayDay.toIntOrNull() ?: 0) in 1..31))
	LaunchedEffect(message) {
		if (message != null) { kotlinx.coroutines.delay(4000); vm.consumeMessage() }
	}
	M3Page(
		title = if (asset.id == 0L) "新建账户" else "编辑账户",
		subtitle = asset.type.label(),
		onBack = onBack,
		actions = { TextButton(enabled = validCredit && name.isNotBlank() && !state.working, onClick = { vm.saveProfile(name, shortName, remark, cardNumber, iconKey.ifBlank { null }, type, intoTotal, interestBearing, onSaved, creditLimit.toDoubleOrNull(), billDay.toIntOrNull(), repayDay.toIntOrNull()) }) { Text("保存") } },
	) { padding ->
		Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
			message?.let { M3Card { Text(it, color = MaterialTheme.colorScheme.primary) } }
			M3Card {
				Text("账户资料", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
				M3FormField(name, { name = it }, "账户名称", Modifier.padding(top = 8.dp), isError = name.isBlank())
				M3FormField(shortName, { shortName = it }, "简称", Modifier.padding(top = 8.dp))
				M3FormField(remark, { remark = it }, "备注", Modifier.padding(top = 8.dp))
				M3FormField(cardNumber, { cardNumber = it }, "卡号", Modifier.padding(top = 8.dp))
				Text("账户类型", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge)
				FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
					AssetType.entries.filter { it != AssetType.CASH_ACCOUNT }.forEach { option ->
						FilterChip(selected = type == option, onClick = { if (asset.type != AssetType.CASH_ACCOUNT) type = option }, label = { Text(option.label()) }, enabled = asset.type != AssetType.CASH_ACCOUNT)
					}
				}
				if (asset.type == AssetType.CASH_ACCOUNT) Text("现金账户类型固定。", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
				M3SwitchRow("计入总资产", "在资产概览中统计此账户", intoTotal) { intoTotal = it }
			}
			if (type == AssetType.CREDIT_ACCOUNT) M3Card {
				Text("信用卡设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
				M3FormField(creditLimit, { creditLimit = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, "信用额度", Modifier.padding(top = 8.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					OutlinedTextField(billDay, { billDay = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), label = { Text("账单日") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, shape = MaterialTheme.shapes.medium)
					OutlinedTextField(repayDay, { repayDay = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), label = { Text("还款日") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, shape = MaterialTheme.shapes.medium)
				}
				Text(if (validCredit) "日期按每月 1–31 日填写。" else "请检查额度和日期，额度不能为负，日期为 1–31。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
			}
			if (asset.id > 0L) {
				M3AccountIncomeSection(asset.id, vm, onChanged)
			}
			if (asset.id > 0L) {
				TextButton(onClick = { deleteConfirm = true }, modifier = Modifier.fillMaxWidth()) { Text("删除账户", color = MaterialTheme.colorScheme.error) }
			}
			Spacer(Modifier.height(18.dp))
		}
	}
	if (deleteConfirm) AlertDialog(
		onDismissRequest = { deleteConfirm = false },
		title = { Text("删除“${asset.name}”？") },
		text = { Text("系统会先检查账单引用；已有流水的账户无法删除。此操作不能撤销。") },
		confirmButton = { TextButton(onClick = { deleteConfirm = false; vm.delete(onDeleted) }) { Text("确认删除", color = MaterialTheme.colorScheme.error) } },
		dismissButton = { TextButton(onClick = { deleteConfirm = false }) { Text("取消") } },
	)
}
@Composable
private fun M3SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
	M3SettingsRow(title, checked, detail, onChange)
}
private fun m3Money(value: Double, signed: Boolean = false): String {
	return money(value, signed = signed, explicitPositive = signed)
}

@Composable
internal fun M3ProfileIcon(key: String, name: String, size: Dp) {
    Surface(Modifier.size(size), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment = Alignment.Center) { Text(name.take(1).ifBlank { "账" }, fontWeight = FontWeight.Bold) }
    }
}
