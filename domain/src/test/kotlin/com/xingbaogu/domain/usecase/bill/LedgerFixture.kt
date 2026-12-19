package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.bill.TransferDraft
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.core.model.habit.CategoryAccountHabit
import com.xingbaogu.core.model.habit.TransferHabit
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import kotlinx.coroutines.flow.flow

internal class LedgerFixture : LedgerWriteRepository {
    var clock = 1_000L
    var setting: Result<Config> = Result.Success(Config(firstLaunchTime = 0, updateTime = 0))
    val config: ConfigRepository = object : ConfigRepository {
        override fun observe() = flow { emit(setting) }
        override suspend fun get() = setting
        override suspend fun update(transform: (Config) -> Config): Result<Config> = error("Unexpected update")
    }
    val books = mutableMapOf(1L to AccountBook(id = 1, name = "book", createTime = 0, updateTime = 0))
    val parents = mutableMapOf(1L to ParentCategory(id = 1, name = "expense", type = CategoryType.EXPENSE, updateTime = 0))
    val children = mutableMapOf(2L to ChildCategory(id = 2, parentId = 1, name = "food", type = CategoryType.EXPENSE, updateTime = 0))
    val tags = mutableMapOf(1L to Tag(id = 1, name = "trip", color = 0, updateTime = 0))
    // 借贷用例的状态；简单起见不参与事务回滚，只覆盖成功路径。
    val debts = mutableMapOf<Long, com.xingbaogu.core.model.Debt>()
    val repayments = mutableListOf<com.xingbaogu.core.model.DebtRepayment>()
    val linkedBills = mutableSetOf<Long>()
    var state = State(mutableMapOf(1L to asset(1, 100.0), 2L to asset(2, 50.0)))
        private set
    var failOn: String? = null
    var failWith: Exception = IllegalStateException("Injected write failure")
    var beforeTransaction: () -> Unit = {}
    val operations = mutableListOf<String>()
    private var sequence = 0L

    class State(
        val assets: MutableMap<Long, Asset>,
        val bills: MutableMap<Long, Bill> = mutableMapOf(),
        val transfers: MutableMap<Long, Transfer> = mutableMapOf(),
        val categoryHabits: MutableMap<Pair<Long, Long>, CategoryAccountHabit> = mutableMapOf(),
        val transferHabits: MutableMap<Pair<Long, Long>, TransferHabit> = mutableMapOf(),
    )

