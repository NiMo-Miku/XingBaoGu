package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.DebtKind
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.bill.TransferDraft
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.usecase.bill.SaveBillUseCase
import com.xingbaogu.domain.usecase.bill.SaveTransferUseCase
import com.xingbaogu.domain.usecase.debt.DebtDraft
import com.xingbaogu.domain.usecase.debt.SaveDebtUseCase
import com.xingbaogu.domain.usecase.habit.SuggestAssetUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 记一笔：极简 TUI 输入。金额用文本 + 四则运算（安全求值）。 */
@HiltViewModel
class BillEditViewModel @Inject constructor(
    private val getBills: com.xingbaogu.domain.usecase.bill.GetBillsUseCase,
    private val saveBill: SaveBillUseCase,
    private val saveTransfer: SaveTransferUseCase,
    private val saveDebt: SaveDebtUseCase,
    private val suggestAsset: SuggestAssetUseCase,
    private val reference: com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase,
) : ViewModel() {

    /** 记一笔顶部的页签；编辑既有流水或从借贷页进入时只保留当前一个。 */
    enum class EntryTab(val label: String) {
        EXPENSE("支出"), INCOME("收入"), TRANSFER("转账"), DEBT("债务");

        companion object {
            fun of(type: BillType): EntryTab = if (type == BillType.INCOME) INCOME else EXPENSE
        }
    }

    data class UiState(
        val bookId: Long = 0L,
        val original: BillDraft? = null,
        val originalTransfer: TransferDraft? = null,
        val tab: EntryTab = EntryTab.EXPENSE,
        /** 只保留当前页签：从借贷页「新增」进入时置位，续记时沿用。 */
        val locked: Boolean = false,
        /** 四个页签共用的账户，转账时即转出账户；任一页选定后其余页默认填入。 */
        val assetId: Long? = null,
        val toAssetId: Long? = null,
        val feeText: String = "0",
        val toAmountText: String = "",
        val debtKind: DebtKind = DebtKind.LEND,
        val counterparty: String = "",
        val dueTime: Long? = null,
        val amountText: String = "",
        val paymentParts: Map<Long, Double> = emptyMap(),
        val categoryId: Long? = null,
        val parentId: Long? = null,
        val remark: String = "",
        val tagIds: List<Long> = emptyList(),
        val installments: Int? = null,
        val reimbursable: Boolean = false,
        val time: Long = System.currentTimeMillis(),
        val habitHint: String? = null,
        val saving: Boolean = false,
        val error: String? = null,
        val done: Boolean = false,
    ) {
        /** 收支类型由页签决定；转账和债务页签不记收支，按支出处理。 */
        val type: BillType get() = if (tab == EntryTab.INCOME) BillType.INCOME else BillType.EXPENSE
        val expenseOptions get() = tab == EntryTab.EXPENSE
        /** 顶部只显示当前页签且不能切换：编辑既有流水，或从借贷页进入。 */
        val singleTab: Boolean get() = locked || original != null || originalTransfer != null

        /** 换页签：清掉与页签绑定的分类、报销、组合支付，以及仅由习惯推荐的账户。 */
        fun switchTo(next: EntryTab) = if (tab == next) this else copy(
            tab = next, paymentParts = emptyMap(), parentId = null, categoryId = null, reimbursable = false,
            assetId = assetId.takeIf { habitHint == null }, habitHint = null, error = null,
        )
        fun switchTo(next: BillType) = switchTo(EntryTab.of(next))
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var suggestionJob: Job? = null

    /** 新建记一笔。[assetId] 预选账户；[locked] 为真时顶部只保留 [tab] 一个页签。 */
    fun start(bookId: Long, assetId: Long? = null, tab: EntryTab = EntryTab.EXPENSE, locked: Boolean = false) {
        suggestionJob?.cancel()
        _state.value = UiState(bookId = bookId, assetId = assetId, tab = tab, locked = locked)
    }

    /** 编辑既有转账：把原转账字段灌入表单，保存时按原 id 更新。 */
    fun startEditTransfer(item: com.xingbaogu.core.model.bill.LedgerItem.Transfer) {
        suggestionJob?.cancel()
        val t = item.transfer
        _state.value = UiState(
            bookId = t.bookId,
            originalTransfer = TransferDraft(
                id = t.id, bookId = t.bookId, fromAssetId = t.fromAssetId, toAssetId = t.toAssetId,
                fromAmount = t.fromAmount, toAmount = t.toAmount, serviceCharge = t.serviceCharge,
                time = t.time, remark = t.remark, tagIds = t.tagIds,
            ),
            tagIds = t.tagIds,
            tab = EntryTab.TRANSFER,
            assetId = t.fromAssetId,
            toAssetId = t.toAssetId,
            feeText = trimAmount(t.serviceCharge),
            toAmountText = trimAmount(t.toAmount),
            amountText = trimAmount(t.fromAmount),
            remark = t.remark ?: "",
            time = t.time,
        )
    }

    /** 编辑既有账单：把原账单字段灌入表单，保存时按 editId 更新。 */
    fun startEdit(item: com.xingbaogu.core.model.bill.LedgerItem.Bill) {
        suggestionJob?.cancel()
        val b = item.bill
        _state.value = UiState(
            bookId = b.bookId,
            original = b.toEditDraft(),
            tagIds = b.tagIds,
            tab = EntryTab.of(b.type),
            amountText = trimAmount(b.amount),
            categoryId = b.childCategoryId,
            parentId = b.parentCategoryId,
            assetId = b.assetId, paymentParts = b.paymentParts,
            remark = b.remark ?: "",
            reimbursable = b.type == BillType.EXPENSE && b.reimbursable,
            time = b.time,
        )
    }

    /** 清空表单并重置保存态（退出/返回时调用）。 */
    fun reset() = start(_state.value.bookId)

    /** 切换顶部页签；编辑既有流水或从借贷页进入时锁定为当前页签。 */
    fun setTab(tab: EntryTab) {
        val current = _state.value
        if (current.saving || current.tab == tab || current.singleTab) return
        suggestionJob?.cancel()
        _state.value = current.switchTo(tab).copy(feeText = "0", toAmountText = "")
    }

    fun selectToAsset(id: Long) {
        _state.value = _state.value.copy(toAssetId = id, error = null)
    }

    fun setFeeText(text: String) { _state.value = _state.value.copy(feeText = text, toAmountText = "", error = null) }
    fun setToAmountText(text: String) { _state.value = _state.value.copy(toAmountText = text, error = null) }

    fun appendAmount(ch: String) {
        if (_state.value.paymentParts.isNotEmpty()) return
        val t = _state.value.amountText
        _state.value = _state.value.copy(amountText = t + ch, toAmountText = "", error = null)
    }

    fun backspace() {
        if (_state.value.paymentParts.isNotEmpty()) return
        val t = _state.value.amountText
        _state.value = _state.value.copy(amountText = t.dropLast(1), toAmountText = "", error = null)
    }

    fun clearAmount() { _state.value = _state.value.copy(amountText = "", paymentParts = emptyMap(), toAmountText = "") }

    fun setRemark(text: String) { _state.value = _state.value.copy(remark = text) }

    fun toggleTag(id: Long) {
        val current = _state.value
        if (current.saving || id <= 0L) return
        _state.value = current.copy(tagIds = if (id in current.tagIds) current.tagIds - id else current.tagIds + id)
    }

    fun setReimbursable(value: Boolean) {
        if (_state.value.type == BillType.EXPENSE) _state.value = _state.value.copy(reimbursable = value)
    }

    /** 修改记账日期时间；债务页里早于新借款日的还款日一并清掉。 */
    fun setTime(epoch: Long) {
        _state.value = _state.value.copy(time = epoch, dueTime = _state.value.dueTime?.takeIf { it >= epoch })
    }

    fun setDebtKind(kind: DebtKind) { _state.value = _state.value.copy(debtKind = kind, error = null) }
    fun setCounterparty(text: String) { _state.value = _state.value.copy(counterparty = text, error = null) }
    fun setDueTime(time: Long?) { _state.value = _state.value.copy(dueTime = time, error = null) }

    fun selectCategory(parentId: Long, childId: Long?) {
        val current = _state.value
        if (current.saving) return
        suggestionJob?.cancel()
        val selected = current.copy(
            parentId = parentId, categoryId = childId, habitHint = null,
            assetId = current.assetId.takeIf { current.habitHint == null },
            error = null,
        )
        _state.value = selected
        if (childId == null || selected.assetId != null || selected.original != null) return
        suggestionJob = viewModelScope.launch {
            when (val result = suggestAsset(childId, selected.bookId)) {
                is Result.Success -> {
                    val hint = result.value as? com.xingbaogu.core.model.habit.HabitSuggestion.CategoryAccount ?: return@launch
                    _state.value = _state.value.copy(assetId = hint.assetId, habitHint = "惯性推荐 · 该分类使用 ${hint.useCount} 次")
                }
                is Result.Failure -> _state.value = _state.value.copy(error = "账户推荐失败，请手动选择账户")
            }
        }
    }

    /** 清除当前分类选择，供分类磁贴再次点击脱选。 */
    fun clearCategory(keepParent: Boolean = false) {
        val current = _state.value
        if (current.saving) return
        suggestionJob?.cancel()
        _state.value = current.copy(categoryId = null, parentId = current.parentId.takeIf { keepParent }, habitHint = null, error = null)
    }

    fun assignParts(parts: Map<Long, Double>) {
        val state = _state.value
        if (state.saving || !state.expenseOptions || parts.size < 2 || parts.values.any { !it.isFinite() || it <= 0 }) return
        suggestionJob?.cancel()
        val total = parts.values.fold(java.math.BigDecimal.ZERO) { acc, value -> acc + value.toBigDecimal() }
        _state.value = state.copy(paymentParts = parts.toMap(), assetId = parts.keys.first(), amountText = total.toPlainString(), habitHint = null, error = null)
    }

    /** 选定四个页签共用的账户，同时成为转账的转出账户；转入与之相同则清掉。 */
    fun selectAsset(id: Long) {
        suggestionJob?.cancel()
        _state.value = _state.value.copy(
            assetId = id,
            toAssetId = _state.value.toAssetId?.takeIf { it != id },
            paymentParts = emptyMap(),
            habitHint = null,
            error = null,
        )
    }

    suspend fun recentRemarks(bookId: Long, type: BillType): List<RemarkChoice> {
        val rows = getBills(com.xingbaogu.core.model.bill.BillQuery(bookId = bookId, range = null, pageSize = 100), null)
        if (rows !is Result.Success) return emptyList()
        return rows.value.items.filterIsInstance<com.xingbaogu.core.model.bill.LedgerItem.Bill>()
            .map { it.bill }.filter { it.type == type }.mapNotNull { b ->
                val text = b.remark?.substringBefore("【信贷分期：")?.trim().orEmpty()
                if (text.isEmpty()) null else RemarkChoice(text, b.parentCategoryId, b.childCategoryId)
            }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.distinctBy { it.text }
    }

    data class RemarkChoice(val text: String, val parent: Long, val child: Long?)

    fun addTag(name: String) {
        val book = _state.value.bookId
        viewModelScope.launch {
            val tag = com.xingbaogu.core.model.Tag(name = name.trim(), color = 0, updateTime = System.currentTimeMillis())
            when (val result = reference.saveTag(tag)) {
                is Result.Success -> if (_state.value.bookId == book && result.value !in _state.value.tagIds) toggleTag(result.value)
                is Result.Failure -> _state.value = _state.value.copy(error = result.error.message())
            }
        }
    }

    fun addParent(name: String, refresh: () -> Unit) {
        val type = if (_state.value.type == BillType.INCOME) com.xingbaogu.core.model.enums.CategoryType.INCOME else com.xingbaogu.core.model.enums.CategoryType.EXPENSE
        val parent = ParentCategory(name = name.trim(), type = type, updateTime = System.currentTimeMillis())
        viewModelScope.launch {
            when (val result = reference.saveParent(parent)) {
                is Result.Success -> {
                    selectCategory(result.value, null)
                    refresh()
                }
                is Result.Failure -> _state.value = _state.value.copy(error = result.error.message())
            }
        }
    }

    fun addChild(parent: ParentCategory, name: String, onDone: () -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val child = ChildCategory(parentId = parent.id, name = name.trim(), type = parent.type,
                updateTime = System.currentTimeMillis())
            when (val result = reference.saveChild(child)) {
                is Result.Success -> {
                    onDone()
                    if (_state.value.parentId == parent.id) selectCategory(parent.id, result.value)
                }
                is Result.Failure -> _state.value = _state.value.copy(error = result.error.message())
            }
        }
    }

    fun evaluate(): Double? = SafeExpr.eval(_state.value.amountText)

    fun setInstallments(value: Int?) {
        _state.value = _state.value.copy(installments = value)
    }

    fun save(defaultAssetId: Long?, creditExpense: Boolean? = null) {
        val st = _state.value
        if (st.saving || st.done) return
        if (st.tab == EntryTab.TRANSFER) return saveTransferDraft()
        if (st.tab == EntryTab.DEBT) return saveDebtDraft(defaultAssetId)
        fun fail(text: String) { _state.value = st.copy(error = text) }
        val amount = evaluate() ?: return fail("请输入有效金额或算式")
        if (amount <= 0) return fail("金额需大于 0")
        if (st.bookId <= 0) return fail("请选择账本")
        val parent = st.parentId?.takeIf { it > 0 } ?: return fail("请选择分类")
        val child = st.categoryId
        val asset = (st.assetId ?: defaultAssetId)?.takeIf { it > 0 } ?: return fail("请选择账户")
        val base = st.original ?: BillDraft(bookId = st.bookId, type = st.type, amount = amount,
            assetId = asset, parentCategoryId = parent, childCategoryId = child, time = st.time)
        val remark = if (creditExpense == true && st.expenseOptions) {
            val count = st.installments ?: return fail("请选择分期期数")
            listOf(st.remark, "【信贷分期：${count}期】").filter { it.isNotBlank() }.joinToString("\n")
        } else st.remark
        val draft = base.copy(type = st.type, amount = amount, assetId = asset, paymentParts = st.paymentParts, parentCategoryId = parent,
            childCategoryId = child, time = st.time, remark = remark.ifBlank { null }, tagIds = st.tagIds,
            reimbursable = st.expenseOptions && st.reimbursable)
        suggestionJob?.cancel()
        _state.value = st.copy(saving = true, error = null)
        viewModelScope.launch {
            _state.value = when (val result = saveBill(draft)) {
                is Result.Success -> st.copy(saving = false, done = true, error = null)
                is Result.Failure -> st.copy(saving = false, error = result.error.message())
            }
        }
    }

    private fun saveTransferDraft() {
        val st = _state.value
        if (st.saving || st.done) return
        fun fail(text: String) { _state.value = st.copy(error = text) }
        val from = st.assetId?.takeIf { it > 0 } ?: return fail("请选择转出账户")
        val to = st.toAssetId?.takeIf { it > 0 } ?: return fail("请选择转入账户")
        if (from == to) return fail("转入账户不能与转出账户相同")
        val fromAmount = evaluate() ?: return fail("请输入有效金额或算式")
        if (fromAmount <= 0) return fail("金额需大于 0")
        val fee = st.feeText.trim().toDoubleOrNull() ?: return fail("请输入有效手续费")
        if (fee < 0) return fail("手续费不能小于 0")
        val toAmount = if (st.toAmountText.isBlank()) fromAmount - fee
        else st.toAmountText.trim().toDoubleOrNull() ?: return fail("请输入有效到账金额")
        if (toAmount <= 0) return fail("到账金额需大于 0")
        if (st.bookId <= 0) return fail("请选择账本")
        val draft = (st.originalTransfer ?: TransferDraft(
            bookId = st.bookId, fromAssetId = from, toAssetId = to, fromAmount = fromAmount,
            toAmount = toAmount, serviceCharge = fee, time = st.time,
        )).copy(
            bookId = st.bookId, fromAssetId = from, toAssetId = to, fromAmount = fromAmount,
            toAmount = toAmount, serviceCharge = fee, time = st.time, remark = st.remark.ifBlank { null }, tagIds = st.tagIds,
        )
        suggestionJob?.cancel()
        _state.value = st.copy(saving = true, error = null)
        viewModelScope.launch {
            _state.value = when (val result = saveTransfer(draft)) {
                is Result.Success -> st.copy(saving = false, done = true, error = null)
                is Result.Failure -> st.copy(saving = false, error = result.error.message())
            }
        }
    }

    /** 债务页签只新建借贷；写入走事务型用例，本金账单与余额联动在领域层完成。 */
    private fun saveDebtDraft(noneAssetId: Long?) {
        val st = _state.value
        if (st.saving || st.done) return
        fun fail(text: String) { _state.value = st.copy(error = text) }
        val amount = evaluate() ?: return fail("请输入有效金额或算式")
        if (amount <= 0) return fail("金额需大于 0")
        if (st.bookId <= 0) return fail("请选择账本")
        if (st.counterparty.isBlank()) return fail("请填写对方")
        // 债务必须落到真实账户，不像收支那样回退到「无账户」。
        val asset = st.assetId?.takeIf { it > 0 && it != noneAssetId } ?: return fail("请选择账户")
        val due = st.dueTime
        if (due != null && due < st.time) return fail("还款日不能早于借款日")
        val draft = DebtDraft(
            st.bookId, st.debtKind, st.counterparty.trim(), amount, st.time, due, asset, st.remark.ifBlank { null },
        )
        suggestionJob?.cancel()
        _state.value = st.copy(saving = true, error = null)
        viewModelScope.launch {
            _state.value = when (val result = saveDebt(draft)) {
                is Result.Success -> st.copy(saving = false, done = true, error = null)
                is Result.Failure -> st.copy(saving = false, error = result.error.message())
            }
        }
    }

    private fun trimAmount(v: Double): String {
        val s = String.format(java.util.Locale.CHINA, "%.2f", v)
        return s.trimEnd('0').trimEnd('.')
    }
}

