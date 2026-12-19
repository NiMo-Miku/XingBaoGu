package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.backup.BackupStatus
import com.xingbaogu.core.model.settings.DevicePreferences
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerFlow
import com.xingbaogu.domain.usecase.requireValue
import kotlinx.coroutines.flow.Flow

public class UpdateSettingsUseCase(
    private val config: ConfigRepository,
    private val device: DevicePreferencesRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public fun observeConfig(): Flow<Result<Config>> = dispatchers.ledgerFlow(config::observe)

    public fun observeDevicePreferences(): Flow<Result<DevicePreferences>> = dispatchers.ledgerFlow(device::observe)

    public suspend fun setHabitMemoryEnabled(enabled: Boolean): Result<Config> =
        updateConfig { it.copy(enableHabitMemory = enabled) }

    public suspend fun setNetworkEnabled(enabled: Boolean): Result<Config> =
        updateConfig { it.copy(enableNetwork = enabled) }

    public suspend fun setMarketSyncEnabled(enabled: Boolean): Result<Config> =
        updateConfig { it.copy(enableMarketSync = enabled) }

    public suspend fun setMarketSyncInterval(hours: Int): Result<Config> = updateConfig {
        require(hours > 0)
        it.copy(marketSyncInterval = hours)
    }

    public suspend fun setWebDavAutoBackupEnabled(enabled: Boolean): Result<Config> =
        updateConfig { it.copy(webDavAutoBackup = enabled) }

    public suspend fun setWebDavBackupInterval(days: Int): Result<Config> = updateConfig {
        require(days > 0)
        it.copy(webDavBackupInterval = days)
    }

    public suspend fun setThemeId(id: Long): Result<Config> = updateConfig {
        require(id > 0)
        it.copy(themeId = id)
    }

    public suspend fun setDarkMode(mode: Int): Result<Config> = updateConfig {
        require(mode in 0..2)
        it.copy(darkMode = mode)
    }

    public suspend fun setTheme(id: Long, mode: Int): Result<Config> = updateConfig {
        require(id > 0 && mode in 0..2)
        it.copy(themeId = id, darkMode = mode)
    }

    public suspend fun setMonthStartDay(day: Int): Result<Config> = updateConfig {
        require(day in 1..31)
        it.copy(monthStartDay = day)
    }

    public suspend fun setActiveBookId(id: Long?): Result<DevicePreferences> = updateDevice {
        require(id == null || id > 0)
        it.copy(activeBookId = id)
    }

    public suspend fun setLastBackupStatus(status: BackupStatus): Result<DevicePreferences> =
        updateDevice { it.copy(lastBackupStatus = status) }

    public suspend fun setNextBackupAt(timestamp: Long?): Result<DevicePreferences> =
        updateDevice { it.copy(nextBackupAt = timestamp) }

    public suspend fun setConsecutiveBackupFailures(count: Int): Result<DevicePreferences> = updateDevice {
        require(count >= 0)
        it.copy(consecutiveBackupFailures = count)
    }

    private suspend fun updateConfig(transform: (Config) -> Config): Result<Config> = dispatchers.ledgerCall {
        config.update(transform).requireValue()
    }

    private suspend fun updateDevice(transform: (DevicePreferences) -> DevicePreferences): Result<DevicePreferences> =
        dispatchers.ledgerCall { device.update(transform).requireValue() }
}
