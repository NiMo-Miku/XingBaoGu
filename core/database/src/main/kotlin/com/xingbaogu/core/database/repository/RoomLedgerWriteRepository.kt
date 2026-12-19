package com.xingbaogu.core.database.repository

import androidx.room.withTransaction
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.entity.ChildCategoryEntity
import com.xingbaogu.core.database.mapper.toEntity
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.Cycle
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.asset.AssetHistory
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.habit.CategoryAccountHabit
import com.xingbaogu.core.model.habit.TransferHabit
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.habit.HabitScorer

internal class RoomLedgerWriteRepository(private val db: XingbaoguDatabase) : LedgerWriteRepository {
    override suspend fun <T> inTransaction(block: suspend LedgerWriteScope.() -> T): T =
        db.withTransaction { RoomLedgerScope(db).block() }
}

private class RoomLedgerScope(db: XingbaoguDatabase) : LedgerWriteScope {
    private val books = db.bookDao()
    private val assets = db.assetDao()
    private val categories = db.categoryDao()
    private val tags = db.tagDao()
    private val bills = db.billDao()
    private val transfers = db.transferDao()
    private val habits = db.habitDao()
    private val income = db.assetIncomeDao()
    private val interest = db.assetInterestDao()
    private val history = db.assetHistoryDao()
    private val cycles = db.cycleDao()

    override suspend fun findBook(id: Long) = books.getById(id)?.toModel()
    override suspend fun findAsset(id: Long) = assets.getById(id)?.toModel()
    override suspend fun findParentCategory(id: Long) = categories.getParent(id)?.toModel()
    override suspend fun findChildCategory(id: Long) = categories.getChild(id)?.toModel()
    override suspend fun findTags(ids: List<Long>) = tags.resolveIds(ids).map { it.toModel() }
    override suspend fun findBill(id: Long) = bills.getById(id)?.toModel()
    override suspend fun findReimbursementExpenses(incomeBillId: Long) =
        bills.findReimbursementExpenses(incomeBillId).map { it.toModel() }
    override suspend fun findTransfer(id: Long) = transfers.getById(id)?.toModel()
    override suspend fun listRefundIncomes(expenseBillId: Long) =
        bills.listRefundIncomes(expenseBillId).map { it.toModel() }
    override suspend fun listBillsByAsset(assetId: Long) = bills.listByAsset(assetId).map { it.toModel() }
    override suspend fun listTransfersByAsset(assetId: Long) = transfers.listByAsset(assetId).map { it.toModel() }
    override suspend fun insertBill(bill: Bill) = bills.insert(bill.toEntity())
    override suspend fun updateBill(bill: Bill) = checkChanged(bills.update(bill.toEntity()))
    override suspend fun deleteBill(id: Long) = checkChanged(bills.deleteById(id))
    override suspend fun insertTransfer(transfer: Transfer) = transfers.insert(transfer.toEntity())
    override suspend fun updateTransfer(transfer: Transfer) = checkChanged(transfers.update(transfer.toEntity()))
    override suspend fun deleteTransfer(id: Long) = checkChanged(transfers.deleteById(id))

    private val debtDao = db.debtDao()
    override suspend fun findHiddenCategory(
        type: com.xingbaogu.core.model.enums.CategoryType,
        parentName: String,
        childName: String,
    ): Pair<Long, Long>? {
        val parent = categories.listParents(type.code, includeHidden = true).firstOrNull { it.hide && it.name == parentName } ?: return null
        val child = categories.listChildren(parent.id, includeHidden = true).firstOrNull { it.hide && it.name == childName } ?: return null
        return parent.id to child.id
    }

    override suspend fun insertDebt(debt: com.xingbaogu.core.model.Debt) = debtDao.insertDebt(
        debt.toEntity(debt.updateTime),
    )
    override suspend fun updateDebt(debt: com.xingbaogu.core.model.Debt) {
        val existing = debtDao.getDebt(debt.id) ?: error("Missing debt ${debt.id}")
        checkChanged(debtDao.updateDebt(
            debt.toEntity(existing.createTime),
        ))
    }
    override suspend fun findDebt(id: Long) = debtDao.getDebt(id)?.toModel()
    override suspend fun listRepayments(debtId: Long) = debtDao.listRepayments(debtId).map { it.toModel() }
    override suspend fun deleteDebt(id: Long) = checkChanged(debtDao.deleteDebt(id))
    override suspend fun insertRepayment(repayment: com.xingbaogu.core.model.DebtRepayment) =
        debtDao.insertRepayment(repayment.toEntity())
    override suspend fun deleteRepayments(debtId: Long) { debtDao.deleteRepayments(debtId) }
    override suspend fun isDebtLinkedBill(billIds: Collection<Long>): Boolean {
        if (billIds.isEmpty()) return false
        val ids = billIds.toList()
        return debtDao.isBillLinked(ids)
    }

