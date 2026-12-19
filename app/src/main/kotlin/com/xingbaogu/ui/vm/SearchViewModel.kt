package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 搜索账单：按关键词查询当前账本账单。 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val getBills: GetBillsUseCase,
) : ViewModel() {

    data class UiState(
        val bookId: Long = 0L,
        val keyword: String = "",
        val items: List<LedgerItem> = emptyList(),
        val searching: Boolean = false,
        val error: AppError? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var job: Job? = null
    private var requestId = 0L

    fun bind(bookId: Long) {
        if (_state.value.bookId == bookId) return
        job?.cancel()
        requestId++
        _state.value = _state.value.copy(bookId = bookId, items = emptyList(), searching = false, error = null)
        if (_state.value.keyword.isNotBlank()) search(_state.value.keyword)
    }

    fun search(keyword: String) {
        val normalized = keyword.trim()
        val request = ++requestId
        _state.value = _state.value.copy(keyword = keyword)
        job?.cancel()
        if (normalized.isBlank() || _state.value.bookId <= 0) {
            _state.value = _state.value.copy(items = emptyList(), searching = false)
            return
        }
        job = viewModelScope.launch {
            val bookId = _state.value.bookId
            _state.value = _state.value.copy(searching = true, error = null)
            val query = BillQuery(bookId = bookId, keyword = normalized, pageSize = 100)
            when (val r = getBills(query)) {
                is Result.Success -> if (request == requestId) _state.value = _state.value.copy(items = r.value.items, searching = false)
                is Result.Failure -> if (request == requestId) _state.value = _state.value.copy(searching = false, error = r.error)
            }
        }
    }
}
