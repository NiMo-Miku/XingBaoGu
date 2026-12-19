package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.AssetIncomeSyncResult
import com.xingbaogu.core.model.asset.FundYield
import com.xingbaogu.core.model.asset.IncomeSyncReport
import com.xingbaogu.core.model.asset.SyncTrigger
import com.xingbaogu.core.model.asset.YieldWarning
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.IncomeRepository
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.repository.MarketRepository
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict
import com.xingbaogu.domain.usecase.requireValue
import java.time.Clock
import java.time.LocalDate

public class SyncFundIncomeUseCase public constructor(
    private val income: IncomeRepository,
    private val ledger: LedgerWriteRepository,
    private val market: MarketRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    public suspend operator fun invoke(assetId: Long? = null, trigger: SyncTrigger): Result<IncomeSyncReport> =
        dispatchers.ledgerCall {
            require(assetId == null || assetId > 0)
            // 已入账收益只修正旧版自动账单时间，不重新计息；网络关闭时也能修复。
            ledger.inTransaction { repairLegacyFundIncomeBillDates(clock) }
            val settings = config.get().requireValue()
            if (!settings.marketAllowed) throw LedgerFailure(AppError.NETWORK_DISABLED)
            val ids = assetId?.let(::listOf) ?: income.listAutoSyncBindings().requireValue().map { it.assetId }

            val results = mutableListOf<AssetIncomeSyncResult>()
            val warnings = mutableListOf<YieldWarning>()
            var firstError: AppError? = null
            val created = mutableListOf<AssetInterest>()
            for (id in ids) {
                when (val outcome = dispatchers.ledgerCall { syncAsset(id, trigger) }) {
                    is Result.Success -> {
                        results += outcome.value.result
                        warnings += outcome.value.warnings
                        created += outcome.value.created
                    }
                    is Result.Failure -> {
                        if (firstError == null) firstError = outcome.error
                        warnings += YieldWarning(id, LocalDate.now(clock).minusDays(1).toString(), outcome.error.name)
                    }
                }
            }
            if (results.isEmpty()) firstError?.let { throw LedgerFailure(it) }
            ledger.inTransaction { createFundIncomeBillsForUnbilled(clock) }
            IncomeSyncReport(trigger, results, warnings)
        }

    private suspend fun syncAsset(assetId: Long, trigger: SyncTrigger): AssetOutcome {
        repeat(MAX_ATTEMPTS) {
            val binding = income.getBinding(assetId).requireValue() ?: ledgerConflict()
            val today = LocalDate.now(clock)
            val yesterday = today.minusDays(1)
            val lastDate = binding.lastSyncDate?.let(::parseIncomeDate)
            val now = clock.millis()
            val automaticSkip = trigger != SyncTrigger.MANUAL && (!binding.autoSync ||
                isThrottled(binding, trigger, now))
            val expired = lastDate != null && lastDate < today.minusDays(MAX_LOOKBACK_DAYS)
            val start = lastDate?.plusDays(1) ?: today.minusDays(FIRST_SYNC_DAYS)
            val shouldFetch = !automaticSkip && !expired && start <= yesterday
            val fetched = if (shouldFetch) {
                if (!config.get().requireValue().marketAllowed) throw LedgerFailure(AppError.NETWORK_DISABLED)
                market.getFundYields(binding.fundCode, start.toString(), yesterday.toString())
            } else Result.Success(emptyList())

            val committed = ledger.inTransaction {
                val asset = findAsset(assetId) ?: ledgerConflict()
                val current = findIncomeBinding(assetId)
                if (current != binding) return@inTransaction null
                when {
                    automaticSkip || start > yesterday -> AssetOutcome(
                        AssetIncomeSyncResult(assetId, binding.lastSyncDate, 0, 0.0, asset.balance),
                    )
                    expired -> {
                        saveIncomeBinding(binding.copy(lastSyncDate = yesterday.toString(), lastSyncTime = now,
                            updateTime = maxOf(binding.updateTime, now)))
                        AssetOutcome(
                            AssetIncomeSyncResult(assetId, yesterday.toString(), 0, 0.0, asset.balance),
                            listOf(YieldWarning(assetId, yesterday.toString(), "EXPIRED_WINDOW")),
                        )
                    }
                    else -> applyYields(
                        binding, openingBalanceOn(asset.id, asset.balance, start), start, yesterday,
                        fetched.requireValue(), now,
                    )
                }
            }
            if (committed != null) return committed
        }
        ledgerConflict()
    }

    /**
     * 计息本金取「[start] 当天 00:00 的余额」，而不是当前余额：
     * 从当前余额倒推：减掉 [start] 之后已入账的利息、账单收支与转账净额。
     * （基金收益汇总账单只回填 billId、不再动余额，已在 sumMovementFrom 中排除，避免重复减）
     */
    private suspend fun LedgerWriteScope.openingBalanceOn(assetId: Long, currentBalance: Double, start: LocalDate): Double {
        val day = start.toString()
        val dayStart = start.atStartOfDay(clock.zone).toInstant().toEpochMilli()
        return currentBalance - sumPostedInterestFrom(assetId, day) - sumLedgerMovementFrom(assetId, dayStart)
    }

    private suspend fun LedgerWriteScope.applyYields(
        binding: AssetIncome,
        openingBalance: Double,
        start: LocalDate,
        end: LocalDate,
        observations: List<FundYield>,
        now: Long,
    ): AssetOutcome {
        val yields = observations.groupBy { it.date }
        val warnings = mutableListOf<YieldWarning>()
        val created = mutableListOf<AssetInterest>()
        var balance = openingBalance
        var total = 0.0
        var count = 0
        var lastYield = binding.lastYield
        var through = start.minusDays(1)
        var gap = false
        var date = start
        while (date <= end) {
            val day = date.toString()
            val posted = findInterest(binding.assetId, day)
            if (posted != null) {
                // 已入账的那天也按当日 0 点本金重新核算，不信任旧记录里的 balance。
                balance = openingBalanceOn(binding.assetId, findAsset(binding.assetId)?.balance ?: balance, date) + posted.interest
                lastYield = posted.tenThousandYield
            } else {
                val rows = yields[day].orEmpty()
                val (validRows, invalidRows) = rows.partition {
                    it.fundCode == binding.fundCode && !it.isStale && InterestCalculator.validateYield(it.tenThousandYield)
                }
                val valid = validRows.map { it.tenThousandYield }.distinct()
                when {
                    rows.isEmpty() -> {
                        warnings += YieldWarning(binding.assetId, day, "MISSING_YIELD")
                        gap = true
                    }
                    valid.size != 1 -> {
                        warnings += YieldWarning(binding.assetId, day, "INVALID_YIELD")
                        gap = true
                    }
                    else -> {
                        if (invalidRows.isNotEmpty()) warnings += YieldWarning(binding.assetId, day, "INVALID_YIELD")
                        // 每一天都用「当天 00:00 的余额」作为计息本金，而不是滚动下来的余额。
                        val dayOpening = openingBalanceOn(
                            binding.assetId, findAsset(binding.assetId)?.balance ?: balance, date,
                        )
                        val entry = postYield(binding.assetId, day, dayOpening, valid.single(), now)
                        created += entry
                        balance = dayOpening + entry.interest
                        total += entry.interest
                        lastYield = entry.tenThousandYield
                        count++
                    }
                }
            }
            // 游标只越过连续完成的日期；行情晚发布后仍能补回缺日，后续已入账日由唯一键跳过。
            if (!gap) through = date
            date = date.plusDays(1)
        }
        saveIncomeBinding(binding.copy(lastSyncDate = through.toString(), lastSyncTime = now, lastYield = lastYield,
            updateTime = maxOf(binding.updateTime, now)))
        return AssetOutcome(AssetIncomeSyncResult(binding.assetId, through.toString(), count, total,
            findAsset(binding.assetId)?.balance ?: balance), warnings, created)
    }

    /**
     * 已完成昨天的账户无需请求；有缺失行情的账户每小时可自动重试，避免早上未发布导致整天跳过。
     * 跨午夜放行新一天；手动刷新始终不节流。
     */
    private fun isThrottled(binding: AssetIncome, trigger: SyncTrigger, now: Long): Boolean {
        if (trigger == SyncTrigger.MANUAL) return false
        if (binding.lastSyncTime == 0L) return false
        val lastDay = java.time.Instant.ofEpochMilli(binding.lastSyncTime).atZone(clock.zone).toLocalDate()
        if (lastDay != LocalDate.now(clock)) return false
        return now - binding.lastSyncTime in 0 until RETRY_INTERVAL_MILLIS
    }

    private data class AssetOutcome(
        val result: AssetIncomeSyncResult,
        val warnings: List<YieldWarning> = emptyList(),
        val created: List<AssetInterest> = emptyList(),
    )

    private companion object {
        const val FIRST_SYNC_DAYS = 7L
        const val MAX_LOOKBACK_DAYS = 90L
        const val MAX_ATTEMPTS = 3
        const val RETRY_INTERVAL_MILLIS = 3_600_000L
    }
}

