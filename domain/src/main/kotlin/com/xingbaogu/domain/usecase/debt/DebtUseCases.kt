package com.xingbaogu.domain.usecase.debt

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.Debt
import com.xingbaogu.core.model.DebtKind
import com.xingbaogu.core.model.DebtRepayment
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.bill.DEBT_BORROW_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_BORROW_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_LEND_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_LEND_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_IN_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_IN_CATEGORY_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_OUT_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.DEBT_REPAY_OUT_CATEGORY_NAME
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict

/** 新建借贷的输入。 */
public data class DebtDraft(
    public val bookId: Long,
    public val kind: DebtKind,
    public val counterparty: String,
    public val amount: Double,
    public val time: Long,
    public val dueTime: Long?,
    public val assetId: Long,
    public val note: String? = null,
)

/**
 * 新建一笔借贷：借出时钱从关联账户出去，借入时钱进关联账户。
 * 本金通过一笔「不计收支」的账单联动余额，挂在隐藏的借出/借入分类上，所以不影响收支统计。
 */
public class SaveDebtUseCase(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(draft: DebtDraft): Result<Long> = dispatchers.ledgerCall {
        require(draft.bookId > 0 && draft.assetId > 0)
        require(draft.counterparty.isNotBlank() && draft.amount.isFinite() && draft.amount > 0.0) { "请填写对方和大于 0 的金额" }
        require(draft.dueTime == null || draft.dueTime >= draft.time) { "还款日不能早于借款日" }
        ledger.inTransaction {
            val asset = findAsset(draft.assetId) ?: ledgerConflict()
            require(asset.bookId == draft.bookId && !asset.hide) { "账户必须属于当前账本且可见" }
            val timestamp = now()
            val parentName = if (draft.kind == DebtKind.LEND) DEBT_LEND_CATEGORY_NAME else DEBT_BORROW_CATEGORY_NAME
            val childName = if (draft.kind == DebtKind.LEND) DEBT_LEND_CATEGORY_CHILD_NAME else DEBT_BORROW_CATEGORY_CHILD_NAME
            val type = if (draft.kind == DebtKind.LEND) CategoryType.EXPENSE else CategoryType.INCOME
            val category = findHiddenCategory(type, parentName, childName) ?: throw LedgerFailure(AppError.CONFLICT)
            val title = if (draft.kind == DebtKind.LEND) "借出给${draft.counterparty}" else "向${draft.counterparty}借入"
            val bill = Bill(
                bookId = draft.bookId,
                type = if (draft.kind == DebtKind.LEND) BillType.EXPENSE else BillType.INCOME,
                amount = draft.amount,
                assetId = draft.assetId,
                parentCategoryId = category.first,
                childCategoryId = category.second,
                time = draft.time,
                remark = title,
                createTime = timestamp,
                updateTime = timestamp,
                excludeFromTotal = true,
                excludeFromBudget = true,
            )
            val billId = insertBill(bill)
            val delta = if (draft.kind == DebtKind.LEND) -draft.amount else draft.amount
            adjustBalance(draft.assetId, delta, timestamp)
            val debt = Debt(
                bookId = draft.bookId, kind = draft.kind, counterparty = draft.counterparty.trim(), amount = draft.amount,
                time = draft.time, dueTime = draft.dueTime, assetId = draft.assetId, note = draft.note?.takeIf(String::isNotBlank),
                billId = billId, updateTime = timestamp,
            )
            insertDebt(debt)
        }
    }
}

/**
 * 给一笔借贷记还款：借出的收回进账户，借入的归还从账户出。
 * 还款同样生成一笔不计收支的账单，并把累计已还金额回写到借贷记录。
 */
public class RecordDebtRepaymentUseCase(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(debtId: Long, amount: Double, time: Long, assetId: Long, note: String? = null): Result<Unit> =
        dispatchers.ledgerCall {
            require(debtId > 0 && amount.isFinite() && amount > 0.0 && assetId > 0)
            ledger.inTransaction {
                val debt = findDebt(debtId) ?: ledgerConflict()
                require(amount <= debt.remaining) { "还款金额不能超过未还金额" }
                val asset = findAsset(assetId) ?: ledgerConflict()
                require(asset.bookId == debt.bookId && !asset.hide) { "账户必须属于当前账本且可见" }
                val timestamp = now()
                val lend = debt.kind == DebtKind.LEND
                val type = if (lend) CategoryType.INCOME else CategoryType.EXPENSE
                val category = findHiddenCategory(
                    type,
                    if (lend) DEBT_REPAY_IN_CATEGORY_NAME else DEBT_REPAY_OUT_CATEGORY_NAME,
                    if (lend) DEBT_REPAY_IN_CATEGORY_CHILD_NAME else DEBT_REPAY_OUT_CATEGORY_CHILD_NAME,
                ) ?: throw LedgerFailure(AppError.CONFLICT)
                val title = if (lend) "${debt.counterparty}还款" else "还给${debt.counterparty}"
                val bill = Bill(
                    bookId = debt.bookId,
                    type = if (lend) BillType.INCOME else BillType.EXPENSE,
                    amount = amount,
                    assetId = assetId,
                    parentCategoryId = category.first,
                    childCategoryId = category.second,
                    time = time,
                    remark = title,
                    createTime = timestamp,
                    updateTime = timestamp,
                    excludeFromTotal = true,
                    excludeFromBudget = true,
                )
                val billId = insertBill(bill)
                adjustBalance(assetId, if (lend) amount else -amount, timestamp)
                insertRepayment(DebtRepayment(debtId = debt.id, amount = amount, time = time, assetId = assetId, billId = billId, note = note))
                updateDebt(debt.copy(repaid = debt.repaid + amount, updateTime = timestamp))
            }
        }
}

/** 删除一笔借贷：连同它全部还款与关联账单一起删除，并反向回滚账户余额。 */
public class DeleteDebtUseCase(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(debtId: Long): Result<Unit> = dispatchers.ledgerCall {
        require(debtId > 0)
        ledger.inTransaction {
            val debt = findDebt(debtId) ?: ledgerConflict()
            val timestamp = now()
            val lend = debt.kind == DebtKind.LEND
            for (repayment in listRepayments(debtId)) {
                // 收回的还款原来加进了账户，删除时减回去；归还的还款反之。
                val delta = if (lend) -repayment.amount else repayment.amount
                deleteBill(repayment.billId)
                adjustBalance(repayment.assetId, delta, timestamp)
            }
            deleteRepayments(debtId)
            if (debt.billId > 0L && findBill(debt.billId) != null) {
                // 本金：借出时扣过、借入时加过，删除时反向。
                val delta = if (lend) debt.amount else -debt.amount
                deleteBill(debt.billId)
                adjustBalance(debt.assetId, delta, timestamp)
            }
            deleteDebt(debtId)
        }
    }
}
