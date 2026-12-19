package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import com.xingbaogu.domain.usecase.bill.REIMBURSEMENT_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.REIMBURSEMENT_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.ReimburseBillUseCase
import com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 报销页顶部磁贴汇总：待报销总额、已报销总额，以及已报销中超出原账单的部分。 */
internal data class ReimburseSummary(
    val pending: Double,
    val done: Double,
    val excess: Double,
) {
    val hasExcess: Boolean get() = excess > 0.0
}

internal fun reimburseSummary(pending: List<LedgerItem>, done: List<LedgerItem>): ReimburseSummary {
    val pendingBills = pending.filterIsInstance<LedgerItem.Bill>()
    val doneBills = done.filterIsInstance<LedgerItem.Bill>()
    return ReimburseSummary(
        pending = pendingBills.sumOf { it.bill.amount },
        done = doneBills.sumOf { it.bill.reimbursementAmount ?: 0.0 },
        excess = doneBills.sumOf { maxOf(0.0, (it.bill.reimbursementAmount ?: 0.0) - it.bill.amount) },
    )
}

/** 报销页：可报销 / 已报销两个完整列表，并对可报销账单执行报销。 */
@HiltViewModel
class ReimburseViewModel @Inject constructor(
    private val getBills: GetBillsUseCase,
    private val reimburse: ReimburseBillUseCase,
    private val reference: ManageReferenceDataUseCase,
) : ViewModel() {

    data class UiState(
        val bookId: Long = 0L,
        val pending: List<LedgerItem> = emptyList(),
        val done: List<LedgerItem> = emptyList(),
        val loading: Boolean = true,
        val working: Boolean = false,
        val error: AppError? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()
    private var loadJob: Job? = null

    fun bind(bookId: Long) {
        if (bookId <= 0) return
        if (bookId == _state.value.bookId) {
            load()
            return
        }
        loadJob?.cancel()
        _state.value = UiState(bookId = bookId, loading = true)
        load()
    }

    fun load() {
        val bookId = _state.value.bookId
        if (bookId <= 0) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val expenseQuery = BillQuery(bookId = bookId, type = LedgerDisplayType.EXPENSE, pageSize = 200)
            when (val pending = loadAll(expenseQuery.copy(reimbursableOnly = true))) {
                is Result.Failure -> finishLoad(bookId, pending.error)
                is Result.Success -> when (val done = loadAll(expenseQuery.copy(reimbursedOnly = true))) {
                    is Result.Failure -> finishLoad(bookId, done.error)
                    is Result.Success -> if (_state.value.bookId == bookId) {
                        _state.value = _state.value.copy(
                            pending = pending.value.filterIsInstance<LedgerItem.Bill>().filter { !it.bill.reimbursed },
                            done = done.value.filterIsInstance<LedgerItem.Bill>().filter { it.bill.reimbursed },
                            loading = false,
                            error = null,
                        )
                    }
                }
            }
        }
    }

    private suspend fun loadAll(query: BillQuery): Result<List<LedgerItem>> {
        val items = mutableListOf<LedgerItem>()
        var cursor: LedgerCursor? = null
        while (true) {
            when (val page = getBills(query, cursor)) {
                is Result.Failure -> return Result.Failure(page.error)
                is Result.Success -> {
                    items += page.value.items
                    val next = page.value.nextCursor ?: return Result.Success(items)
                    if (next == cursor) return Result.Failure(AppError.CONFLICT)
                    cursor = next
                }
            }
        }
    }

    private fun finishLoad(bookId: Long, error: AppError) {
        if (_state.value.bookId == bookId) _state.value = _state.value.copy(loading = false, error = error)
    }

    /** 查找隐藏的系统报销分类；写入仍由事务型领域用例执行。 */
    fun doReimburse(billId: Long, amount: Double, targetAssetId: Long, onSuccess: () -> Unit = {}) {
        if (_state.value.working || _state.value.bookId <= 0) return
        val bookId = _state.value.bookId
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            try {
                val parentsResult = reference.observeParents(CategoryType.INCOME, includeHidden = true).first()
                val parents = when (parentsResult) {
                    is Result.Success -> parentsResult.value
                    is Result.Failure -> {
                        _messages.value = parentsResult.error.message()
                        return@launch
                    }
                }
                val parent = parents.singleOrNull {
                    it.hide && it.type == CategoryType.INCOME && it.name == REIMBURSEMENT_CATEGORY_NAME
                }
                if (parent == null) {
                    _messages.value = "缺少系统报销分类，请刷新账本数据"
                    return@launch
                }
                val childrenResult = reference.observeChildren(parent.id, includeHidden = true).first()
                val children = when (childrenResult) {
                    is Result.Success -> childrenResult.value
                    is Result.Failure -> {
                        _messages.value = childrenResult.error.message()
                        return@launch
                    }
                }
                val child = children.singleOrNull {
                    it.hide && it.type == CategoryType.INCOME && it.parentId == parent.id &&
                        it.name == REIMBURSEMENT_CATEGORY_CHILD_NAME
                }
                if (child == null) {
                    _messages.value = "缺少系统报销子分类，请刷新账本数据"
                    return@launch
                }
                when (val result = reimburse(billId, amount, targetAssetId, parent.id, child.id)) {
                    is Result.Success -> {
                        if (_state.value.bookId == bookId) {
                            _messages.value = "报销成功"
                            onSuccess()
                            load()
                        }
                    }
                    is Result.Failure -> _messages.value = result.error.message()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _messages.value = "报销操作失败，请重试"
            } finally {
                if (_state.value.bookId == bookId) _state.value = _state.value.copy(working = false)
            }
        }
    }

    fun consumeMessage() { _messages.value = null }
}
