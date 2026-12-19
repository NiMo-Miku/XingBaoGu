package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict

/**
 * 退款：给一笔支出记一笔退款入账，并把累计退款额回填到原账单。
 * 退款入账是一笔「不计收支」的收入账单，挂在隐藏退款分类上，只负责把钱加回账户；
 * 统计侧按 净支出 = amount - refundAmount 计算，所以退满后这笔支出自然不再计入。
 */
public const val REFUND_CATEGORY_NAME: String = "退款"
public const val REFUND_CATEGORY_CHILD_NAME: String = "退款入账"

/** 债务系统的隐藏分类：借贷本金与还款各自成对，均不计收支。 */
public const val DEBT_LEND_CATEGORY_NAME: String = "借出"
public const val DEBT_LEND_CATEGORY_CHILD_NAME: String = "借出本金"
public const val DEBT_BORROW_CATEGORY_NAME: String = "借入"
public const val DEBT_BORROW_CATEGORY_CHILD_NAME: String = "借入本金"
public const val DEBT_REPAY_IN_CATEGORY_NAME: String = "还款收回"
public const val DEBT_REPAY_IN_CATEGORY_CHILD_NAME: String = "收回借款"
public const val DEBT_REPAY_OUT_CATEGORY_NAME: String = "还款支出"
public const val DEBT_REPAY_OUT_CATEGORY_CHILD_NAME: String = "归还借款"

/** 累计金额按分比较，避免多次部分退款后留下浮点尾差。 */
internal fun refundRemaining(bill: Bill): Double =
    ((bill.amount - (bill.refundAmount ?: 0.0)) * 100.0).let { kotlin.math.floor(it + 0.5) } / 100.0

public class RefundBillUseCase(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * @param billId 原支出账单 id
     * @param refundAmount 本次退款金额（> 0，累计不得超过原账单金额）
     * @param targetAssetId 退款进入的账户；null 表示退回原账户
     * @param categoryParentId 退款分类父 id（隐藏分类）
     * @param categoryChildId 退款分类子 id（隐藏分类）
     */
    public suspend operator fun invoke(
        billId: Long,
        refundAmount: Double,
        targetAssetId: Long?,
        categoryParentId: Long,
        categoryChildId: Long,
    ): Result<Long> = dispatchers.ledgerCall {
        require(billId > 0 && categoryParentId > 0 && categoryChildId > 0)
        ledger.inTransaction {
            val original = findBill(billId) ?: ledgerConflict()
            require(!isDebtLinkedBill(listOf(original.id))) { "该账单关联借贷记录，请从借贷页操作" }
            require(original.type == BillType.EXPENSE) { "只有支出账单可以退款" }
            require(!original.reimbursable && !original.reimbursed) { "报销账单请先取消报销再退款" }
            require(refundAmount.isFinite() && refundAmount > 0.0) { "退款金额必须大于 0" }
            require(refundAmount <= refundRemaining(original)) { "退款金额不能超过未退金额" }
            val assetId = targetAssetId ?: original.assetId
            val asset = findAsset(assetId) ?: ledgerConflict()
            require(asset.bookId == original.bookId && !asset.hide) { "退款账户必须属于当前账本且可见" }
            val parent = findParentCategory(categoryParentId) ?: ledgerConflict()
            val child = findChildCategory(categoryChildId) ?: ledgerConflict()
            require(
                parent.hide && parent.type == CategoryType.INCOME &&
                    child.hide && child.type == parent.type && child.parentId == parent.id &&
                    parent.name == REFUND_CATEGORY_NAME && child.name == REFUND_CATEGORY_CHILD_NAME,
            ) { "退款分类无效" }
            val timestamp = now()
            val sourceName = original.remark?.takeIf { it.isNotBlank() }
                ?: original.childCategoryId?.let { findChildCategory(it)?.name }
                ?: findParentCategory(original.parentCategoryId)?.name
                ?: "账单 ${original.id}"
            val income = Bill(
                bookId = original.bookId,
                type = BillType.INCOME,
                amount = refundAmount,
                assetId = asset.id,
                parentCategoryId = categoryParentId,
                childCategoryId = categoryChildId,
                time = timestamp,
                remark = "退款：$sourceName",
                createTime = timestamp,
                updateTime = timestamp,
                excludeFromTotal = true,
                excludeFromBudget = true,
                refundSourceBillId = original.id,
            )
            val incomeId = insertBill(income)
            adjustBalance(asset.id, refundAmount, timestamp)
            val refunded = (original.refundAmount ?: 0.0) + refundAmount
            updateBill(original.copy(refundAmount = refunded, updateTime = timestamp))
            incomeId
        }
    }
}
