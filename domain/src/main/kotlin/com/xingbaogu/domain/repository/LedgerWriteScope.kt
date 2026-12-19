package com.xingbaogu.domain.repository

import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.Cycle
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.asset.AssetHistory
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.habit.CategoryAccountHabit
import com.xingbaogu.core.model.habit.TransferHabit

/**
 * Valid only inside its transaction block. A mutation that cannot be applied throws, so callers
 * cannot accidentally commit earlier writes by ignoring a failure result. Reads see pending writes.
 */
public interface LedgerWriteScope {
    public suspend fun findBook(id: Long): AccountBook?
    public suspend fun findAsset(id: Long): Asset?
    public suspend fun findParentCategory(id: Long): ParentCategory?
    public suspend fun findChildCategory(id: Long): ChildCategory?
    public suspend fun findTags(ids: List<Long>): List<Tag>

    public suspend fun findBill(id: Long): Bill?
    public suspend fun findReimbursementExpenses(incomeBillId: Long): List<Bill>
    public suspend fun findTransfer(id: Long): Transfer?
    /** 按名称查找隐藏的系统分类（父, 子），找不到为 null。 */
    public suspend fun findHiddenCategory(type: com.xingbaogu.core.model.enums.CategoryType, parentName: String, childName: String): Pair<Long, Long>? = error("Hidden category lookup is not supported")

    // ---- 借贷：与账单写入同事务，保证余额联动一致 ----
    public suspend fun insertDebt(debt: com.xingbaogu.core.model.Debt): Long = error("Debt is not supported")
    public suspend fun updateDebt(debt: com.xingbaogu.core.model.Debt): Unit = error("Debt is not supported")
    public suspend fun findDebt(id: Long): com.xingbaogu.core.model.Debt? = error("Debt is not supported")
    public suspend fun listRepayments(debtId: Long): List<com.xingbaogu.core.model.DebtRepayment> = error("Debt is not supported")
    public suspend fun deleteDebt(id: Long): Unit = error("Debt is not supported")
    public suspend fun insertRepayment(repayment: com.xingbaogu.core.model.DebtRepayment): Long = error("Debt is not supported")
    public suspend fun deleteRepayments(debtId: Long): Unit = error("Debt is not supported")
    /** 这些账单是否被借贷本金或还款引用；被引用的账单不能单独编辑金额或删除。 */
    public suspend fun isDebtLinkedBill(billIds: Collection<Long>): Boolean = false

    /**
     * 批量改挂分类：把来源分类（父类；给定 [fromChildId] 时仅该子类）名下的账单、周期、订阅、预算与习惯
     * 全部改指向目标分类。目标子类为 null 表示只记到一级。领域层负责先行校验。
     */
    public suspend fun recategorize(fromParentId: Long, fromChildId: Long?, toParentId: Long, toChildId: Long?) {
        error("Category migration is not supported")
    }
    /** 某笔支出已产生的全部退款入账账单。 */
    public suspend fun listRefundIncomes(expenseBillId: Long): List<Bill> = emptyList()
    /** 账户名下直接记账的账单，供账户迁移整体改挂。 */
    public suspend fun listBillsByAsset(assetId: Long): List<Bill> = emptyList()
    /** 该账户作为转出或转入方的转账，供账户迁移整体改挂。 */
    public suspend fun listTransfersByAsset(assetId: Long): List<Transfer> = emptyList()
    public suspend fun insertBill(bill: Bill): Long
    public suspend fun updateBill(bill: Bill)
    public suspend fun deleteBill(id: Long)
    public suspend fun insertTransfer(transfer: Transfer): Long
    public suspend fun updateTransfer(transfer: Transfer)
    public suspend fun deleteTransfer(id: Long)

    public suspend fun adjustBalance(assetId: Long, delta: Double, updatedAt: Long)
    public suspend fun setAssetInterestBearing(assetId: Long, enabled: Boolean, updatedAt: Long) {
        error("Interest-bearing updates are not supported")
    }

    public suspend fun findCategoryHabit(categoryId: Long, assetId: Long): CategoryAccountHabit?
    public suspend fun findTransferHabit(fromAssetId: Long, toAssetId: Long): TransferHabit?
    public suspend fun upsertCategoryHabit(habit: CategoryAccountHabit)
    public suspend fun upsertTransferHabit(habit: TransferHabit)

    public suspend fun findIncomeBinding(assetId: Long): AssetIncome?
    public suspend fun saveIncomeBinding(binding: AssetIncome): Long
    public suspend fun deleteIncomeBinding(assetId: Long)
    public suspend fun clearIncomeHistory(assetId: Long)
    public suspend fun findInterest(assetId: Long, date: String): AssetInterest?
    public suspend fun insertInterest(interest: AssetInterest): Long
    public suspend fun updateInterest(interest: AssetInterest) {}
    /** 「理财盈利」收入分类的 (parentId, childId)，找不到时为 null。 */
    public suspend fun findAssetIncomeCategoryIds(): Pair<Long, Long>? = null
    public suspend fun listUnbilledInterest(): List<AssetInterest> = emptyList()
    /** 同一收益日已入账与未入账的明细，用于安全追加汇总账单。 */
    public suspend fun listInterestOn(date: String): List<AssetInterest> = emptyList()
    /** 已关联账单的收益，用于核实旧版自动账单日期。 */
    public suspend fun listPostedInterest(): List<AssetInterest> = emptyList()
    public suspend fun upsertBalanceSnapshot(snapshot: AssetHistory)
    /** Interest already posted on or after [date], subtracted from the current balance to recover the opening principal. */
    public suspend fun sumPostedInterestFrom(assetId: Long, date: String): Double = 0.0
    /** Net bill and transfer movement at or after [startInclusive], used with the interest sum to rewind the balance. */
    public suspend fun sumLedgerMovementFrom(assetId: Long, startInclusive: Long): Double = 0.0

    /** Read the current schedule under the same transaction as bill generation and advancement. */
    public suspend fun findCycle(id: Long): Cycle?
    public suspend fun updateCycle(cycle: Cycle)
}
