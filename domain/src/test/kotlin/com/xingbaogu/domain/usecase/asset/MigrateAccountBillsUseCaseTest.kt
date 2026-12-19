package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 迁移用例的行为测试；用真实写作用域替身，避免依赖 mockk 的字节码注入。 */
class MigrateAccountBillsUseCaseTest {
    @Test fun movesBillsTransfersAndBalancesToTheTargetAccount() = runTest {
        val ledger = FakeLedger()
        ledger.assets[3] = asset(3, balance = 0.0)
        ledger.bills[1] = bill(id = 1, assetId = 1, type = BillType.EXPENSE, amount = 30.0)
        ledger.bills[2] = bill(id = 2, assetId = 1, type = BillType.INCOME, amount = 12.0, parent = 3, child = 4)
        ledger.bills[3] = bill(id = 3, assetId = 2, type = BillType.EXPENSE, amount = 5.0)
        ledger.transfers[1] = transfer(id = 1, from = 1, to = 3, fromAmount = 10.0, toAmount = 10.0)
        val useCase = MigrateAccountBillsUseCase(ledger, now = { 99L })

        val report = (useCase(1, 2) as Result.Success).value

        assertEquals(2, report.bills)
        assertEquals(1, report.transfers)
        assertEquals(2L, ledger.bills.getValue(1).assetId)
        assertEquals(2L, ledger.bills.getValue(2).assetId)
        // 只迁来源账户名下的账单，目标账户原有账单不动。
        assertEquals(2L, ledger.bills.getValue(3).assetId)
        assertEquals(2L, ledger.transfers.getValue(1).fromAssetId)
        assertEquals(3L, ledger.transfers.getValue(1).toAssetId)
        // 支出 30、收入 12、转出 10 都从原账户搬到目标账户。
        assertEquals(100.0 + 30.0 - 12.0 + 10.0, ledger.assets.getValue(1).balance)
        assertEquals(50.0 - 30.0 + 12.0 - 10.0, ledger.assets.getValue(2).balance)
        // 转账只是换了转出方，收款账户余额不受影响。
        assertEquals(0.0, ledger.assets.getValue(3).balance)
        assertTrue(ledger.assets.values.all { it.balance.isFinite() })
    }

    @Test fun rejectsCrossBookAndSelfMigration() = runTest {
        val ledger = FakeLedger()
        ledger.assets[3] = ledger.assets.getValue(1).copy(id = 3, bookId = 2)
        val useCase = MigrateAccountBillsUseCase(ledger, now = { 99L })

        assertEquals(AppError.VALIDATION, (useCase(1, 3) as Result.Failure).error)
        assertEquals(AppError.VALIDATION, (useCase(1, 1) as Result.Failure).error)
        assertEquals(AppError.VALIDATION, (useCase(0, 2) as Result.Failure).error)
    }

    @Test fun rejectsAccountsAlreadyLinkedByATransfer() = runTest {
        val ledger = FakeLedger()
        ledger.transfers[1] = transfer(id = 1, from = 1, to = 2, fromAmount = 10.0, toAmount = 10.0)
        val useCase = MigrateAccountBillsUseCase(ledger, now = { 99L })

        val result = useCase(1, 2)

        assertEquals(AppError.CONFLICT, (result as Result.Failure).error)
        assertEquals(1L, ledger.transfers.getValue(1).fromAssetId)
        assertEquals(100.0, ledger.assets.getValue(1).balance)
    }

    @Test fun rejectsInterestBearingAccount() = runTest {
        val ledger = FakeLedger()
        ledger.assets[1] = ledger.assets.getValue(1).copy(type = AssetType.INVESTMENT_ACCOUNT, isInterestBearing = true)
        val useCase = MigrateAccountBillsUseCase(ledger, now = { 99L })

        assertEquals(AppError.CONFLICT, (useCase(1, 2) as Result.Failure).error)
    }

    @Test fun rejectsHiddenTargetAccount() = runTest {
        val ledger = FakeLedger()
        ledger.assets[2] = ledger.assets.getValue(2).copy(hide = true)
        val useCase = MigrateAccountBillsUseCase(ledger, now = { 99L })

        assertEquals(AppError.VALIDATION, (useCase(1, 2) as Result.Failure).error)
    }

    private fun bill(id: Long, assetId: Long, type: BillType, amount: Double, parent: Long = 1, child: Long? = 2) = Bill(
        id = id, bookId = 1, type = type, amount = amount, assetId = assetId,
        parentCategoryId = parent, childCategoryId = child, time = 10, createTime = 0, updateTime = 0,
    )

    private fun transfer(id: Long, from: Long, to: Long, fromAmount: Double, toAmount: Double) = Transfer(
        id = id, bookId = 1, fromAssetId = from, toAssetId = to, fromAmount = fromAmount,
        toAmount = toAmount, serviceCharge = 0.0, time = 10, createTime = 0, updateTime = 0,
    )