/**
 * 把仍未挂账单的 AssetInterest 按（收益日、账本）汇总成一张基金收益账单并回填 billId。
 * 同一收益日的多个账户利息合成一张；明细写在 remark 的「基金收益｜账户 +¥金额；…」里。
 * 找不到「理财盈利」分类时抛冲突，不能静默留下无主利息（下次调用会重试全部未挂账利息）。
 */
internal suspend fun LedgerWriteScope.createFundIncomeBillsForUnbilled(clock: Clock) {
    val now = clock.millis()
    val category = findAssetIncomeCategoryIds() ?: ledgerConflict()
    val byDate = listUnbilledInterest().groupBy { it.date }
    for ((date, entries) in byDate) {
        val byBook = mutableMapOf<Long, MutableList<AssetInterest>>()
        for (entry in entries) {
            val bookId = findAsset(entry.assetId)?.bookId ?: 0L
            byBook.getOrPut(bookId) { mutableListOf() }.add(entry)
        }
        for ((bookId, rows) in byBook) {
            if (bookId == 0L) continue
            val time = LocalDate.parse(date).plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli()
            // 只复用仍与自动生成内容完全相同、采用新入账日期规则的账单；不改历史或用户手改账单。
            val posted = listInterestOn(date).filter { it.billId != null && findAsset(it.assetId)?.bookId == bookId }
            var existing: Bill? = null
            var previousRows = emptyList<AssetInterest>()
            for ((id, linked) in posted.groupBy { it.billId!! }) {
                val candidate = findBill(id) ?: continue
                val expected = fundIncomeBill(bookId, linked, category, time, now)
                if (candidate.copy(id = 0, createTime = now, updateTime = now) == expected) {
                    existing = candidate
                    previousRows = linked
                    break
                }
            }
            val combined = (previousRows + rows).sortedBy { it.assetId }
            val total = combined.sumOf { it.interest }
            if (total <= 0.0) continue
            val generated = fundIncomeBill(bookId, combined, category, time, now)
            val billId = if (existing == null) insertBill(generated) else {
                updateBill(generated.copy(id = existing.id, createTime = existing.createTime))
                existing.id
            }
            rows.forEach { updateInterest(it.copy(billId = billId)) }
        }
    }
}

