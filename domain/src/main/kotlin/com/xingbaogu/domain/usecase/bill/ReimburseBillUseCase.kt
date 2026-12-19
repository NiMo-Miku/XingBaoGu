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
 * 报销：把一笔“可报销”的支出账单标记为已报销，并生成一笔报销收入账单入指定账户。
 * 报销收入账单以「报销：来源账单名称」命名，挂在隐藏报销分类上并计入正常收支。
 */
public const val REIMBURSEMENT_CATEGORY_NAME: String = "报销"
public const val REIMBURSEMENT_CATEGORY_CHILD_NAME: String = "报销入账"

public class ReimburseBillUseCase(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * @param billId 原支出账单 id
     * @param reimbursementAmount 报销金额（> 0，允许超过原账单金额，超额部分照常记账）
     * @param targetAssetId 报销资金进入的账户
     * @param categoryParentId 报销分类父 id（隐藏分类）
     * @param categoryChildId 报销分类子 id（隐藏分类）
     */
    public suspend operator fun invoke(
        billId: Long,
        reimbursementAmount: Double,
        targetAssetId: Long,
        categoryParentId: Long,
        categoryChildId: Long,
    ): Result<Long> = dispatchers.ledgerCall {
        require(billId > 0 && reimbursementAmount > 0 && targetAssetId > 0)
        require(categoryParentId > 0 && categoryChildId > 0)
        ledger.inTransaction {
            val original = findBill(billId) ?: ledgerConflict()
            require(original.type == BillType.EXPENSE && original.reimbursable) { "该支出未设置为可报销" }
            require((original.refundAmount ?: 0.0) <= 0.0) { "该账单已退款，不能再报销" }
            require(!original.reimbursed && original.reimbursementAmount == null &&
                original.reimbursementAssetId == null && original.reimbursementBillId == null && original.reimbursedAt == null
            ) { "该账单已报销或报销状态无效" }
            require(reimbursementAmount.isFinite() && reimbursementAmount > 0.0) { "报销金额必须大于 0" }
            val asset = findAsset(targetAssetId) ?: ledgerConflict()
            require(asset.bookId == original.bookId && !asset.hide) { "入账账户必须属于当前账本且可见" }
            val parent = findParentCategory(categoryParentId) ?: ledgerConflict()
            val child = findChildCategory(categoryChildId) ?: ledgerConflict()
            require(
                parent.hide && parent.type == CategoryType.INCOME &&
                    child.hide && child.type == parent.type && child.parentId == parent.id &&
                    parent.name == REIMBURSEMENT_CATEGORY_NAME && child.name == REIMBURSEMENT_CATEGORY_CHILD_NAME,
            ) { "报销分类无效" }
            val timestamp = now()

            // 生成报销收入账单
            val sourceName = original.remark?.takeIf { it.isNotBlank() }
                ?: original.childCategoryId?.let { findChildCategory(it)?.name }
                ?: findParentCategory(original.parentCategoryId)?.name
                ?: "账单 ${original.id}"
            val income = Bill(
                bookId = original.bookId,
                type = BillType.INCOME,
                amount = reimbursementAmount,
                assetId = asset.id,
                parentCategoryId = categoryParentId,
                childCategoryId = categoryChildId,
                time = timestamp,
                remark = "报销：$sourceName",
                createTime = timestamp,
                updateTime = timestamp,
            )
            val incomeId = insertBill(income)
            adjustBalance(asset.id, reimbursementAmount, timestamp)

            // 回填原账单
            updateBill(
                original.copy(
                    reimbursed = true,
                    reimbursementAmount = reimbursementAmount,
                    reimbursementAssetId = asset.id,
                    reimbursementBillId = incomeId,
                    reimbursedAt = timestamp,
                ),
            )
            incomeId
        }
    }
}

/** Verifies the persisted link before deleting, restoring, or editing either side. */
internal fun validateReimbursementLink(expense: Bill, income: Bill) {
    require(expense.type == BillType.EXPENSE && expense.reimbursable && expense.reimbursed)
    require(expense.reimbursementBillId == income.id && income.id > 0)
    require(income.type == BillType.INCOME && income.bookId == expense.bookId)
    val amount = requireNotNull(expense.reimbursementAmount)
    val assetId = requireNotNull(expense.reimbursementAssetId)
    require(income.amount == amount)
    require(income.assetId == assetId)
    require(expense.reimbursedAt != null && amount > 0.0)
}
