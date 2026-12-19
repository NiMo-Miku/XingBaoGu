package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.asset.FundInfo
import com.xingbaogu.core.model.asset.ManualYieldInput
import com.xingbaogu.core.model.asset.SyncTrigger
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.usecase.asset.ManageIncomeBindingUseCase
import com.xingbaogu.domain.usecase.asset.MigrateAccountBillsUseCase
import com.xingbaogu.domain.usecase.asset.ObserveAssetIncomeUseCase
import com.xingbaogu.domain.usecase.asset.RecordManualYieldUseCase
import com.xingbaogu.domain.usecase.asset.SyncFundIncomeUseCase
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import com.xingbaogu.domain.usecase.bill.SaveBillUseCase
import com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import com.xingbaogu.ui.format.label
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/** 账户详情：基本信息、改余额/删除；计息账户显示收益、补录、绑定、同步。 */
@HiltViewModel
class AccountDetailViewModel @Inject constructor(
    private val reference: ManageReferenceDataUseCase,
    private val observeIncome: ObserveAssetIncomeUseCase,
    private val recordYield: RecordManualYieldUseCase,
    private val manageBinding: ManageIncomeBindingUseCase,
    private val syncIncome: SyncFundIncomeUseCase,
    private val migrateBills: MigrateAccountBillsUseCase,
    private val getBills: GetBillsUseCase,
    private val saveBill: SaveBillUseCase,
) : ViewModel() {

    data class UiState(
        val asset: Asset? = null,
        val interest: List<AssetInterest> = emptyList(),
        val fundName: String? = null,
        val fundCode: String? = null,
        val lastSyncTime: Long = 0L,
        val lastSyncDate: String? = null,
        val working: Boolean = false,
        val bills: List<LedgerItem> = emptyList(),
        val nextCursor: LedgerCursor? = null,
        val billsLoading: Boolean = false,
        val migration: AccountMigrationUi? = null,
    )

    /** 迁移入口展开后的候选目标与待确认项；[targets] 已排除当前账户与隐藏账户。 */
    data class AccountMigrationUi(
        val targets: List<Asset> = emptyList(),
        val pending: Asset? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableStateFlow<String?>(null)
    val messages = _messages
    private var incomeJob: Job? = null
    private var billsJob: Job? = null
    private var searchJob: Job? = null
    private var searchGeneration = 0L
    private var accountGeneration = 0L

    data class FundSearchState(
        val query: String = "", val results: List<FundInfo> = emptyList(),
        val loading: Boolean = false, val error: String? = null,
    )
    private val _fundSearch = MutableStateFlow(FundSearchState(results = manageBinding.searchCommonFunds()))
    val fundSearch: StateFlow<FundSearchState> = _fundSearch.asStateFlow()

    fun searchFunds(query: String) {
        searchJob?.cancel()
        val generation = ++searchGeneration
        val local = manageBinding.searchCommonFunds(query)
        _fundSearch.value = FundSearchState(query, local, loading = query.isNotBlank())
        if (query.isBlank()) return
        searchJob = viewModelScope.launch {
            delay(300)
            val result = manageBinding.searchFunds(query)
            if (generation != searchGeneration) return@launch
            _fundSearch.value = when (result) {
                is Result.Success -> FundSearchState(query, result.value)
                is Result.Failure -> FundSearchState(query, local, error = when (result.error) {
                    AppError.NETWORK_DISABLED -> "联网检索需开启网络与行情；仍可选择常用基金或输入代码"
                    else -> "基金检索失败，请稍后重试"
                })
            }
        }
    }

    fun clearFundSearch() { searchFunds("") }

    fun load(asset: Asset) {
        val previous = _state.value.asset
        val changed = previous?.id != asset.id || previous?.bookId != asset.bookId || asset.id == 0L && previous != asset
        if (changed) {
            accountGeneration++
            incomeJob?.cancel()
            billsJob?.cancel()
            clearFundSearch()
            _state.value = _state.value.copy(
                asset = asset, interest = emptyList(), fundName = null, fundCode = null, lastSyncTime = 0L, lastSyncDate = null,
                bills = emptyList(), nextCursor = null, billsLoading = false, working = false,
            )
            if (asset.id > 0L) loadBills(reset = true)
        } else {
            // A stale session emission must not undo an immediately persisted switch or refreshed balance.
            if (asset.updateTime >= previous!!.updateTime) {
                _state.value = _state.value.copy(asset = asset)
                if (previous != asset && asset.id > 0L) loadBills(reset = true)
            }
        }
        if (asset.id <= 0L) return
        incomeJob?.cancel()
        val generation = accountGeneration
        val today = LocalDate.now()
        val start = today.minusDays(30).toString()
        val end = today.plusDays(1).toString()
        incomeJob = viewModelScope.launch {
            observeIncome(asset.id, start, end).collect { r ->
                if (r is Result.Success && generation == accountGeneration) {
                    val d = r.value
                    _state.value = _state.value.copy(
                        interest = d.interest,
                        fundName = d.binding?.fundName,
                        fundCode = d.binding?.fundCode,
                        lastSyncTime = d.binding?.lastSyncTime ?: 0L,
                        lastSyncDate = d.binding?.lastSyncDate,
                    )
                }
            }
        }
    }

    private fun loadBills(reset: Boolean) {
        val a = _state.value.asset ?: return
        val generation = accountGeneration
        val cursor = if (reset) null else _state.value.nextCursor ?: return
        billsJob?.cancel()
        billsJob = viewModelScope.launch {
            if (reset) _state.value = _state.value.copy(bills = emptyList(), nextCursor = null)
            _state.value = _state.value.copy(billsLoading = true)
            val r = getBills(BillQuery(bookId = a.bookId, assetId = a.id, pageSize = 50), cursor)
            if (generation != accountGeneration) return@launch
            when (r) {
                is Result.Success -> {
                    val merged = if (reset) r.value.items else _state.value.bills + r.value.items
                    _state.value = _state.value.copy(bills = merged, nextCursor = r.value.nextCursor, billsLoading = false)
                }
                is Result.Failure -> _state.value = _state.value.copy(billsLoading = false)
            }
        }
    }

    fun loadMoreBills() {
        if (_state.value.nextCursor != null && !_state.value.billsLoading) loadBills(reset = false)
    }

    fun saveProfile(
        name: String, shortName: String?, remark: String?, cardNumber: String?, iconKey: String?,
        type: AssetType, intoTotalAsset: Boolean, isInterestBearing: Boolean, onDone: () -> Unit,
    ) = saveProfile(name, shortName, remark, cardNumber, iconKey, type, intoTotalAsset, isInterestBearing, onDone,
        state.value.asset?.creditLimit, state.value.asset?.billDay, state.value.asset?.repayDay)

    fun saveProfile(
        name: String, shortName: String?, remark: String?, cardNumber: String?, iconKey: String?,
        type: AssetType, intoTotalAsset: Boolean, isInterestBearing: Boolean, onDone: () -> Unit,
        creditLimit: Double?, billDay: Int?, repayDay: Int?,
    ) {
        val a = _state.value.asset ?: return
        viewModelScope.launch {
            val updated = a.copy(
                name = name.trim(), shortName = shortName?.trim()?.ifBlank { null },
                remark = remark?.trim()?.ifBlank { null }, cardNumber = cardNumber?.trim()?.ifBlank { null },
                creditLimit = creditLimit, billDay = billDay, repayDay = repayDay,
                iconUrl = iconKey, type = type, intoTotalAsset = intoTotalAsset,
                groupName = type.label(), isInterestBearing = isInterestBearing, updateTime = System.currentTimeMillis(),
            )
            when (val result = reference.saveAsset(updated)) {
                is Result.Success -> {
                    val saved = if (updated.id == 0L) updated.copy(id = result.value) else updated
                    _messages.value = "已保存"
                    _state.value = _state.value.copy(asset = saved)
                    onDone()
                    load(saved)
                }
                is Result.Failure -> _messages.value = "保存失败"
            }
        }
    }

    fun setBalance(value: Double, onDone: () -> Unit) {
        val a = _state.value.asset ?: return
        if (!value.isFinite() || !a.balance.isFinite() || _state.value.working) return
        val target = balanceCents(value).toDouble()
        if (a.id == 0L) {
            _state.value = _state.value.copy(asset = a.copy(balance = target, updateTime = System.currentTimeMillis()))
            onDone()
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            val delta = adjustmentDelta(a.balance, target)
            if (delta.signum() == 0) {
                _state.value = _state.value.copy(working = false)
                onDone()
                return@launch
            }
            val isIncome = delta.signum() > 0
            val category = adjustmentCategory(if (isIncome) CategoryType.INCOME else CategoryType.EXPENSE, isIncome)
            if (category == null) {
                _messages.value = "更新失败：找不到「其他」分类"
                _state.value = _state.value.copy(working = false)
                return@launch
            }
            val draft = BillDraft(
                bookId = a.bookId, type = if (isIncome) BillType.INCOME else BillType.EXPENSE,
                amount = delta.abs().toDouble(), assetId = a.id,
                parentCategoryId = category.first, childCategoryId = category.second,
                time = System.currentTimeMillis(), remark = "${a.name} 账户余额补齐",
            )
            when (val r = saveBill(draft)) {
                is Result.Success -> {
                    _messages.value = "余额已更新"
                    _state.value = _state.value.copy(asset = a.copy(balance = target, updateTime = System.currentTimeMillis()))
                    onDone()
                }
                is Result.Failure -> _messages.value = "更新失败"
            }
            _state.value = _state.value.copy(working = false)
        }
    }

    private suspend fun adjustmentCategory(categoryType: CategoryType, income: Boolean): Pair<Long, Long>? {
        val parents = (reference.observeParents(categoryType).first() as? Result.Success)?.value ?: return null
        val parent = parents.firstOrNull { it.name == "其他" } ?: return null
        val children = (reference.observeChildren(parent.id, includeHidden = true).first() as? Result.Success)?.value ?: return null
        val child = if (income) children.firstOrNull { it.name == "其他" }
        else children.firstOrNull { it.name == "对账" }
        return child?.let { parent.id to it.id }
    }

    fun delete(onDone: () -> Unit) {
        val a = _state.value.asset ?: return
        viewModelScope.launch {
            when (val ref = reference.assetHasReferences(a.id)) {
                is Result.Success -> if (ref.value) { _messages.value = "该账户已有账单引用，不能删除"; return@launch }
                is Result.Failure -> { _messages.value = "检查引用失败"; return@launch }
            }
            when (reference.deleteAsset(a.id)) {
                is Result.Success -> { _messages.value = "已删除"; onDone() }
                is Result.Failure -> _messages.value = "删除失败"
            }
        }
    }

    fun bindFund(code: String, name: String, onDone: () -> Unit = {}, onSynced: () -> Unit = {}) {
        val a = _state.value.asset ?: return
        if (a.id <= 0L || _state.value.working) return
        val generation = accountGeneration
        _state.value = _state.value.copy(working = true)
        viewModelScope.launch {
            try {
                val fund = when (val resolved = manageBinding.resolveFund(code, name)) {
                    is Result.Success -> resolved.value
                    is Result.Failure -> {
                        if (generation == accountGeneration) _messages.value = if (resolved.error == AppError.UNSUPPORTED_FORMAT)
                            "仅支持绑定按万份收益计息的货币基金" else "无法验证基金，请检查代码和网络设置"
                        return@launch
                    }
                }
                if (generation != accountGeneration) return@launch
                when (val result = manageBinding(a.id, fund.fundCode, fund.fundName, a.isInterestBearing)) {
                    is Result.Success -> {
                        if (generation != accountGeneration) return@launch
                        _state.value = _state.value.copy(fundCode = result.value.fundCode, fundName = result.value.fundName)
                        _messages.value = "已绑定基金，正在刷新收益"
                        onDone()
                        val synced = syncIncome(a.id, SyncTrigger.MANUAL)
                        if (generation == accountGeneration) {
                            _messages.value = if (synced is Result.Success) syncMessage(synced.value, "基金已绑定；")
                                else "基金已绑定；收益刷新失败（检查网络与行情设置）"
                            refreshAsset(a, generation)
                            if (synced is Result.Success) onSynced()
                        }
                    }
                    is Result.Failure -> if (generation == accountGeneration) _messages.value = "绑定失败（检查基金代码）"
                }
            } finally {
                if (generation == accountGeneration) _state.value = _state.value.copy(working = false)
            }
        }
    }

    fun setIncomeEnabled(enabled: Boolean, onDone: () -> Unit = {}) {
        val a = _state.value.asset ?: return
        if (_state.value.working) return
        if (a.id <= 0L) {
            _state.value = _state.value.copy(asset = a.copy(isInterestBearing = enabled))
            onDone()
            return
        }
        val generation = accountGeneration
        _state.value = _state.value.copy(working = true)
        viewModelScope.launch {
            try {
                when (val result = manageBinding.setEnabled(a.id, enabled)) {
                    is Result.Success -> if (generation == accountGeneration) {
                        _state.value = _state.value.copy(asset = result.value)
                        onDone()
                    }
                    is Result.Failure -> if (generation == accountGeneration) _messages.value = "收益同步设置失败"
                }
            } finally {
                if (generation == accountGeneration) _state.value = _state.value.copy(working = false)
            }
        }
    }

    private suspend fun refreshAsset(asset: Asset, generation: Long) {
        val latest = (reference.observeAssets(asset.bookId, includeHidden = true).first() as? Result.Success)
            ?.value?.firstOrNull { it.id == asset.id }
        if (generation == accountGeneration) {
            if (latest != null) _state.value = _state.value.copy(asset = latest)
            loadBills(reset = true)
        }
    }

    fun recordManual(date: String, tenThousandYield: Double, onDone: () -> Unit = {}) {
        val a = _state.value.asset ?: return
        if (a.id <= 0L || _state.value.working) return
        val parsed = runCatching { LocalDate.parse(date) }.getOrNull()
        if (parsed == null || parsed.toString() != date) {
            _messages.value = "日期格式应为 yyyy-MM-dd"; return
        }
        if (!parsed.isBefore(LocalDate.now())) {
            _messages.value = "收益所属日需早于今天（${LocalDate.now()}）"; return
        }
        if (!tenThousandYield.isFinite() || tenThousandYield !in 0.0..5.0) {
            _messages.value = "万份收益需在 0～5 之间"; return
        }
        val generation = accountGeneration
        _state.value = _state.value.copy(working = true)
        viewModelScope.launch {
            try {
                val input = ManualYieldInput(assetId = a.id, date = date, tenThousandYield = tenThousandYield)
                val result = recordYield(input)
                if (generation != accountGeneration) return@launch
                when (result) {
                    is Result.Success -> { _messages.value = "已补录收益"; refreshAsset(a, generation); onDone() }
                    is Result.Failure -> _messages.value = when (result.error) {
                        AppError.CONFLICT -> "该日已有不同的收益记录，或账户状态已变化；未重复入账，请核对已有记录"
                        AppError.VALIDATION -> "补录参数无效，请核对日期和万份收益"
                        else -> "收益保存失败，请稍后重试"
                    }
                }
            } finally {
                if (generation == accountGeneration) _state.value = _state.value.copy(working = false)
            }
        }
    }

    fun sync(onDone: () -> Unit = {}) {
        val a = _state.value.asset ?: return
        if (a.id <= 0L || _state.value.working) return
        val generation = accountGeneration
        _state.value = _state.value.copy(working = true)
        viewModelScope.launch {
            try {
                val result = syncIncome(a.id, SyncTrigger.MANUAL)
                if (generation != accountGeneration) return@launch
                when (result) {
                    is Result.Success -> { _messages.value = syncMessage(result.value); refreshAsset(a, generation); onDone() }
                    is Result.Failure -> _messages.value = "同步失败（需开启网络与行情）"
                }
            } finally {
                if (generation == accountGeneration) _state.value = _state.value.copy(working = false)
            }
        }
    }

    private fun syncMessage(report: com.xingbaogu.core.model.asset.IncomeSyncReport, prefix: String = ""): String {
        val days = report.results.sumOf { it.syncedDays }
        val summary = if (days > 0) "已新增 $days 条收益记录" else "本次暂无新增收益"
        return prefix + summary + when {
            report.warnings.any { it.reason == "EXPIRED_WINDOW" } -> "；超出补算期限，请核对历史收益"
            report.warnings.any { it.reason == "MISSING_YIELD" || it.reason == "INVALID_YIELD" } -> "；部分日期暂无有效行情，稍后重试"
            report.warnings.isNotEmpty() -> "；部分同步失败，请检查网络与行情设置"
            else -> "，已检查至昨天"
        }
    }

    fun consumeMessage() { _messages.value = null }

    /** 打开迁移入口：列出同账本内可接收账单的其他账户。 */
    fun startMigration() {
        val a = _state.value.asset ?: return
        if (a.id <= 0L || _state.value.working) return
        viewModelScope.launch {
            val targets = (reference.observeAssets(a.bookId, includeHidden = true).first() as? Result.Success)
                ?.value?.filter { it.id != a.id && !it.hide }.orEmpty()
            _state.value = _state.value.copy(migration = AccountMigrationUi(targets = targets))
            if (targets.isEmpty()) _messages.value = "同账本里没有其他账户可以接收账单"
        }
    }

    fun chooseMigrationTarget(target: Asset) {
        val current = _state.value.migration ?: return
        if (current.targets.none { it.id == target.id }) return
        _state.value = _state.value.copy(migration = current.copy(pending = target))
    }

    fun cancelMigration() {
        _state.value = _state.value.copy(migration = null)
    }

    fun dismissMigrationConfirm() {
        val current = _state.value.migration ?: return
        _state.value = _state.value.copy(migration = current.copy(pending = null))
    }

    /** 确认迁移：账单与转账整体改挂到 [target]，余额随之搬移。 */
    fun confirmMigration(onDone: () -> Unit = {}) {
        val a = _state.value.asset ?: return
        val target = _state.value.migration?.pending ?: return
        if (a.id <= 0L || _state.value.working) return
        val generation = accountGeneration
        _state.value = _state.value.copy(working = true)
        viewModelScope.launch {
            try {
                when (val result = migrateBills(a.id, target.id)) {
                    is Result.Success -> {
                        if (generation != accountGeneration) return@launch
                        val report = result.value
                        _state.value = _state.value.copy(migration = null)
                        _messages.value = if (report.bills == 0 && report.transfers == 0) "没有可迁移的账单"
                            else "已迁移 ${report.bills} 条账单、${report.transfers} 笔转账到「${target.name}」"
                        refreshAsset(a, generation)
                        onDone()
                    }
                    is Result.Failure -> if (generation == accountGeneration) {
                        _state.value = _state.value.copy(migration = null)
                        _messages.value = when (result.error) {
                            AppError.CONFLICT -> "迁移失败：账户仍开启收益同步，或两账户之间已有转账"
                            AppError.VALIDATION -> "迁移失败：目标账户不属于同一账本"
                            else -> "迁移失败，请稍后重试"
                        }
                    }
                }
            } finally {
                if (generation == accountGeneration) _state.value = _state.value.copy(working = false)
            }
        }
    }
}