    override suspend fun <T> inTransaction(block: suspend LedgerWriteScope.() -> T): T {
        beforeTransaction()
        val next = State(
            state.assets.toMutableMap(), state.bills.toMutableMap(), state.transfers.toMutableMap(),
            state.categoryHabits.toMutableMap(), state.transferHabits.toMutableMap(),
        )
        fun transactionStep(step: String) {
            operations += step
            if (failOn == step) throw failWith
        }
        // 不用 mockk 委托：显式桩不依赖 ByteBuddy agent 自附加，用例测试处处可跑。
        val scope = object : LedgerWriteScope {
            private fun unexpected(what: String): Nothing = error("Unexpected $what")
            override suspend fun findIncomeBinding(assetId: Long) = unexpected("findIncomeBinding")
            override suspend fun saveIncomeBinding(binding: com.xingbaogu.core.model.asset.AssetIncome) = unexpected("saveIncomeBinding")
            override suspend fun deleteIncomeBinding(assetId: Long) = unexpected("deleteIncomeBinding")
            override suspend fun clearIncomeHistory(assetId: Long) = unexpected("clearIncomeHistory")
            override suspend fun findInterest(assetId: Long, date: String) = unexpected("findInterest")
            override suspend fun insertInterest(interest: com.xingbaogu.core.model.asset.AssetInterest) = unexpected("insertInterest")
            override suspend fun upsertBalanceSnapshot(snapshot: com.xingbaogu.core.model.asset.AssetHistory) = unexpected("upsertBalanceSnapshot")
            override suspend fun findCycle(id: Long) = unexpected("findCycle")
            override suspend fun updateCycle(cycle: com.xingbaogu.core.model.Cycle) = unexpected("updateCycle")
            override suspend fun findBook(id: Long) = books[id]
            override suspend fun findAsset(id: Long) = next.assets[id]
            override suspend fun findParentCategory(id: Long) = parents[id]
            override suspend fun findChildCategory(id: Long) = children[id]
            override suspend fun findTags(ids: List<Long>) = ids.mapNotNull(tags::get)
            override suspend fun findBill(id: Long) = next.bills[id]
            override suspend fun findReimbursementExpenses(incomeBillId: Long) =
                next.bills.values.filter { it.reimbursementBillId == incomeBillId }
            override suspend fun findTransfer(id: Long) = next.transfers[id]
            override suspend fun findHiddenCategory(type: com.xingbaogu.core.model.enums.CategoryType, parentName: String, childName: String) =
                parents.values.firstOrNull { it.hide && it.type == type && it.name == parentName }?.let { p ->
                    children.values.firstOrNull { it.hide && it.parentId == p.id && it.name == childName }?.let { p.id to it.id }
                }
            override suspend fun insertDebt(debt: com.xingbaogu.core.model.Debt): Long {
                val id = ++sequence
                linkedBills += debt.billId
                debts[id] = debt.copy(id = id)
                return id
            }
            override suspend fun findDebt(id: Long) = debts[id]
            override suspend fun updateDebt(debt: com.xingbaogu.core.model.Debt) { debts[debt.id] = debt }
            override suspend fun deleteDebt(id: Long) { debts.remove(id) }
            override suspend fun insertRepayment(repayment: com.xingbaogu.core.model.DebtRepayment): Long {
                linkedBills += repayment.billId
                repayments += repayment
                return repayments.size.toLong()
            }
            override suspend fun listRepayments(debtId: Long) = repayments.filter { it.debtId == debtId }
            override suspend fun deleteRepayments(debtId: Long) { repayments.removeAll { it.debtId == debtId } }
            override suspend fun isDebtLinkedBill(billIds: Collection<Long>) = billIds.any { it in linkedBills }
            override suspend fun recategorize(fromParentId: Long, fromChildId: Long?, toParentId: Long, toChildId: Long?) {
                next.bills.values.forEach { bill ->
                    val hit = if (fromChildId != null) bill.childCategoryId == fromChildId
                        else bill.parentCategoryId == fromParentId
                    if (hit) next.bills[bill.id] = bill.copy(parentCategoryId = toParentId, childCategoryId = toChildId)
                }
            }
            override suspend fun listRefundIncomes(expenseBillId: Long) =
                next.bills.values.filter { it.refundSourceBillId == expenseBillId }.sortedBy { it.id }
            override suspend fun listBillsByAsset(assetId: Long) =
                next.bills.values.filter { it.assetId == assetId || assetId in it.paymentParts }
            override suspend fun listTransfersByAsset(assetId: Long) =
                next.transfers.values.filter { it.fromAssetId == assetId || it.toAssetId == assetId }
            override suspend fun insertBill(bill: Bill): Long {
                transactionStep("insertBill")
                val id = bill.id.takeIf { it != 0L } ?: ++sequence
                check(next.bills.put(id, bill.copy(id = id)) == null)
                return id
            }
            override suspend fun updateBill(bill: Bill) {
                transactionStep("updateBill")
                check(next.bills.replace(bill.id, bill) != null)
            }
            override suspend fun deleteBill(id: Long) {
                transactionStep("deleteBill")
                check(next.bills.remove(id) != null)
            }
            override suspend fun insertTransfer(transfer: Transfer): Long {
                transactionStep("insertTransfer")
                val id = transfer.id.takeIf { it != 0L } ?: ++sequence
                check(next.transfers.put(id, transfer.copy(id = id)) == null)
                return id
            }
            override suspend fun updateTransfer(transfer: Transfer) {
                transactionStep("updateTransfer")
                check(next.transfers.replace(transfer.id, transfer) != null)
            }
            override suspend fun deleteTransfer(id: Long) {
                transactionStep("deleteTransfer")
                check(next.transfers.remove(id) != null)
            }
            override suspend fun adjustBalance(assetId: Long, delta: Double, updatedAt: Long) {
                transactionStep("balance:$assetId")
                val asset = next.assets.getValue(assetId)
                next.assets[assetId] = asset.copy(balance = asset.balance + delta, updateTime = updatedAt)
            }
            override suspend fun findCategoryHabit(categoryId: Long, assetId: Long) = next.categoryHabits[categoryId to assetId]
            override suspend fun findTransferHabit(fromAssetId: Long, toAssetId: Long) = next.transferHabits[fromAssetId to toAssetId]
            override suspend fun upsertCategoryHabit(habit: CategoryAccountHabit) {
                transactionStep("learnBill")
                next.categoryHabits[habit.categoryId to habit.assetId] = habit
            }
            override suspend fun upsertTransferHabit(habit: TransferHabit) {
                transactionStep("learnTransfer")
                next.transferHabits[habit.fromAssetId to habit.toAssetId] = habit
            }
        }
        val result = block(scope)
        transactionStep("commit")
        state = next
        return result
    }

    fun saveBill() = SaveBillUseCase(this, config, now = { clock })
    fun saveTransfer() = SaveTransferUseCase(this, config, now = { clock })
    fun migrateBills() = com.xingbaogu.domain.usecase.asset.MigrateAccountBillsUseCase(this, now = { clock })
    fun undoStore() = LedgerUndoStore({ clock }, { clock })
    fun balance(id: Long) = state.assets.getValue(id).balance

    fun bill() = BillDraft(
        bookId = 1, type = BillType.EXPENSE, amount = 5.5, assetId = 1,
        parentCategoryId = 1, childCategoryId = 2, time = 20,
    )
    fun transfer() = TransferDraft(
        bookId = 1, fromAssetId = 1, toAssetId = 2, fromAmount = 10.0, toAmount = 6.0, serviceCharge = 1.5, time = 20,
    )

    companion object {
        fun asset(id: Long, balance: Double = 0.0, bookId: Long = 1L, hidden: Boolean = false) =
            Asset(id = id, bookId = bookId, name = "asset $id", type = AssetType.CASH_ACCOUNT,
                balance = balance, hide = hidden, createTime = 0, updateTime = 0)
    }
}

internal fun <T> Result<T>.success(): T = (this as Result.Success<T>).value