/** 仅接受完整自动模板且从未编辑的账单；保留金额、关联、收益日及所有余额。 */
internal suspend fun LedgerWriteScope.repairLegacyFundIncomeBillDates(clock: Clock) {
    val category = findAssetIncomeCategoryIds() ?: return
    for ((billId, rows) in listPostedInterest().groupBy { it.billId }) {
        val bill = billId?.let { findBill(it) } ?: continue
        if (bill.createTime != bill.updateTime) continue
        val date = rows.map { it.date }.distinct().singleOrNull()?.let(::parseIncomeDate) ?: continue
        val oldTime = date.atStartOfDay(clock.zone).toInstant().toEpochMilli()
        if (bill.time != oldTime) continue
        if (rows.any { findAsset(it.assetId)?.bookId != bill.bookId }) continue
        val expected = fundIncomeBill(bill.bookId, rows, category, oldTime, bill.createTime)
        if (bill.copy(id = 0L) != expected) continue
        updateBill(bill.copy(time = date.plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli(),
            updateTime = maxOf(clock.millis(), bill.updateTime)))
    }
}

private suspend fun LedgerWriteScope.fundIncomeBill(
    bookId: Long, rows: List<AssetInterest>, category: Pair<Long, Long>, time: Long, now: Long,
): Bill {
    val ordered = rows.sortedBy { it.assetId }
    val detail = ordered.map { row ->
        val name = findAsset(row.assetId)?.name ?: row.assetId.toString()
        "$name +¥${String.format(java.util.Locale.ROOT, "%.2f", row.interest)}"
    }.joinToString("；")
    return Bill(bookId = bookId, type = BillType.INCOME, amount = ordered.sumOf { it.interest },
        assetId = ordered.maxByOrNull { it.interest }!!.assetId,
        parentCategoryId = category.first, childCategoryId = category.second, time = time,
        remark = "基金收益｜$detail", createTime = now, updateTime = now)
}
