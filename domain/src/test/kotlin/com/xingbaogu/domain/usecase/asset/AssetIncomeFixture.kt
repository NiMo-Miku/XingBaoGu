package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.asset.AssetHistory
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.asset.FundYield
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.IncomeRepository
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.repository.MarketRepository
import com.xingbaogu.domain.usecase.bill.LedgerFixture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Collections

internal class AssetIncomeFixture : LedgerWriteRepository, IncomeRepository {
    var clock: Clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC)
    var settings = Config(firstLaunchTime = 0, updateTime = 0, enableNetwork = true, enableMarketSync = true)
    var state: State
        get() = changes.value
        set(value) { changes.value = value }
    private val changes = MutableStateFlow(State())
    private val mutex = Mutex()
    var failSave = false
    val requests: MutableList<Request> = Collections.synchronizedList(mutableListOf())
    var fetch: suspend (Request) -> Result<List<FundYield>> = { Result.Success(emptyList()) }
    val config = object : ConfigRepository {
        override fun observe() = MutableStateFlow(Result.Success(settings))
        override suspend fun get() = Result.Success(settings)
        override suspend fun update(transform: (Config) -> Config): Result<Config> = error("Unexpected config update")
    }
    val market = object : MarketRepository {
        override suspend fun getFundYields(code: String, from: String?, to: String): Result<List<FundYield>> {
            val request = Request(code, checkNotNull(from), to)
            requests += request
            return fetch(request)
        }
        override suspend fun getFundInfo(code: String): Result<com.xingbaogu.core.model.asset.FundInfo> = TODO()
        override suspend fun getQuote(symbol: String): Result<com.xingbaogu.core.model.asset.Quote> = TODO()
        override suspend fun getCachedQuote(symbol: String): Result<com.xingbaogu.core.model.asset.Quote?> = TODO()
    }

    fun sync() = SyncFundIncomeUseCase(this, this, market, config, clock = clock)
    fun bind() = ManageIncomeBindingUseCase(this, clock = clock)
    fun manual() = RecordManualYieldUseCase(this, clock = clock)

    override suspend fun getBinding(assetId: Long) = Result.Success(state.bindings[assetId])
    override suspend fun listAutoSyncBindings() = Result.Success(state.bindings.values.filter { it.autoSync })
    override fun observeBinding(assetId: Long) = changes.map { Result.Success(it.bindings[assetId]) }
    override fun observeInterest(assetId: Long, startInclusive: String, endExclusive: String) = changes.map { current ->
        Result.Success(current.interest.filter { it.assetId == assetId && it.date >= startInclusive && it.date < endExclusive })
    }
    override fun observeBalanceHistory(assetId: Long, startInclusive: String, endExclusive: String) = changes.map { current ->
        Result.Success(current.history.filter { it.assetId == assetId && it.date >= startInclusive && it.date < endExclusive })
    }

    override suspend fun <T> inTransaction(block: suspend LedgerWriteScope.() -> T): T = mutex.withLock {
        var pending = state
        val scope = object : LedgerWriteScope {
            override suspend fun findBook(id: Long) = null
            override suspend fun findParentCategory(id: Long) = null
            override suspend fun findChildCategory(id: Long) = null
            override suspend fun findTags(ids: List<Long>) = emptyList<com.xingbaogu.core.model.Tag>()
            override suspend fun findBill(id: Long) = pending.bills.firstOrNull { it.id == id }
            override suspend fun findReimbursementExpenses(incomeBillId: Long) = emptyList<Bill>()
            override suspend fun findTransfer(id: Long) = null
            override suspend fun updateBill(bill: Bill) {
                pending = pending.copy(bills = pending.bills.map { if (it.id == bill.id) bill else it })
            }
            override suspend fun deleteBill(id: Long) = Unit
            override suspend fun insertTransfer(transfer: com.xingbaogu.core.model.Transfer) = 0L
            override suspend fun updateTransfer(transfer: com.xingbaogu.core.model.Transfer) = Unit
            override suspend fun deleteTransfer(id: Long) = Unit
            override suspend fun findCategoryHabit(categoryId: Long, assetId: Long) = null
            override suspend fun findTransferHabit(fromAssetId: Long, toAssetId: Long) = null
            override suspend fun upsertCategoryHabit(habit: com.xingbaogu.core.model.habit.CategoryAccountHabit) = Unit
            override suspend fun upsertTransferHabit(habit: com.xingbaogu.core.model.habit.TransferHabit) = Unit
            override suspend fun deleteIncomeBinding(assetId: Long) = Unit
            override suspend fun findCycle(id: Long) = null
            override suspend fun updateCycle(cycle: com.xingbaogu.core.model.Cycle) = Unit
            override suspend fun findAsset(id: Long) = pending.assets[id]
            override suspend fun findIncomeBinding(assetId: Long) = pending.bindings[assetId]
            override suspend fun saveIncomeBinding(binding: AssetIncome): Long {
                check(!failSave)
                val id = binding.id.takeIf { it != 0L } ?: binding.assetId
                pending = pending.copy(bindings = pending.bindings + (binding.assetId to binding.copy(id = id)))
                return id
            }
            override suspend fun findInterest(assetId: Long, date: String) =
                pending.interest.singleOrNull { it.assetId == assetId && it.date == date }
            override suspend fun insertInterest(interest: AssetInterest): Long {
                check(findInterest(interest.assetId, interest.date) == null)
                val id = pending.interest.size + 1L
                pending = pending.copy(interest = pending.interest + interest.copy(id = id))
                return id
            }
            override suspend fun updateInterest(interest: AssetInterest) {
                pending = pending.copy(interest = pending.interest.map { if (it.id == interest.id) interest else it })
            }
            override suspend fun listUnbilledInterest(): List<AssetInterest> = pending.interest.filter { it.billId == null }
            override suspend fun listInterestOn(date: String): List<AssetInterest> = pending.interest.filter { it.date == date }
            override suspend fun listPostedInterest(): List<AssetInterest> = pending.interest.filter { it.billId != null }
            override suspend fun findAssetIncomeCategoryIds(): Pair<Long, Long> = 1L to 1L
            override suspend fun insertBill(bill: Bill): Long {
                val id = (pending.bills.maxOfOrNull { it.id } ?: 0L) + 1L
                pending = pending.copy(bills = pending.bills + bill.copy(id = id))
                return id
            }
            override suspend fun adjustBalance(assetId: Long, delta: Double, updatedAt: Long) {
                val asset = pending.assets.getValue(assetId)
                pending = pending.copy(assets = pending.assets + (assetId to asset.copy(balance = asset.balance + delta)))
            }
            override suspend fun setAssetInterestBearing(assetId: Long, enabled: Boolean, updatedAt: Long) {
                val asset = pending.assets.getValue(assetId)
                pending = pending.copy(assets = pending.assets + (assetId to asset.copy(isInterestBearing = enabled, updateTime = updatedAt)))
            }
            override suspend fun upsertBalanceSnapshot(snapshot: AssetHistory) {
                pending = pending.copy(history = pending.history.filterNot {
                    it.assetId == snapshot.assetId && it.date == snapshot.date
                } + snapshot)
            }
            override suspend fun sumPostedInterestFrom(assetId: Long, date: String): Double =
                pending.interest.filter { it.assetId == assetId && it.date >= date }.sumOf { it.interest }
            override suspend fun sumLedgerMovementFrom(assetId: Long, startInclusive: Long): Double = pending.ledgerMovement
            override suspend fun clearIncomeHistory(assetId: Long) {
                pending = pending.copy(interest = pending.interest.filterNot { it.assetId == assetId },
                    history = pending.history.filterNot { it.assetId == assetId })
            }
        }
        val result = block(scope)
        state = pending
        result
    }

    data class Request(val code: String, val from: String, val to: String)

    data class State(
        val assets: Map<Long, Asset> = (1L..3L).associateWith { LedgerFixture.asset(it, 10_000.0) },
        val bindings: Map<Long, AssetIncome> = emptyMap(),
        val interest: List<AssetInterest> = emptyList(),
        val history: List<AssetHistory> = emptyList(),
        val bills: List<Bill> = emptyList(),
        val ledgerMovement: Double = 0.0,
    )
}
