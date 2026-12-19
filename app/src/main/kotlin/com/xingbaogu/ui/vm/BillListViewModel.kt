package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.bill.UndoToken
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsDimension
import com.xingbaogu.core.model.statistics.StatisticsQuery
import com.xingbaogu.domain.usecase.bill.DeleteBillUseCase
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import com.xingbaogu.domain.usecase.bill.UndoDeleteUseCase
import com.xingbaogu.domain.usecase.statistics.GetStatisticsUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** 首页：月度汇总 + 按日分组流水分页 + 删除撤销。首页不含分类构成。 */
@HiltViewModel
class BillListViewModel @Inject constructor(
    private val getBills: GetBillsUseCase,
    private val statistics: GetStatisticsUseCase,
    private val deleteBill: DeleteBillUseCase,
    private val undoDelete: UndoDeleteUseCase,
) : ViewModel() {

    data class UiState(
        val bookId: Long = 0L,
        val month: String = YearMonth.now().toString(),
        val visibleMonth: String = YearMonth.now().toString(),
        val items: List<LedgerItem> = emptyList(),
        val stats: StatisticsData? = null,
        val nextCursor: LedgerCursor? = null,
        val loading: Boolean = true,
        val loadingMore: Boolean = false,
        val error: AppError? = null,
        val undoToken: UndoToken? = null,
        val undoMessage: String? = null,
    )

    private val zone = ZoneId.systemDefault()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    private var loadJob: Job? = null
    private var statsJob: Job? = null

    fun bind(bookId: Long) {
        val current = _state.value
        if (bookId == current.bookId) return
        loadJob?.cancel()
        statsJob?.cancel()
        _state.value = UiState(
            bookId = bookId, month = current.month, visibleMonth = current.visibleMonth, loading = bookId > 0,
        )
        loadPage(refresh = true)
        observeStats()
    }

    fun changeMonth(month: String) {
        if (month == _state.value.month) return
        _state.value = _state.value.copy(month = month, stats = null)
        loadPage(refresh = true)
        observeStats()
    }

    fun shiftMonth(delta: Long) {
        val next = YearMonth.parse(_state.value.month).plusMonths(delta).toString()
        changeMonth(next)
    }

    /** 流水滚动时由 UI 上报当前顶部可见月；变化时刷新该月概览统计。 */
    fun onVisibleMonthChanged(month: String) {
        if (month == _state.value.month) return
        _state.value = _state.value.copy(month = month, visibleMonth = month, stats = null)
        observeStats()
    }

    private fun monthRange(): TimeRange? {
        val ym = runCatching { YearMonth.parse(_state.value.month) }.getOrNull() ?: return null
        val start = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return TimeRange(start, end)
    }

    fun loadPage(refresh: Boolean) {
        if (_state.value.bookId <= 0) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val cursor = if (refresh) null else _state.value.nextCursor
            _state.value = _state.value.copy(
                loading = refresh && _state.value.items.isEmpty(),
                loadingMore = !refresh,
                error = null,
            )
            val query = BillQuery(
                bookId = _state.value.bookId,
                range = null,   // 不限月份：从最新往前无限分页，按日分组
                pageSize = 50,   // 每页 50 条，快滚到底懒加载下一页
            )
            when (val r = getBills(query, cursor)) {
                is Result.Success -> {
                    val merged = if (refresh) r.value.items else _state.value.items + r.value.items
                    _state.value = _state.value.copy(
                        items = merged,
                        nextCursor = r.value.nextCursor,
                        loading = false,
                        loadingMore = false,
                        error = null,
                    )
                }
                is Result.Failure -> _state.value = _state.value.copy(
                    loading = false, loadingMore = false, error = r.error,
                )
            }
        }
    }

    fun loadMore() {
        if (_state.value.nextCursor != null && !_state.value.loadingMore) loadPage(refresh = false)
    }

    private fun observeStats() {
        if (_state.value.bookId <= 0) return
        val range = monthRange() ?: return
        statsJob?.cancel()
        statsJob = viewModelScope.launch {
            val requestedBookId = _state.value.bookId
            val requestedMonth = _state.value.month
            statistics(StatisticsQuery(requestedBookId, zone.id, range, StatisticsDimension.EXPENSE))
                .map { it }
                .catch { emit(Result.Failure(AppError.STORAGE)) }
                .collect { r ->
                    if (r is Result.Success && _state.value.bookId == requestedBookId && _state.value.month == requestedMonth) {
                        _state.value = _state.value.copy(stats = r.value)
                    }
                }
        }
    }

    fun delete(item: LedgerItem) {
        viewModelScope.launch {
            when (val r = deleteBill(item.entryId)) {
                is Result.Success -> {
                    _state.value = _state.value.copy(undoToken = r.value, undoMessage = "已删除")
                    _state.value = _state.value.copy(items = _state.value.items.filter { it.entryId != item.entryId })
                    observeStats()
                }
                is Result.Failure -> _messages.value = errorText(r.error)
            }
        }
    }

    fun undoDelete() {
        val token = _state.value.undoToken ?: return
        viewModelScope.launch {
            when (val r = undoDelete(token)) {
                is Result.Success -> {
                    _state.value = _state.value.copy(undoToken = null, undoMessage = null)
                    loadPage(refresh = true); observeStats()
                    _messages.value = "已撤销删除"
                }
                is Result.Failure -> _messages.value = errorText(r.error)
            }
        }
    }

    fun consumeMessage() { _messages.value = null }

    fun consumeUndoBar() { _state.value = _state.value.copy(undoToken = null, undoMessage = null) }

    private fun errorText(error: AppError): String = error.message()
}
