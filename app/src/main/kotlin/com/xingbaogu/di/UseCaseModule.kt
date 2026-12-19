package com.xingbaogu.di

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.map
import com.xingbaogu.domain.repository.BudgetRepository
import com.xingbaogu.domain.repository.BillRepository
import com.xingbaogu.domain.repository.CategoryRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import com.xingbaogu.domain.repository.HabitRepository
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.StatisticsRepository
import com.xingbaogu.domain.repository.ThemeRepository
import com.xingbaogu.domain.repository.TagRepository
import com.xingbaogu.domain.repository.AssetRepository
import com.xingbaogu.domain.repository.BookRepository
import com.xingbaogu.domain.usecase.bill.DeleteBillUseCase
import com.xingbaogu.domain.usecase.bill.GetBillDetailUseCase
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import com.xingbaogu.domain.usecase.bill.LedgerUndoStore
import com.xingbaogu.domain.usecase.bill.SaveBillUseCase
import com.xingbaogu.domain.usecase.bill.SaveTransferUseCase
import com.xingbaogu.domain.usecase.bill.UndoDeleteUseCase
import com.xingbaogu.domain.usecase.habit.ManageHabitsUseCase
import com.xingbaogu.domain.usecase.habit.SuggestAssetUseCase
import com.xingbaogu.domain.usecase.habit.SuggestTransferUseCase
import com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase
import com.xingbaogu.domain.usecase.settings.ManageThemesUseCase
import com.xingbaogu.domain.usecase.settings.ObserveCurrentThemeUseCase
import com.xingbaogu.domain.usecase.settings.UpdateSettingsUseCase
import com.xingbaogu.domain.usecase.statistics.GetCalendarMonthUseCase
import com.xingbaogu.domain.usecase.statistics.GetLedgerSummaryUseCase
import com.xingbaogu.domain.usecase.statistics.GetStatisticsUseCase
import com.xingbaogu.domain.usecase.statistics.ManageBudgetUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 为 GUI 页面提供 Domain 用例。用例本身不是 @Inject，此处集中构造。 */
@Module
@InstallIn(SingletonComponent::class)
internal object UseCaseModule {

    @Provides @Singleton
    fun getBills(bills: BillRepository, d: AppDispatchers) = GetBillsUseCase(bills, d)

    @Provides @Singleton
    fun getBillDetail(bills: BillRepository, d: AppDispatchers) = GetBillDetailUseCase(bills, d)

    @Provides @Singleton
    fun saveBill(ledger: LedgerWriteRepository, config: ConfigRepository, d: AppDispatchers) =
        SaveBillUseCase(ledger, config, d)

    @Provides @Singleton
    fun saveTransfer(ledger: LedgerWriteRepository, config: ConfigRepository, d: AppDispatchers) =
        SaveTransferUseCase(ledger, config, d)

    @Provides @Singleton
    fun undoStore() = LedgerUndoStore()

    @Provides @Singleton
    fun deleteBill(ledger: LedgerWriteRepository, undo: LedgerUndoStore, d: AppDispatchers) =
        DeleteBillUseCase(ledger, undo, d)

    @Provides @Singleton
    fun undoDelete(ledger: LedgerWriteRepository, undo: LedgerUndoStore, d: AppDispatchers) =
        UndoDeleteUseCase(ledger, undo, d)

    @Provides @Singleton
    fun reimburseBill(ledger: LedgerWriteRepository, d: AppDispatchers) =
        com.xingbaogu.domain.usecase.bill.ReimburseBillUseCase(ledger, d)

    @Provides @Singleton
    fun updateApi(config: com.xingbaogu.domain.repository.ConfigRepository): com.xingbaogu.core.network.update.UpdateApi {
        val gate = com.xingbaogu.core.network.DefaultNetworkAccessGate {
            val current = (config.get() as? com.xingbaogu.core.common.result.Result.Success)?.value
            com.xingbaogu.core.network.NetworkPermissions(current?.enableNetwork == true, current?.enableMarketSync == true)
        }
        return com.xingbaogu.core.network.update.UpdateApi(gate)
    }

    @Provides @Singleton
    fun checkUpdate(
        device: com.xingbaogu.domain.repository.DevicePreferencesRepository,
        api: com.xingbaogu.core.network.update.UpdateApi,
        d: AppDispatchers,
    ) = com.xingbaogu.domain.usecase.update.CheckUpdateUseCase(
        device,
        com.xingbaogu.domain.usecase.update.ReleaseSource { proxy ->
            api.latest(com.xingbaogu.core.network.update.GhProxy(proxy.orEmpty())).map { release ->
                release?.let {
                    com.xingbaogu.domain.usecase.update.ReleaseInfo(it.version, it.notes, it.apkUrl, it.apkSize, it.pageUrl)
                }
            }
        },
        com.xingbaogu.BuildConfig.VERSION_NAME,
        d,
    )

    @Provides @Singleton
    fun saveDebt(ledger: LedgerWriteRepository, d: AppDispatchers) =
        com.xingbaogu.domain.usecase.debt.SaveDebtUseCase(ledger, d)

    @Provides @Singleton
    fun recordDebtRepayment(ledger: LedgerWriteRepository, d: AppDispatchers) =
        com.xingbaogu.domain.usecase.debt.RecordDebtRepaymentUseCase(ledger, d)

    @Provides @Singleton
    fun deleteDebt(ledger: LedgerWriteRepository, d: AppDispatchers) =
        com.xingbaogu.domain.usecase.debt.DeleteDebtUseCase(ledger, d)

    @Provides @Singleton
    fun migrateCategory(ledger: LedgerWriteRepository, d: AppDispatchers) =
        com.xingbaogu.domain.usecase.settings.MigrateCategoryUseCase(ledger, d)

