package com.xingbaogu.di

import com.xingbaogu.backup.BackupScheduleController
import com.xingbaogu.domain.repository.*
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AppBackends {
    fun schedules(): BackupScheduleController
    fun bills(): BillRepository
    fun ledger(): LedgerWriteRepository
    fun books(): BookRepository
    fun categories(): CategoryRepository
    fun tags(): TagRepository
    fun assets(): AssetRepository
    fun habits(): HabitRepository
    fun statistics(): StatisticsRepository
    fun budgets(): BudgetRepository
    fun income(): IncomeRepository
    fun subscriptions(): SubscriptionRepository
    fun cycles(): CycleRepository
    fun themes(): ThemeRepository
    fun config(): ConfigRepository
    fun device(): DevicePreferencesRepository
    fun credentials(): WebDavCredentialStore
    fun market(): MarketRepository
    fun backup(): BackupRepository
    fun archives(): BackupArchiveRepository
    fun legacy(): LegacyImportRepository
    fun documents(): DocumentGateway
}
