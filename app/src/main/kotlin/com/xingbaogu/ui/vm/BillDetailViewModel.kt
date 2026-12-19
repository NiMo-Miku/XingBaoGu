package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.domain.usecase.bill.SaveBillUseCase
import com.xingbaogu.domain.usecase.bill.DeleteBillUseCase
import com.xingbaogu.domain.usecase.bill.GetBillDetailUseCase
import com.xingbaogu.domain.usecase.bill.UndoDeleteUseCase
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
import kotlinx.coroutines.flow.firstOrNull
import com.xingbaogu.core.model.bill.UndoToken

/** 账单详情：观察单条账单/转账，支持删除。 */
@HiltViewModel
class BillDetailViewModel @Inject constructor(
    private val getDetail: GetBillDetailUseCase,
    private val deleteBill: DeleteBillUseCase,
    private val undoDelete: UndoDeleteUseCase,
    private val saveBill: SaveBillUseCase,
    private val refundBill: com.xingbaogu.domain.usecase.bill.RefundBillUseCase,
    private val reference: com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase,
) : ViewModel() {
    var working: Boolean = false
        private set

    data class UiState(
        val id: Long = 0L,
        val kind: LedgerEntryKind = LedgerEntryKind.BILL,
        val item: LedgerItem? = null,
        val loading: Boolean = true,
        val error: AppError? = null,
        val notFound: Boolean = false,
        val deleted: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var job: Job? = null
    private var lastUndo: UndoToken? = null

    fun open(id: Long, kind: LedgerEntryKind = LedgerEntryKind.BILL) {
        if (id == _state.value.id && kind == _state.value.kind && _state.value.item != null && !_state.value.deleted) return
        job?.cancel()
        _state.value = UiState(id = id, kind = kind, loading = true)
        job = viewModelScope.launch {
            getDetail(LedgerEntryId(kind, id))
                .catch { emit(Result.Failure(AppError.STORAGE)) }
                .collect { r ->
                    when (r) {
                        is Result.Success -> {
                            val item = r.value
                            _state.value = _state.value.copy(item = item, loading = false, notFound = item == null)
                        }
                        is Result.Failure -> _state.value = _state.value.copy(loading = false, error = r.error)
                    }
                }
        }
    }

    /** 就地改账户。 */
    fun changeAsset(newAssetId: Long) {
        val item = _state.value.item as? LedgerItem.Bill ?: return
        if (item.bill.paymentParts.isNotEmpty() || newAssetId == item.bill.assetId) return
        persist(item) { it.copy(assetId = newAssetId) }
    }

    /** 就地改备注。 */
    fun changeRemark(text: String) {
        val item = _state.value.item as? LedgerItem.Bill ?: return
        persist(item) { it.copy(remark = text.ifBlank { null }) }
    }

    /** 就地改时间。 */
    fun changeTime(epoch: Long) {
        val item = _state.value.item as? LedgerItem.Bill ?: return
        persist(item) { it.copy(time = epoch) }
    }

    private fun persist(item: LedgerItem.Bill, transform: (BillDraft) -> BillDraft) {
        viewModelScope.launch {
            when (val r = saveBill(transform(item.bill.toEditDraft()))) {
                is Result.Success -> _messages.tryEmit("已更新")
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }

    fun delete() {
        val st = _state.value
        val item = st.item ?: return
        viewModelScope.launch {
            when (val r = deleteBill(item.entryId)) {
                is Result.Success -> { lastUndo = r.value; _state.value = _state.value.copy(deleted = true) }
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }

    /** 给当前支出记一笔退款；[targetAssetId] 为 null 时退回原账户。 */
    fun refund(amount: Double, targetAssetId: Long?, onDone: () -> Unit = {}) {
        val item = _state.value.item as? LedgerItem.Bill ?: return
        if (working || amount <= 0.0) return
        working = true
        viewModelScope.launch {
            try {
                val category = systemCategory(
                    com.xingbaogu.core.model.enums.CategoryType.INCOME,
                    com.xingbaogu.domain.usecase.bill.REFUND_CATEGORY_NAME,
                    com.xingbaogu.domain.usecase.bill.REFUND_CATEGORY_CHILD_NAME,
                )
                if (category == null) {
                    _messages.tryEmit("缺少系统退款分类，请刷新账本数据")
                } else when (val r = refundBill(item.bill.id, amount, targetAssetId, category.first, category.second)) {
                    is Result.Success -> { _messages.tryEmit("已退款"); onDone() }
                    is Result.Failure -> _messages.tryEmit(r.error.message())
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _messages.tryEmit(error.message?.takeIf { it.isNotBlank() } ?: "退款失败，请重试")
            } finally {
                working = false
            }
        }
    }

    /** 查找隐藏的系统分类（父, 子）；写入仍由事务型领域用例执行。 */
    private suspend fun systemCategory(
        type: com.xingbaogu.core.model.enums.CategoryType,
        parentName: String,
        childName: String,
    ): Pair<Long, Long>? {
        val parent = (reference.observeParents(type, includeHidden = true).firstOrNull() as? Result.Success)
            ?.value?.singleOrNull { it.hide && it.type == type && it.name == parentName } ?: return null
        val child = (reference.observeChildren(parent.id, includeHidden = true).firstOrNull() as? Result.Success)
            ?.value?.singleOrNull { it.hide && it.type == type && it.parentId == parent.id && it.name == childName } ?: return null
        return parent.id to child.id
    }

    fun undo() {
        val token = lastUndo ?: return
        viewModelScope.launch {
            when (val r = undoDelete(token)) {
                is Result.Success -> { lastUndo = null; _messages.tryEmit("已撤销删除"); open(_state.value.id, _state.value.kind) }
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }
}

/** 两个编辑入口均保留表单未展示的标签、附件、币种及统计设置。 */
internal fun com.xingbaogu.core.model.Bill.toEditDraft() = BillDraft(
        id = id, bookId = bookId, type = type, amount = amount, assetId = assetId, paymentParts = paymentParts,
        parentCategoryId = parentCategoryId, childCategoryId = childCategoryId, time = time,
        remark = remark, tagIds = tagIds, imagePath = imagePath, currencyInfo = currencyInfo,
        currencyAmount = currencyAmount, currencyRate = currencyRate,
        excludeFromBudget = excludeFromBudget, excludeFromTotal = excludeFromTotal,
        reimbursable = type == com.xingbaogu.core.model.enums.BillType.EXPENSE && reimbursable, poiAddress = poiAddress,
    )
