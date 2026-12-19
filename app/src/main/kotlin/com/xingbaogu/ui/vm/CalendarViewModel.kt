package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.statistics.CalendarMonth
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import com.xingbaogu.domain.usecase.statistics.GetCalendarMonthUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** 日历页：按月观察每日收支聚合，点某日再取该日全部流水。 */
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val calendarMonth: GetCalendarMonthUseCase,
    private val getBills: GetBillsUseCase,
) : ViewModel() {

    data class UiState(
        val bookId: Long = 0L,
        val month: String = YearMonth.now().toString(),
        val data: CalendarMonth? = null,
        val loading: Boolean = true,
        val error: AppError? = null,
        /** 选中日期（ISO）；null 表示未选。 */
        val selectedDate: String? = null,
        val dayItems: List<LedgerItem> = emptyList(),
        val dayLoading: Boolean = false,
        val dayError: AppError? = null,
    )

    private val zone = ZoneId.systemDefault()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var job: Job? = null
    private var dayJob: Job? = null

    fun bind(bookId: Long) {
        val current = _state.value
        if (bookId == current.bookId) return
        job?.cancel()
        dayJob?.cancel()
        _state.value = UiState(bookId = bookId, month = current.month, loading = bookId > 0)
        load()
    }

    fun shiftMonth(delta: Long) {
        val next = YearMonth.parse(_state.value.month).plusMonths(delta).toString()
        // 换月后选中日已不在网格内，一并清掉当日明细
        dayJob?.cancel()
        _state.value = _state.value.copy(
            month = next, selectedDate = null, dayItems = emptyList(),
            dayLoading = false, dayError = null,
        )
        load()
    }

    /** 点日历格：选中则取该日流水；再点同一日取消选中。 */
    fun selectDate(date: LocalDate) {
        val iso = date.toString()
        if (iso == _state.value.selectedDate) {
            clearSelection()
            return
        }
        _state.value = _state.value.copy(
            selectedDate = iso, dayItems = emptyList(), dayLoading = true, dayError = null,
        )
        loadDay(date)
    }

    fun clearSelection() {
        dayJob?.cancel()
        _state.value = _state.value.copy(
            selectedDate = null, dayItems = emptyList(), dayLoading = false, dayError = null,
        )
    }

    /** 账单增删改后刷新：月份聚合与当前选中日的明细一起重取。 */
    fun refresh() {
        load()
        _state.value.selectedDate?.let { iso ->
            runCatching { LocalDate.parse(iso) }.getOrNull()?.let(::loadDay)
        }
    }

    private fun loadDay(date: LocalDate) {
        val bookId = _state.value.bookId
        if (bookId <= 0) return
        dayJob?.cancel()
        dayJob = viewModelScope.launch {
            val range = TimeRange(
                date.atStartOfDay(zone).toInstant().toEpochMilli(),
                date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            )
            val items = mutableListOf<LedgerItem>()
            var cursor: LedgerCursor? = null
            var failure: AppError? = null
            do {
                when (val r = getBills(BillQuery(bookId = bookId, range = range, pageSize = 200), cursor)) {
                    is Result.Success -> {
                        items += r.value.items
                        cursor = r.value.nextCursor
                    }
                    is Result.Failure -> {
                        failure = r.error
                        cursor = null
                    }
                }
            } while (cursor != null)
            _state.value = _state.value.copy(dayItems = items, dayLoading = false, dayError = failure)
        }
    }

    fun load() {
        if (_state.value.bookId <= 0) return
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = _state.value.copy(loading = _state.value.data == null, error = null)
            calendarMonth(_state.value.bookId, _state.value.month, zone.id)
                .catch { emit(Result.Failure(AppError.STORAGE)) }
                .collect { r ->
                    when (r) {
                        is Result.Success -> _state.value = _state.value.copy(data = r.value, loading = false)
                        is Result.Failure -> _state.value = _state.value.copy(loading = false, error = r.error)
                    }
                }
        }
    }
}
