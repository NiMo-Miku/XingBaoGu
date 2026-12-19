package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.asset.SyncTrigger
import com.xingbaogu.domain.repository.IncomeRepository
import com.xingbaogu.domain.usecase.asset.SyncFundIncomeUseCase
import com.xingbaogu.domain.usecase.settings.UpdateSettingsUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 网络与行情：联网开关、行情同步开关和手动同步。 */
@HiltViewModel
class NetworkSettingsViewModel @Inject constructor(
    private val settings: UpdateSettingsUseCase,
    private val syncFundIncome: SyncFundIncomeUseCase,
    private val income: IncomeRepository,
) : ViewModel() {

    data class UiState(
        val enableNetwork: Boolean = false,
        val enableMarketSync: Boolean = false,
        val marketSyncInterval: Int = 24,
        val bindingCount: Int = 0,
        val lastSyncAt: Long? = null,
        val syncing: Boolean = false,
        val notice: String? = null,
        val warnings: List<String> = emptyList(),
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.observeConfig().collect { result ->
                when (result) {
                    is Result.Success -> applyConfig(result.value)
                    is Result.Failure -> _state.value = _state.value.copy(notice = "读取设置失败：${result.error.message()}")
                }
            }
        }
        refreshBindingSummary()
    }

    fun setNetworkEnabled(enabled: Boolean) = save { settings.setNetworkEnabled(enabled) }

    fun setMarketSyncEnabled(enabled: Boolean) = save { settings.setMarketSyncEnabled(enabled) }

    fun setMarketSyncInterval(hours: Int) {
        if (hours <= 0 || hours > 168 || hours == _state.value.marketSyncInterval) return
        save { settings.setMarketSyncInterval(hours) }
    }

    /** 重新进入页面时刷新绑定摘要并清掉上次的提示。 */
    fun refresh() {
        _state.value = _state.value.copy(notice = null, warnings = emptyList())
        refreshBindingSummary()
    }

    /** 手动同步全部自动同步绑定（不受小时限流影响，仍受两个网络开关门控）。 */
    fun syncNow(onSuccess: () -> Unit = {}) {
        if (_state.value.syncing) return
        viewModelScope.launch {
            _state.value = _state.value.copy(syncing = true, notice = null, warnings = emptyList())
            when (val result = syncFundIncome(null, SyncTrigger.MANUAL)) {
                is Result.Success -> {
                    val report = result.value
                    val days = report.results.sumOf { it.syncedDays }
                    val total = report.results.sumOf { it.totalInterest }
                    val text = if (report.results.isEmpty()) {
                        "没有可同步的基金：请先在账户详情 → [编辑] → 收益同步 中绑定基金"
                    } else {
                        "同步完成：${report.results.size} 个账户，$days 天，+¥${String.format(Locale.CHINA, "%.2f", total)}"
                    }
                    val warnings = report.warnings.take(6).map { "${it.date} ${warningLabel(it.reason)}" } +
                        if (report.warnings.size > 6) listOf("另有 ${report.warnings.size - 6} 条告警") else emptyList()
                    _state.value = _state.value.copy(
                        syncing = false,
                        notice = text,
                        warnings = warnings,
                    )
                    onSuccess()
                }
                is Result.Failure -> _state.value = _state.value.copy(
                    syncing = false,
                    notice = when {
                        !_state.value.enableNetwork -> "同步失败：请先打开「允许联网」"
                        !_state.value.enableMarketSync -> "同步失败：请先打开「自动同步基金收益」"
                        else -> "同步失败：${result.error.message()}"
                    },
                )
            }
            refreshBindingSummary()
        }
    }

    private fun save(block: suspend () -> Result<Config>) {
        viewModelScope.launch {
            when (val result = block()) {
                is Result.Success -> {
                    applyConfig(result.value)
                    _state.value = _state.value.copy(notice = null)
                }
                is Result.Failure -> _state.value = _state.value.copy(notice = "设置失败：${result.error.message()}")
            }
        }
    }

    private fun applyConfig(config: Config) {
        _state.value = _state.value.copy(
            enableNetwork = config.enableNetwork,
            enableMarketSync = config.enableMarketSync,
            marketSyncInterval = config.marketSyncInterval,
        )
    }

    private fun refreshBindingSummary() {
        viewModelScope.launch {
            when (val result = income.listAutoSyncBindings()) {
                is Result.Success -> {
                    val list = result.value
                    _state.value = _state.value.copy(
                        bindingCount = list.size,
                        lastSyncAt = list.map { it.lastSyncTime }.filter { it > 0 }.maxOrNull(),
                    )
                }
                is Result.Failure -> Unit
            }
        }
    }

    private fun warningLabel(reason: String): String = when (reason) {
        "MISSING_YIELD" -> "缺少万份收益"
        "INVALID_YIELD" -> "万份收益异常"
        "EXPIRED_WINDOW" -> "超过可补算期限"
        else -> reason
    }
}
