package com.xingbaogu.di

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.theme.ThemeConfigCodec
import com.xingbaogu.core.datastore.DevicePreferencesRepositoryAdapter
import com.xingbaogu.core.datastore.SecureStore
import com.xingbaogu.core.datastore.SettingsDataStore
import com.xingbaogu.core.datastore.WebDavCredentialStoreAdapter
import com.xingbaogu.core.network.DefaultNetworkAccessGate
import com.xingbaogu.core.network.NetworkPermissions
import com.xingbaogu.core.network.market.MarketApi
import com.xingbaogu.core.network.market.MarketRepositoryAdapter
import com.xingbaogu.core.network.webdav.WebDavRepositoryAdapter
import com.xingbaogu.domain.repository.*
import com.xingbaogu.domain.usecase.backup.BackupUseCase
import com.xingbaogu.domain.usecase.settings.ThemeDocumentCodec
import com.xingbaogu.storage.SafDocumentGateway
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface RepositoryModule {
    @Binds @Singleton fun bills(impl: LiveBills): BillRepository
    @Binds @Singleton fun ledger(impl: LiveLedger): LedgerWriteRepository
    @Binds @Singleton fun books(impl: LiveBooks): BookRepository
    @Binds @Singleton fun categories(impl: LiveCategories): CategoryRepository
    @Binds @Singleton fun tags(impl: LiveTags): TagRepository
    @Binds @Singleton fun assets(impl: LiveAssets): AssetRepository
    @Binds @Singleton fun habits(impl: LiveHabits): HabitRepository
    @Binds @Singleton fun statistics(impl: LiveStatistics): StatisticsRepository
    @Binds @Singleton fun budgets(impl: LiveBudgets): BudgetRepository
    @Binds @Singleton fun debts(impl: LiveDebts): DebtRepository
    @Binds @Singleton fun income(impl: LiveIncome): IncomeRepository
    @Binds @Singleton fun subscriptions(impl: LiveSubscriptions): SubscriptionRepository
    @Binds @Singleton fun cycles(impl: LiveCycles): CycleRepository
    @Binds @Singleton fun themes(impl: LiveThemes): ThemeRepository
    @Binds @Singleton fun config(impl: LiveConfig): ConfigRepository
    @Binds @Singleton fun documents(impl: SafDocumentGateway): DocumentGateway
    @Binds fun device(impl: DevicePreferencesRepositoryAdapter): DevicePreferencesRepository
    @Binds fun credentials(impl: WebDavCredentialStoreAdapter): WebDavCredentialStore
    @Binds fun market(impl: MarketRepositoryAdapter): MarketRepository
    @Binds fun backup(impl: WebDavRepositoryAdapter): BackupRepository
}

@Module
@InstallIn(SingletonComponent::class)
internal object AdapterModule {
    @Provides @Singleton
    fun device(settings: SettingsDataStore) = DevicePreferencesRepositoryAdapter(settings)

    @Provides @Singleton
    fun credentials(store: SecureStore) = WebDavCredentialStoreAdapter(store)

    @Provides @Singleton
    fun market(config: ConfigRepository): MarketRepositoryAdapter {
        val gate = DefaultNetworkAccessGate {
            val current = (config.get() as? Result.Success)?.value
            NetworkPermissions(current?.enableNetwork == true, current?.enableMarketSync == true)
        }
        return MarketRepositoryAdapter(MarketApi.create(gate))
    }

    @Provides @Singleton
    fun backup(config: ConfigRepository, credentials: WebDavCredentialStore) =
        WebDavRepositoryAdapter(config, credentials)

    @Provides fun themeCodec(): ThemeDocumentCodec = ThemeConfigCodec

    @Provides @Singleton
    fun backupUseCase(
        remote: BackupRepository,
        archives: BackupArchiveRepository,
        config: ConfigRepository,
        device: DevicePreferencesRepository,
        dispatchers: AppDispatchers,
    ) = BackupUseCase(remote, archives, config, device, dispatchers)
}
