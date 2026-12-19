package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.domain.usecase.statistics.GetLedgerSummaryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** 「我的」页顶部一行：已记账 XX 笔，持续 XX 天（从第一条账单日期到今天）。 */
@HiltViewModel
class MineStatsViewModel @Inject constructor(
    private val getLedgerSummary: GetLedgerSummaryUseCase,
) : ViewModel() {

    data class UiState(
        val bookId: Long = 0L,
        val billCount: Long = 0L,
        val days: Long = 0L,
        val loaded: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var job: Job? = null

    fun bind(bookId: Long) {
        if (bookId == _state.value.bookId && _state.value.loaded) return
        job?.cancel()
        _state.value = UiState(bookId = bookId)
        if (bookId <= 0) return
        job = viewModelScope.launch {
            getLedgerSummary(bookId)
                .catch { emit(Result.Failure(AppError.STORAGE)) }
                .collect { r ->
                    when (r) {
                        is Result.Success -> {
                            val summary = r.value
                            val days = summary.firstBillTime?.let { first ->
                                val firstDay = Instant.ofEpochMilli(first).atZone(ZoneId.systemDefault()).toLocalDate()
                                ChronoUnit.DAYS.between(firstDay, LocalDate.now()) + 1
                            } ?: 0L
                            _state.value = _state.value.copy(
                                billCount = summary.billCount,
                                days = days,
                                loaded = true,
                            )
                        }
                        is Result.Failure -> _state.value = _state.value.copy(loaded = true)
                    }
                }
        }
    }
}