    private class FakeLedger : LedgerWriteRepository {
        val books = mutableMapOf(1L to AccountBook(id = 1, name = "book", createTime = 0, updateTime = 0))
        val parents = mutableMapOf(1L to ParentCategory(id = 1, name = "expense", type = CategoryType.EXPENSE, updateTime = 0))
        val parentsById = parents + (3L to ParentCategory(id = 3, name = "income", type = CategoryType.INCOME, updateTime = 0))
        val children = mutableMapOf(2L to ChildCategory(id = 2, parentId = 1, name = "food", type = CategoryType.EXPENSE, updateTime = 0))
        val childrenById = children + (4L to ChildCategory(id = 4, parentId = 3, name = "salary", type = CategoryType.INCOME, updateTime = 0))
        val assets = mutableMapOf(
            1L to asset(1, balance = 100.0),
            2L to asset(2, balance = 50.0),
        )
        val bills = mutableMapOf<Long, Bill>()
        val transfers = mutableMapOf<Long, Transfer>()
        private var sequence = 0L

        override suspend fun <T> inTransaction(block: suspend LedgerWriteScope.() -> T): T = block(scope())

        private fun scope(): LedgerWriteScope = object : LedgerWriteScope {
            override suspend fun findBook(id: Long) = books[id]
            override suspend fun findAsset(id: Long) = assets[id]
            override suspend fun findParentCategory(id: Long) = parentsById[id]
            override suspend fun findChildCategory(id: Long) = childrenById[id]
            override suspend fun findTags(ids: List<Long>) = emptyList<Tag>()
            override suspend fun findBill(id: Long) = bills[id]
            override suspend fun findReimbursementExpenses(incomeBillId: Long) = emptyList<Bill>()
            override suspend fun findTransfer(id: Long) = transfers[id]
            override suspend fun listBillsByAsset(assetId: Long) =
                bills.values.filter { it.assetId == assetId || assetId in it.paymentParts }
            override suspend fun listTransfersByAsset(assetId: Long) =
                transfers.values.filter { it.fromAssetId == assetId || it.toAssetId == assetId }
            override suspend fun insertBill(bill: Bill): Long {
                val id = bill.id.takeIf { it != 0L } ?: ++sequence
                bills[id] = bill.copy(id = id)
                return id
            }
            override suspend fun updateBill(bill: Bill) {
                check(bills.replace(bill.id, bill) != null) { "missing bill" }
            }
            override suspend fun deleteBill(id: Long) {
                check(bills.remove(id) != null) { "missing bill" }
            }
            override suspend fun insertTransfer(transfer: Transfer): Long {
                val id = transfer.id.takeIf { it != 0L } ?: ++sequence
                transfers[id] = transfer.copy(id = id)
                return id
            }
            override suspend fun updateTransfer(transfer: Transfer) {
                check(transfers.replace(transfer.id, transfer) != null) { "missing transfer" }
            }
            override suspend fun deleteTransfer(id: Long) {
                check(transfers.remove(id) != null) { "missing transfer" }
            }
            override suspend fun adjustBalance(assetId: Long, delta: Double, updatedAt: Long) {
                val asset = assets.getValue(assetId)
                assets[assetId] = asset.copy(balance = asset.balance + delta, updateTime = updatedAt)
            }
            override suspend fun findCategoryHabit(categoryId: Long, assetId: Long) = null
            override suspend fun findTransferHabit(fromAssetId: Long, toAssetId: Long) = null
            override suspend fun upsertCategoryHabit(habit: com.xingbaogu.core.model.habit.CategoryAccountHabit) = Unit
            override suspend fun upsertTransferHabit(habit: com.xingbaogu.core.model.habit.TransferHabit) = Unit
            override suspend fun findIncomeBinding(assetId: Long) = null
            override suspend fun saveIncomeBinding(binding: com.xingbaogu.core.model.asset.AssetIncome) = 0L
            override suspend fun deleteIncomeBinding(assetId: Long) = Unit
            override suspend fun clearIncomeHistory(assetId: Long) = Unit
            override suspend fun findInterest(assetId: Long, date: String) = null
            override suspend fun insertInterest(interest: com.xingbaogu.core.model.asset.AssetInterest) = 0L
            override suspend fun upsertBalanceSnapshot(snapshot: com.xingbaogu.core.model.asset.AssetHistory) = Unit
            override suspend fun findCycle(id: Long) = null
            override suspend fun updateCycle(cycle: com.xingbaogu.core.model.Cycle) = Unit
        }
    }

    private companion object {
        fun asset(id: Long, balance: Double = 0.0, bookId: Long = 1L) = Asset(
            id = id, bookId = bookId, name = "asset $id", type = AssetType.FUND_ACCOUNT,
            balance = balance, createTime = 0, updateTime = 0,
        )
    }
}