/** 安全四则运算求值器（不用 eval，不引入脚本引擎）。 */
object SafeExpr {
    fun eval(expr: String): Double? {
        if (expr.isBlank()) return null
        val normalized = expr.replace('×', '*').replace('÷', '/').replace('−', '-')
        return runCatching { Parser(normalized).parse() }.getOrNull()?.takeIf { it.isFinite() }
    }

    private class Parser(private val s: String) {
        private var i = 0
        fun parse(): Double {
            val v = expr()
            skip()
            require(i >= s.length) { "trailing" }
            return v
        }
        private fun expr(): Double {
            var v = term()
            while (true) {
                skip()
                when {
                    peek('+') -> { i++; v += term() }
                    peek('-') -> { i++; v -= term() }
                    else -> return v
                }
            }
        }
        private fun term(): Double {
            var v = factor()
            while (true) {
                skip()
                when {
                    peek('*') -> { i++; v *= factor() }
                    peek('/') -> { i++; v /= factor() }
                    else -> return v
                }
            }
        }
        private fun factor(): Double {
            skip()
            if (peek('(')) { i++; val v = expr(); skip(); require(peek(')')); i++; return v }
            if (peek('-')) { i++; return -factor() }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start) { "number" }
            return s.substring(start, i).toDouble()
        }
        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun peek(c: Char) = i < s.length && s[i] == c
    }
}
