package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.DebtDetail
import com.xingbaogu.core.model.DebtKind
import com.xingbaogu.domain.repository.DebtRepository
import com.xingbaogu.domain.usecase.debt.DeleteDebtUseCase
import com.xingbaogu.domain.usecase.debt.RecordDebtRepaymentUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** 借贷页：按账本观察借贷与还款；写入交给事务型用例，余额联动在领域层完成。新建借贷走记一笔的债务页签。 */
@HiltViewModel
class DebtViewModel @Inject constructor(
    private val debts: DebtRepository,
    private val recordRepayment: RecordDebtRepaymentUseCase,
    private val deleteDebt: DeleteDebtUseCase,
) : ViewModel() {

    data class UiState(
        val bookId: Long = 0L,
        val loading: Boolean = true,
        val items: List<DebtDetail> = emptyList(),
        val working: Boolean = false,
    ) {
        /** 未还清部分：借出为应收，借入为应付。 */
        val receivable: Double get() = open(DebtKind.LEND).sumOf { it.debt.remaining }
        val payable: Double get() = open(DebtKind.BORROW).sumOf { it.debt.remaining }
        fun open(kind: DebtKind): List<DebtDetail> = items.filter { it.debt.kind == kind && !it.debt.settled }
        fun settled(): List<DebtDetail> = items.filter { it.debt.settled }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var job: Job? = null

    fun bind(bookId: Long) {
        if (bookId <= 0L || _state.value.bookId == bookId) return
        job?.cancel()
        _state.value = UiState(bookId = bookId, loading = true)
        job = viewModelScope.launch {
            debts.observeDebts(bookId)
                .catch { _state.value = _state.value.copy(loading = false) }
                .collect { r ->
                    when (r) {
                        is Result.Success -> _state.value = _state.value.copy(items = r.value, loading = false)
                        is Result.Failure -> _state.value = _state.value.copy(loading = false)
                    }
                }
        }
    }

    fun repay(debtId: Long, amount: Double, time: Long, assetId: Long, note: String?, onDone: () -> Unit = {}) =
        run("已记还款", onDone) { recordRepayment(debtId, amount, time, assetId, note?.takeIf(String::isNotBlank)) }

    fun delete(id: Long, onDone: () -> Unit = {}) = run("已删除借贷", onDone) { deleteDebt(id) }

    private fun run(successText: String, onDone: () -> Unit, block: suspend () -> Result<*>) {
        if (_state.value.working) return
        _state.value = _state.value.copy(working = true)
        viewModelScope.launch {
            try {
                when (val r = block()) {
                    is Result.Success -> { _messages.tryEmit(successText); onDone() }
                    is Result.Failure -> _messages.tryEmit(r.error.message())
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _messages.tryEmit(error.message?.takeIf(String::isNotBlank) ?: "操作失败，请重试")
            } finally {
                _state.value = _state.value.copy(working = false)
            }
        }
    }
}
