@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.xingbaogu.di

import android.content.Context
import com.xingbaogu.core.database.repository.*
import com.xingbaogu.core.model.Budget
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.Cycle
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.prediction.SubscriptionGuess
import com.xingbaogu.core.model.statistics.StatisticsQuery
import com.xingbaogu.core.model.statistics.StatisticsSetting
import com.xingbaogu.core.model.theme.ThemeConfig
import com.xingbaogu.domain.repository.*
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

internal class LiveConfig @Inject constructor(room: LiveRoom) : ConfigRepository {
    private val live = LiveRepository<ConfigRepository>(room) { RoomConfigRepository(it) }
    override fun observe() = live.observe { observe() }
    override suspend fun get() = live.call { get() }
    override suspend fun update(transform: (Config) -> Config) = live.call { update(transform) }
}

internal class LiveStatistics @Inject constructor(room: LiveRoom) : StatisticsRepository {
    private val live = LiveRepository<StatisticsRepository>(room) { RoomStatisticsRepository(it) }
    override fun observeStatistics(query: StatisticsQuery) = live.observe { observeStatistics(query) }
    override fun observeLedgerSummary(bookId: Long) = live.observe { observeLedgerSummary(bookId) }
    override fun observeCalendarMonth(bookId: Long, month: String, zoneId: String) =
        live.observe { observeCalendarMonth(bookId, month, zoneId) }
    override fun observeSettings() = live.observe { observeSettings() }
    override suspend fun saveSettings(settings: StatisticsSetting) = live.call { saveSettings(settings) }
}

internal class LiveBudgets @Inject constructor(room: LiveRoom) : BudgetRepository {
    private val live = LiveRepository<BudgetRepository>(room) { RoomBudgetRepository(it) }
    override fun observeProgress(bookId: Long, month: String, zoneId: String) =
        live.observe { observeProgress(bookId, month, zoneId) }
    override suspend fun save(budget: Budget) = live.call { save(budget) }
    override suspend fun delete(id: Long) = live.call { delete(id) }
}

internal class LiveDebts @Inject constructor(room: LiveRoom) : DebtRepository {
    private val live = LiveRepository<DebtRepository>(room) { RoomDebtRepository(it) }
    override fun observeDebts(bookId: Long) = live.observe { observeDebts(bookId) }
}

internal class LiveIncome @Inject constructor(room: LiveRoom) : IncomeRepository {
    private val live = LiveRepository<IncomeRepository>(room) { RoomIncomeRepository(it) }
    override suspend fun getBinding(assetId: Long) = live.call { getBinding(assetId) }
    override suspend fun listAutoSyncBindings() = live.call { listAutoSyncBindings() }
    override fun observeBinding(assetId: Long) = live.observe { observeBinding(assetId) }
    override fun observeInterest(assetId: Long, startInclusive: String, endExclusive: String) =
        live.observe { observeInterest(assetId, startInclusive, endExclusive) }
    override fun observeBalanceHistory(assetId: Long, startInclusive: String, endExclusive: String) =
        live.observe { observeBalanceHistory(assetId, startInclusive, endExclusive) }
}

internal class LiveSubscriptions @Inject constructor(room: LiveRoom) : SubscriptionRepository {
    private val live = LiveRepository<SubscriptionRepository>(room) { RoomSubscriptionRepository(it) }
    override fun observeSubscriptions(includeIgnored: Boolean) = live.observe { observeSubscriptions(includeIgnored) }
    override suspend fun listCandidates() = live.call { listCandidates() }
    override suspend fun listExpected(range: TimeRange) = live.call { listExpected(range) }
    override suspend fun mergeScan(guesses: List<SubscriptionGuess>, scannedAt: Long) =
        live.call { mergeScan(guesses, scannedAt) }
    override suspend fun setIgnored(id: Long, ignored: Boolean, updatedAt: Long) =
        live.call { setIgnored(id, ignored, updatedAt) }
}

internal class LiveCycles @Inject constructor(room: LiveRoom) : CycleRepository {
    private val live = LiveRepository<CycleRepository>(room) { RoomCycleRepository(it) }
    override fun observeCycles(bookId: Long) = live.observe { observeCycles(bookId) }
    override suspend fun listDue(throughTime: Long) = live.call { listDue(throughTime) }
    override suspend fun save(cycle: Cycle) = live.call { save(cycle) }
    override suspend fun delete(id: Long) = live.call { delete(id) }
}

internal class LiveThemes @Inject constructor(
    room: LiveRoom,
    @ApplicationContext context: Context,
) : ThemeRepository {
    private val live = LiveRepository<ThemeRepository>(room) { RoomThemeRepository(it, context.filesDir.resolve("theme-images")) }
    override fun observeThemes() = live.observe { observeThemes() }
    override fun observeSelectedTheme() = live.observe { observeSelectedTheme() }
    override suspend fun select(id: Long) = live.call { select(id) }
    override suspend fun save(theme: Theme) = live.call { save(theme) }
    override suspend fun delete(id: Long) = live.call { delete(id) }
    override suspend fun importTheme(config: ThemeConfig) = live.call { importTheme(config) }
    override suspend fun exportTheme(id: Long) = live.call { exportTheme(id) }
}