    override suspend fun recategorize(fromParentId: Long, fromChildId: Long?, toParentId: Long, toChildId: Long?) {
        val sourceIds = fromChildId?.let { listOf(it) }
            ?: categories.listChildren(fromParentId, includeHidden = true).map { it.id }
        categories.moveBillsToCategory(fromParentId, fromChildId, toParentId, toChildId)
        if (fromChildId == null) categories.moveBudgets(fromParentId, toParentId)
        if (toChildId == null && !categories.hasChildOnlyReferences(sourceIds)) return
        val targetId = toChildId ?: categories.listChildren(toParentId, includeHidden = true)
            .firstOrNull { !it.hide && it.name == "未细分" }?.id ?: run {
                val parent = checkNotNull(categories.getParent(toParentId))
                categories.insertChild(ChildCategoryEntity(
                    parentId = toParentId, name = "未细分", type = parent.type, updateTime = parent.updateTime,
                ))
            }
        categories.moveCyclesToCategory(fromParentId, fromChildId, toParentId, targetId)
        categories.moveSubscriptions(sourceIds, targetId)
        val merged = categories.habitsForCategories((sourceIds + targetId).distinct())
            .groupBy { it.assetId }.values.mapNotNull { rows ->
                if (rows.size == 1 && rows.single().categoryId == targetId) return@mapNotNull null
                val latest = rows.maxBy { it.lastUsedAt }
                val count = rows.sumOf { it.useCount.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                val updatedAt = rows.maxOf { it.updatedAt }
                latest.copy(
                    categoryId = targetId, useCount = count, updatedAt = updatedAt,
                    decayedScore = HabitScorer.score(count, latest.lastUsedAt, updatedAt),
                )
            }
        categories.upsertHabits(merged)
        categories.deleteMigratedHabits(sourceIds, targetId)
    }

    override suspend fun adjustBalance(assetId: Long, delta: Double, updatedAt: Long) {
        val asset = checkNotNull(assets.getById(assetId)) { "Missing balance account" }
        require((asset.balance + delta).isFinite()) { "Balance must stay finite" }
        checkChanged(assets.adjustBalance(assetId, delta, updatedAt))
    }

    override suspend fun setAssetInterestBearing(assetId: Long, enabled: Boolean, updatedAt: Long) =
        checkChanged(assets.setInterestBearing(assetId, enabled, updatedAt))

    override suspend fun findCategoryHabit(categoryId: Long, assetId: Long) =
        habits.getCategoryHabit(categoryId, assetId)?.toModel()
    override suspend fun findTransferHabit(fromAssetId: Long, toAssetId: Long) =
        habits.getTransferHabit(fromAssetId, toAssetId)?.toModel()
    override suspend fun upsertCategoryHabit(habit: CategoryAccountHabit) = habits.upsertCategoryHabit(habit.toEntity())
    override suspend fun upsertTransferHabit(habit: TransferHabit) = habits.upsertTransferHabit(habit.toEntity())

    override suspend fun findIncomeBinding(assetId: Long) = income.getForAsset(assetId)?.toModel()
    override suspend fun saveIncomeBinding(binding: AssetIncome): Long {
        val previous = income.getForAsset(binding.assetId)
        if (previous == null) {
            require(binding.id == 0L) { "Stale income binding" }
            return income.insert(binding.toEntity())
        }
        require(binding.id == 0L || binding.id == previous.id) { "Stale income binding" }
        checkChanged(income.update(binding.toEntity().copy(id = previous.id)))
        return previous.id
    }

    override suspend fun deleteIncomeBinding(assetId: Long) {
        income.getForAsset(assetId)?.let { checkChanged(income.deleteById(it.id)) }
    }

    override suspend fun clearIncomeHistory(assetId: Long) {
        assets.clearInterestRows(assetId)
        assets.clearHistoryRows(assetId)
    }

    override suspend fun findInterest(assetId: Long, date: String) = interest.getForDate(assetId, date)?.toModel()
    override suspend fun insertInterest(interest: AssetInterest) = this.interest.insert(interest.toEntity())
    override suspend fun updateInterest(interest: AssetInterest) = checkChanged(this.interest.update(interest.toEntity()))
    override suspend fun findAssetIncomeCategoryIds(): Pair<Long, Long>? {
        val parent = categories.listParents(CategoryType.INCOME.code).firstOrNull { it.name == "理财盈利" } ?: return null
        val children = categories.listChildren(parent.id, includeHidden = true)
        val child = children.firstOrNull { it.name == "理财盈利" } ?: children.firstOrNull() ?: return null
        return parent.id to child.id
    }
    override suspend fun listUnbilledInterest(): List<AssetInterest> =
        interest.listUnbilled().map { it.toModel() }
    override suspend fun listInterestOn(date: String): List<AssetInterest> =
        interest.listOnDate(date).map { it.toModel() }
    override suspend fun listPostedInterest(): List<AssetInterest> =
        interest.listPosted().map { it.toModel() }
    override suspend fun upsertBalanceSnapshot(snapshot: AssetHistory) {
        val row = snapshot.toEntity()
        val previous = history.getForDate(row.assetId, row.date)
        if (previous == null) history.insert(row.copy(id = 0L)) else checkChanged(history.update(row.copy(id = previous.id)))
    }
    override suspend fun sumPostedInterestFrom(assetId: Long, date: String): Double =
        interest.sumInterestFrom(assetId, date)
    override suspend fun sumLedgerMovementFrom(assetId: Long, startInclusive: Long): Double =
        bills.sumMovementFrom(assetId, startInclusive) + transfers.sumMovementFrom(assetId, startInclusive)

    override suspend fun findCycle(id: Long) = cycles.getById(id)?.toModel()
    override suspend fun updateCycle(cycle: Cycle) = checkChanged(cycles.update(cycle.toEntity()))
}

private fun checkChanged(count: Int) = check(count == 1) { "Expected to change one row" }