    @Provides @Singleton
    fun refundBill(ledger: LedgerWriteRepository, d: AppDispatchers) =
        com.xingbaogu.domain.usecase.bill.RefundBillUseCase(ledger, d)

    @Provides @Singleton
    fun suggestAsset(habits: HabitRepository, assets: AssetRepository, config: ConfigRepository, d: AppDispatchers) =
        SuggestAssetUseCase(habits, assets, config, d)

    @Provides @Singleton
    fun suggestTransfer(habits: HabitRepository, assets: AssetRepository, config: ConfigRepository, d: AppDispatchers) =
        SuggestTransferUseCase(habits, assets, config, d)

    @Provides @Singleton
    fun manageHabits(habits: HabitRepository, d: AppDispatchers) = ManageHabitsUseCase(habits, d)

    @Provides @Singleton
    fun getStatistics(stats: StatisticsRepository, d: AppDispatchers) = GetStatisticsUseCase(stats, d)

    @Provides @Singleton
    fun getLedgerSummary(stats: StatisticsRepository, d: AppDispatchers) = GetLedgerSummaryUseCase(stats, d)

    @Provides @Singleton
    fun calendarMonth(stats: StatisticsRepository, d: AppDispatchers) = GetCalendarMonthUseCase(stats, d)

    @Provides @Singleton
    fun manageBudget(budgets: BudgetRepository, d: AppDispatchers) = ManageBudgetUseCase(budgets, d)

    @Provides @Singleton
    fun manageReference(
        books: BookRepository,
        categories: CategoryRepository,
        tags: TagRepository,
        assets: AssetRepository,
        d: AppDispatchers,
    ) = ManageReferenceDataUseCase(books, categories, tags, assets, d)

    @Provides @Singleton
    fun manageThemes(themes: ThemeRepository, codec: com.xingbaogu.domain.usecase.settings.ThemeDocumentCodec, d: AppDispatchers) =
        ManageThemesUseCase(themes, codec, d)

    @Provides @Singleton
    fun observeCurrentTheme(themes: ThemeRepository, config: ConfigRepository, d: AppDispatchers) =
        ObserveCurrentThemeUseCase(themes, config, d)

    @Provides @Singleton
    fun updateSettings(config: ConfigRepository, device: DevicePreferencesRepository, d: AppDispatchers) =
        UpdateSettingsUseCase(config, device, d)

    @Provides @Singleton
    fun listBackups(
        remote: com.xingbaogu.domain.repository.BackupRepository,
        archives: com.xingbaogu.domain.repository.BackupArchiveRepository,
        config: ConfigRepository,
        d: AppDispatchers,
    ) = com.xingbaogu.domain.usecase.backup.ListBackupsUseCase(remote, archives, config, d)

    @Provides @Singleton
    fun restore(
        remote: com.xingbaogu.domain.repository.BackupRepository,
        archives: com.xingbaogu.domain.repository.BackupArchiveRepository,
        config: ConfigRepository,
        d: AppDispatchers,
    ) = com.xingbaogu.domain.usecase.backup.RestoreUseCase(remote, archives, config, d)

    @Provides @Singleton
    fun importExport(
        archives: com.xingbaogu.domain.repository.BackupArchiveRepository,
        documents: com.xingbaogu.domain.repository.DocumentGateway,
        d: AppDispatchers,
    ) = com.xingbaogu.domain.usecase.backup.ImportExportUseCase(archives, documents, d)

    @Provides @Singleton
    fun configureWebDav(
        config: ConfigRepository,
        credentials: com.xingbaogu.domain.repository.WebDavCredentialStore,
        backup: com.xingbaogu.domain.repository.BackupRepository,
        d: AppDispatchers,
    ) = com.xingbaogu.domain.usecase.settings.ConfigureWebDavUseCase(config, credentials, backup, d)

    @Provides @Singleton
    fun getMarketQuote(
        market: com.xingbaogu.domain.repository.MarketRepository,
        config: ConfigRepository,
        d: AppDispatchers,
    ) = com.xingbaogu.domain.usecase.asset.GetMarketQuoteUseCase(market, config, d)

    @Provides @Singleton
    fun manageIncomeBinding(
        ledger: LedgerWriteRepository, d: AppDispatchers,
        market: com.xingbaogu.domain.repository.MarketRepository, config: ConfigRepository,
    ) = com.xingbaogu.domain.usecase.asset.ManageIncomeBindingUseCase(ledger, d, market = market, config = config)

    @Provides @Singleton
    fun observeAssetIncome(
        income: com.xingbaogu.domain.repository.IncomeRepository,
        d: AppDispatchers,
    ) = com.xingbaogu.domain.usecase.asset.ObserveAssetIncomeUseCase(income, d)

    @Provides @Singleton
    fun recordManualYield(ledger: LedgerWriteRepository, d: AppDispatchers) =
        com.xingbaogu.domain.usecase.asset.RecordManualYieldUseCase(ledger, d)

    @Provides @Singleton
    fun migrateAccountBills(ledger: LedgerWriteRepository, d: AppDispatchers) =
        com.xingbaogu.domain.usecase.asset.MigrateAccountBillsUseCase(ledger, d)

    @Provides @Singleton
    fun syncFundIncome(
        income: com.xingbaogu.domain.repository.IncomeRepository,
        ledger: LedgerWriteRepository,
        market: com.xingbaogu.domain.repository.MarketRepository,
        config: ConfigRepository,
        d: AppDispatchers,
    ) = com.xingbaogu.domain.usecase.asset.SyncFundIncomeUseCase(income, ledger, market, config, d)
}
