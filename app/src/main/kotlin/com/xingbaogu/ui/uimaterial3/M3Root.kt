package com.xingbaogu.ui.uimaterial3

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.ui.vm.BillDetailViewModel
import com.xingbaogu.ui.vm.BillEditViewModel
import com.xingbaogu.ui.vm.BillEditViewModel.EntryTab
import com.xingbaogu.ui.vm.BillListViewModel
import com.xingbaogu.ui.vm.CalendarViewModel
import com.xingbaogu.ui.vm.LedgerSessionViewModel
import com.xingbaogu.ui.vm.MineStatsViewModel
import com.xingbaogu.ui.vm.ReimburseViewModel
import com.xingbaogu.ui.vm.StatisticsViewModel
import kotlinx.coroutines.flow.collect

private sealed interface M3Destination {
    data object Budget : M3Destination
    data object NewAccount : M3Destination
    data class NewAccountEditor(val seed: M3AccountSeed) : M3Destination
    data object Editor : M3Destination
    data class Account(val id: Long) : M3Destination
    data class Detail(val id: LedgerEntryId) : M3Destination
    data class Management(val name: String) : M3Destination
}

private class M3Overlay(val page: M3Destination, val origin: M3Origin? = null)

@Composable
fun M3Root(
    incomeSyncEvents: com.xingbaogu.income.FundIncomeSyncEvents,
    sessionVm: LedgerSessionViewModel = hiltViewModel(),
    billVm: BillListViewModel = hiltViewModel(),
    editVm: BillEditViewModel = hiltViewModel(),
    detailVm: BillDetailViewModel = hiltViewModel(),
) {
    val session by sessionVm.state.collectAsState()
    val billState by billVm.state.collectAsState()
    val editState by editVm.state.collectAsState()
    val detailState by detailVm.state.collectAsState()
    val billMessage by billVm.messages.collectAsState()

    val initialRoute = remember { M3AppearancePrefs.takeReturnRoute() }
    var tab by remember { mutableIntStateOf(if (initialRoute == "主题") 3 else 0) }
    var stack by remember { mutableStateOf(listOfNotNull(initialRoute?.let { M3Overlay(M3Destination.Management(it)) })) }
    val active = stack.lastOrNull()?.page
    val editing = active == M3Destination.Editor
    var repeatEntry by remember { mutableStateOf(false) }
    var editingAssetId by remember { mutableStateOf<Long?>(null) }
    val subPage = (active as? M3Destination.Management)?.name
    val snackbar = remember { SnackbarHostState() }
    val originScope = remember { M3OriginScope() }
    val appearance by M3AppearancePrefs.appearance.collectAsState()
    val context = LocalContext.current
    val exits = remember { androidx.compose.runtime.mutableStateListOf<M3Overlay>() }

    fun push(page: M3Destination) {
        exits.clear()
        if (stack.lastOrNull()?.page != page) stack = stack + M3Overlay(page, originScope.clicked.takeIf { appearance.motion })
    }
    fun pop() {
        exits.clear()
        stack.lastOrNull()?.takeIf { appearance.motion && it.origin != null }?.let { exits.add(it) }
        stack = stack.dropLast(1)
        (stack.lastOrNull()?.page as? M3Destination.Detail)?.id?.let { detailVm.open(it.id, it.kind) }
    }

    LaunchedEffect(session.activeBookId) {
        val bookId = session.activeBookId ?: 0L
        billVm.bind(bookId)
        if (!editing || editVm.state.value.bookId != bookId) editVm.start(bookId)
    }
    val book = session.activeBookId ?: 0L
    // 页面切换动画期间旧页面仍会重组：ViewModel 一旦创建就保留，不能随 tab 变成 null（否则 checkNotNull 崩溃）。
    val statsHolder = remember { mutableStateOf<StatisticsViewModel?>(null) }
    // 滑动切页时相邻页会预先组合，相邻一页的 ViewModel 也要就绪，否则滑动过程中是空白。
    if (kotlin.math.abs(tab - 1) <= 1) statsHolder.value = hiltViewModel()
    val statsVm: StatisticsViewModel? = statsHolder.value
    val calHolder = remember { mutableStateOf<CalendarViewModel?>(null) }
    if (subPage == "日历") calHolder.value = hiltViewModel()
    val calVm: CalendarViewModel? = calHolder.value
    val reimburseHolder = remember { mutableStateOf<ReimburseViewModel?>(null) }
    if (tab == 2 || subPage == "报销") reimburseHolder.value = hiltViewModel()
    val debtHolder = remember { mutableStateOf<com.xingbaogu.ui.vm.DebtViewModel?>(null) }
    if (tab == 2) debtHolder.value = hiltViewModel()
    val debtVm: com.xingbaogu.ui.vm.DebtViewModel? = debtHolder.value
    val reimburseVm: ReimburseViewModel? = reimburseHolder.value
    val mineHolder = remember { mutableStateOf<MineStatsViewModel?>(null) }
    if (kotlin.math.abs(tab - 3) <= 1) mineHolder.value = hiltViewModel()
    val mineVm: MineStatsViewModel? = mineHolder.value
    var revision by remember { mutableIntStateOf(0) }
    val incomeRevision by incomeSyncEvents.revision.collectAsState()
    LaunchedEffect(incomeRevision) {
        if (incomeRevision > 0L) {
            sessionVm.reload()
            billVm.loadPage(refresh = true)
            revision++
        }
    }
    LaunchedEffect(statsVm, book, revision, tab) {
        if (tab == 1) statsVm?.let { if (it.state.value.bookId != book) it.bind(book) else if (book > 0 && revision > 0) it.load() }
    }
    LaunchedEffect(calVm, book, revision, subPage) {
        if (subPage == "日历") calVm?.let { if (it.state.value.bookId != book) it.bind(book) else if (book > 0 && revision > 0) it.refresh() }
    }
    LaunchedEffect(reimburseVm, book, revision, tab, subPage) {
        if (book > 0 && (tab == 2 || subPage == "报销")) reimburseVm?.bind(book)
    }
    LaunchedEffect(mineVm, book, tab) { if (tab == 3) mineVm?.bind(book) }
    LaunchedEffect(debtVm, book, tab) { if (tab == 2) debtVm?.bind(book) }
    LaunchedEffect(billMessage) {
        billMessage?.let { snackbar.showSnackbar(it); billVm.consumeMessage() }
    }
    LaunchedEffect(Unit) { detailVm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { sessionVm.events.collect { snackbar.showSnackbar(it) } }
    val updateVm: com.xingbaogu.ui.vm.UpdateViewModel = hiltViewModel()
    val updateState by updateVm.state.collectAsState()
    // 每天首次启动检查一次新版本；发现后提示一次。
    var updatePrompted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { updateVm.autoCheck() }
    LaunchedEffect(updateState.info?.hasNew) {
        if (updateState.info?.hasNew == true && !updatePrompted) {
            updatePrompted = true
            snackbar.showSnackbar("发现新版本 ${updateState.info?.release?.version}，可到「关于」页更新")
        }
    }
    LaunchedEffect(detailState.deleted) {
        if (detailState.deleted) {
            if (active is M3Destination.Detail) pop()
            billVm.loadPage(refresh = true); revision++; sessionVm.reload()
        }
    }
    LaunchedEffect(editState.done) {
        if (editState.done) {
            if (editing && repeatEntry && editState.original == null && editState.originalTransfer == null) {
                repeatEntry = false
                // 转账和债务续记时保留页签、共用账户和锁定态；支出/收入沿用原逻辑。
                if (editState.tab == EntryTab.TRANSFER || editState.tab == EntryTab.DEBT) {
                    editVm.start(editState.bookId, editState.assetId, editState.tab, editState.locked)
                } else editVm.start(editState.bookId, editingAssetId)
                android.widget.Toast.makeText(context, "已保存，请继续记账", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                if (editing) pop()
                editingAssetId = null
            }
            billVm.loadPage(refresh = true); revision++; sessionVm.reload()
        }
    }

    fun openDetail(entryId: LedgerEntryId) {
        detailVm.open(entryId.id, entryId.kind)
        push(M3Destination.Detail(entryId))
    }

    fun cancelEditor() {
        if (!editing || editVm.state.value.saving || editVm.state.value.done) return
        pop()
        editingAssetId = null
        repeatEntry = false
        editVm.reset()
    }

    BackHandler(enabled = active != null || tab != 0) {
        when {
            editing -> cancelEditor()
            active != null -> pop()
            else -> tab = 0
        }
    }

    M3Theme { androidx.compose.runtime.CompositionLocalProvider(LocalM3Origin provides originScope) { SharedDockScroll(tab) {
        M3LiquidThemeHost(Modifier.fillMaxSize()) {
            M3FluidBackdrop(Modifier.fillMaxSize()) {
            val renderPage: @Composable (M3Destination, Boolean) -> Unit = { page, current ->
            val back: () -> Unit = { if (current) pop() }
            when (page) {
                M3Destination.Budget -> HomeBudgetPage(session.activeBookId ?: 0L, back)
                M3Destination.NewAccount -> M3NewAccountPage(
                    session = session,
                    onBack = back,
                    onPicked = { seed -> push(M3Destination.NewAccountEditor(seed)) },
                )
                is M3Destination.NewAccountEditor -> M3NewAccountEditorPage(
                    seed = page.seed,
                    session = session,
                    onBack = back,
                    onSaved = { exits.clear(); stack = emptyList(); sessionVm.reload() },
                )
                is M3Destination.Account -> {
                val asset = session.asset(page.id)
                    if (asset != null) M3AccountDetailPage(
                        asset = asset,
                        onBack = back,
                        onChanged = { sessionVm.reload(); billVm.loadPage(true); revision++ },
                        onOpenBill = ::openDetail,
                        onAddBill = { id -> editVm.start(session.activeBookId ?: asset.bookId, id); editingAssetId = id; push(M3Destination.Editor) },
                        onRepay = { target ->
                            editVm.start(asset.bookId, tab = EntryTab.TRANSFER)
                            editVm.selectToAsset(target)
                            editingAssetId = null
                            push(M3Destination.Editor)
                        },
                        onTransfer = { id -> editVm.start(session.activeBookId ?: asset.bookId, id, EntryTab.TRANSFER); editingAssetId = id; push(M3Destination.Editor) },
                    ) else if (current) LaunchedEffect(page) { pop() }
                }
                is M3Destination.Detail -> {
                    var displayed by remember(page) { mutableStateOf(BillDetailViewModel.UiState(id = page.id.id, kind = page.id.kind)) }
                    if (detailState.id == page.id.id && detailState.kind == page.id.kind && !detailState.deleted) displayed = detailState
                    M3BillDetail(
                    vm = detailVm, state = displayed, session = session,
                    onBack = back,
                    onEdit = {
                        when (val item = detailState.item) {
                            is LedgerItem.Bill -> editVm.startEdit(item)
                            is LedgerItem.Transfer -> editVm.startEditTransfer(item)
                            null -> editVm.start(session.activeBookId ?: 0L)
                        }
                        push(M3Destination.Editor)
                    },
                    onChanged = { billVm.loadPage(true); revision++; sessionVm.reload() },
                    onOpenBill = { id -> openDetail(LedgerEntryId(LedgerEntryKind.BILL, id)) },
                    )
                }
                is M3Destination.Management -> if (page.name == "借贷") {
                    // 借贷页的「新增」走记一笔，并锁定为债务页签。
                    M3DebtPage(back = back, session = session, onChanged = { billVm.loadPage(true); revision++; sessionVm.reload() },
                        onAdd = { editVm.start(book, tab = EntryTab.DEBT, locked = true); push(M3Destination.Editor) })
                } else M3ManagementPage(
                    route = page.name,
                    bookId = session.activeBookId ?: 0L,
                    onBack = back,
                    onChanged = { billVm.loadPage(true); revision++; sessionVm.reload() },
                    onDetail = { item -> openDetail(item.entryId) },
                    onOpenRoute = { route -> push(M3Destination.Management(route)) },
                    onBudget = { push(M3Destination.Budget) },
                )
                M3Destination.Editor -> M3BillEditor(editVm, editState, session,
                    canSubmit = { editing && !editVm.state.value.saving && !editVm.state.value.done },
                    onCategoryCreated = { sessionVm.refreshChildren() }, onRepeat = { repeatEntry = it }, onBack = ::cancelEditor)
            }
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalM3PageActive provides (active == null)) {
            // 底栏是常驻的：画在分页容器之上，不随页面横滑，只让选中指示条跟随手势。
            M3PageMotion(page = tab, enabled = active == null, modifier = Modifier.fillMaxSize(), onChange = { tab = it },
                dock = { M3BottomNavigation(tab, { tab = it }) }) { page ->
                when (page) {
                    0 -> M3BillHome(
                        vm = billVm, state = billState, bookName = session.activeBook?.name ?: "日常账本",
                        onSwitchTab = { tab = it },
                        onAdd = {
                            val id = session.activeBookId
                            if (id == null) push(M3Destination.Management("账本管理")) else { editVm.start(id); push(M3Destination.Editor) }
                        },
                        onDetail = ::openDetail,
                        onSearch = { push(M3Destination.Management("搜索账单")) },
                        onCalendar = { push(M3Destination.Management("日历")) },
                        onBudget = { push(M3Destination.Budget) },
                    )
                    1 -> {
                        val vm = statsVm
                        if (vm != null) {
                            val state by vm.state.collectAsState()
                            M3StatisticsHome(vm, state, { tab = it }, ::openDetail)
                        }
                    }
                    2 -> {
                        val reimbursements = reimburseVm?.state?.collectAsState()?.value
                        val bookId = session.activeBookId
                        val debt = debtVm?.state?.collectAsState()?.value
                        M3AssetsHome(
                            session = session,
                            payable = debt?.payable ?: 0.0,
                            receivable = debt?.receivable ?: 0.0,
                            pending = reimbursements?.pending?.filterIsInstance<LedgerItem.Bill>()
                                ?.filter { it.bill.bookId == bookId }?.sumOf { it.bill.amount } ?: 0.0,
                            paid = reimbursements?.done?.filterIsInstance<LedgerItem.Bill>()
                                ?.filter { it.bill.bookId == bookId }?.sumOf { it.bill.reimbursementAmount ?: 0.0 } ?: 0.0,
                            onDebt = { push(M3Destination.Management("借贷")) },
                            onSwitchTab = { tab = it },
                            onAdd = { push(M3Destination.NewAccount) },
                            onReimburse = { push(M3Destination.Management("报销")) },
                            onTransfer = { editVm.start(session.activeBookId ?: 0L, tab = EntryTab.TRANSFER); push(M3Destination.Editor) },
                            onAccount = { push(M3Destination.Account(it)) },
                        )
                    }
                    else -> {
                        val state = mineVm?.state?.collectAsState()?.value
                        M3MineHome(
                        bookName = session.activeBook?.name ?: "日常账本",
                        billCount = state?.billCount ?: 0L,
                        days = state?.days ?: 0L,
                        onSwitchTab = { tab = it },
                        onEntry = { push(M3Destination.Management(it)) },
                        )
                    }
                }
            }
            }
            (stack + exits).forEach { entry ->
                androidx.compose.runtime.key(entry) {
                    M3OverlayMotion(entry.origin, entry in stack, appearance.motion, onExited = { exits.remove(entry) }) {
                        val current = stack.lastOrNull() === entry
                        androidx.compose.runtime.CompositionLocalProvider(LocalM3PageActive provides current) {
                            renderPage(entry.page, current)
                        }
                    }
                }
            }
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding()) }
            }
        }
    } } }
}
