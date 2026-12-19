package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.backup.BackupStatus
import com.xingbaogu.core.model.settings.DevicePreferences
import com.xingbaogu.core.model.settings.WebDavSettings
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class SettingsContractTest {
    private val config = FakeConfig(DEFAULT_CONFIG)
    private val device = FakeDevicePreferences()
    private val credentials = FakeCredentials()
    private val backup = FakeBackup()
    private val settings = UpdateSettingsUseCase(config, device)
    private val configure = ConfigureWebDavUseCase(config, credentials, backup)

    @Test
    fun `each config update preserves other fields`() = runBlocking {
        assertEquals(Result.Success(DEFAULT_CONFIG), settings.observeConfig().first())
        val changes: List<Pair<suspend () -> Result<Config>, (Config) -> Config>> = listOf(
            suspend { settings.setHabitMemoryEnabled(false) } to { it.copy(enableHabitMemory = false) },
            suspend { settings.setNetworkEnabled(true) } to { it.copy(enableNetwork = true) },
            suspend { settings.setMarketSyncEnabled(true) } to { it.copy(enableMarketSync = true) },
            suspend { settings.setMarketSyncInterval(12) } to { it.copy(marketSyncInterval = 12) },
            suspend { settings.setWebDavAutoBackupEnabled(true) } to { it.copy(webDavAutoBackup = true) },
            suspend { settings.setWebDavBackupInterval(5) } to { it.copy(webDavBackupInterval = 5) },
            suspend { settings.setThemeId(3) } to { it.copy(themeId = 3) },
            suspend { settings.setDarkMode(2) } to { it.copy(darkMode = 2) },
            suspend { settings.setMonthStartDay(31) } to { it.copy(monthStartDay = 31) },
        )
        var expected = DEFAULT_CONFIG
        for ((update, transform) in changes) {
            expected = transform(expected)
            assertEquals(Result.Success(expected), update())
        }
        assertEquals(Result.Success(expected), settings.observeConfig().first())
    }

    @Test
    fun `device updates preserve fields and clear optional values`() = runBlocking {
        val status = BackupStatus.Failure(123)
        settings.setActiveBookId(42)
        settings.setNextBackupAt(456)
        settings.setLastBackupStatus(status)
        assertEquals(
            Result.Success(DevicePreferences(42, status, 456, 2)),
            settings.setConsecutiveBackupFailures(2),
        )
        settings.setActiveBookId(null)
        settings.setNextBackupAt(null)
        assertEquals(
            Result.Success(DevicePreferences(lastBackupStatus = status, consecutiveBackupFailures = 2)),
            settings.observeDevicePreferences().first(),
        )
    }

    @Test
    fun `invalid fields and storage failures reach callers`() = runBlocking {
        val validation = Result.Failure(AppError.VALIDATION)
        assertEquals(validation, settings.setMarketSyncInterval(0))
        assertEquals(validation, settings.setWebDavBackupInterval(-1))
        assertEquals(validation, settings.setMonthStartDay(32))
        assertEquals(validation, settings.setDarkMode(3))
        assertEquals(validation, settings.setThemeId(0))
        assertEquals(validation, settings.setActiveBookId(-1))
        assertEquals(validation, settings.setConsecutiveBackupFailures(-1))
        assertEquals(DEFAULT_CONFIG, config.state.value)
        assertEquals(DevicePreferences(), device.state.value)

        config.writeFailure = Result.Failure(AppError.CONFLICT)
        assertEquals(config.writeFailure, settings.setNetworkEnabled(true))
        device.failure = IOException("test read or write failure")
        assertEquals(Result.Failure(AppError.STORAGE), settings.setActiveBookId(1))
        assertEquals(Result.Failure(AppError.STORAGE), settings.observeDevicePreferences().first())
    }

    @Test
    fun `offline save and clear update credential presence`() = runBlocking {
        assertEquals(Result.Success(WebDavSettings()), configure.observe().first())
        val saved = Result.Success(WebDavSettings(URL, "user", true))
        val observed = async { withTimeout(5_000) { configure.observe().first { it == saved } } }
        assertEquals(Result.Success(Unit), configure.saveCredentials(" $URL ", " user ", " password "))
        assertEquals(saved, observed.await())
        assertEquals(" password ", credentials.password)
        assertFalse(config.state.value.enableNetwork)
        assertEquals(Result.Success(Unit), configure.clearCredentials())
        assertEquals(Result.Success(WebDavSettings(URL, "user", false)), configure.observe().first())
        assertNull(credentials.password)
    }

    @Test
    fun `connection tests respect permission and preserve errors`() = runBlocking {
        val blocked = Result.Failure(AppError.NETWORK_DISABLED)
        assertEquals(blocked, configure.testConnection(URL, "user", "draft"))
        assertEquals(blocked, configure.testConnection())
        assertTrue(backup.calls.isEmpty())

        settings.setNetworkEnabled(true)
        assertEquals(Result.Failure(AppError.VALIDATION), configure.testConnection())
        assertEquals(Result.Failure(AppError.VALIDATION), configure.testConnection(URL, "user", ""))
        backup.result = Result.Failure(AppError.AUTHENTICATION)
        assertEquals(backup.result, configure.testConnection(URL, "user", "draft"))
        assertEquals(listOf(Triple(URL, "user", "draft")), backup.calls)
        assertNull(credentials.password)
        assertNull(config.state.value.webDavUrl)

        backup.result = Result.Success(Unit)
        configure.saveCredentials(URL, "user", "saved")
        assertEquals(Result.Success(Unit), configure.testConnection())
        assertEquals(Triple(URL, "user", "saved"), backup.calls.last())
        configure.clearCredentials()
        assertEquals(Result.Failure(AppError.AUTHENTICATION), configure.testConnection())
    }

    @Test
    fun `invalid forms and failed password updates preserve existing credentials`() = runBlocking {
        configure.saveCredentials(URL, "user", "old")
        val invalid = Result.Failure(AppError.VALIDATION)
        assertEquals(invalid, configure.saveCredentials("https://user:secret@example.test/dav", "user", "new"))
        assertEquals(invalid, configure.saveCredentials("http://example.test/dav", "user", "new"))
        assertEquals(invalid, configure.saveCredentials(URL, "user:secret", "new"))
        credentials.writeFailure = Result.Failure(AppError.STORAGE)
        assertEquals(credentials.writeFailure, configure.saveCredentials(URL, "user", "new"))
        assertEquals("old", credentials.password)
        assertEquals(Result.Success(WebDavSettings(URL, "user", true)), configure.observe().first())
    }

    @Test
    fun `partial replacement removes the previous password`() = runBlocking {
        configure.saveCredentials(URL, "user", "old")
        credentials.clearFailure = Result.Failure(AppError.STORAGE)
        assertEquals(credentials.clearFailure, configure.saveCredentials(OTHER_URL, "other", "new"))
        assertEquals("old", credentials.password)
        assertEquals(URL, config.state.value.webDavUrl)

        credentials.clearFailure = null
        config.writeFailure = Result.Failure(AppError.STORAGE)
        assertEquals(config.writeFailure, configure.saveCredentials(OTHER_URL, "other", "new"))
        assertEquals(Result.Success(WebDavSettings(URL, "user", false)), configure.observe().first())

        config.writeFailure = null
        credentials.writeFailure = Result.Failure(AppError.STORAGE)
        assertEquals(credentials.writeFailure, configure.saveCredentials(OTHER_URL, "other", "new"))
        assertEquals(Result.Success(WebDavSettings(OTHER_URL, "other", false)), configure.observe().first())
        assertNull(credentials.password)
    }

    @Test
    fun `stored connection waits for credential replacement`() = runBlocking {
        settings.setNetworkEnabled(true)
        configure.saveCredentials(URL, "user", "old")
        val writing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        credentials.beforeSave = {
            writing.complete(Unit)
            withTimeout(5_000) { release.await() }
        }
        withTimeout(5_000) {
            val replacement = launch { configure.saveCredentials(OTHER_URL, "other", "new") }
            writing.await()
            val test = async { configure.testConnection() }
            release.complete(Unit)
            replacement.join()
            assertEquals(Result.Success(Unit), test.await())
        }
        assertEquals(listOf(Triple(OTHER_URL, "other", "new")), backup.calls)
    }

    @Test
    fun `unreadable credentials and cancellation reach callers`() = runBlocking {
        settings.setNetworkEnabled(true)
        configure.saveCredentials(URL, "user", "old")
        val corrupted = Result.Failure(AppError.CORRUPT_DATA)
        credentials.presence.value = corrupted
        assertEquals(corrupted, configure.observe().first())
        assertEquals(corrupted, configure.testConnection())
        device.failure = CancellationException("test cancellation")
        assertThrows<CancellationException> { settings.setActiveBookId(1) }
        assertTrue(backup.calls.isEmpty())
    }

    private companion object {
        val DEFAULT_CONFIG = Config(firstLaunchTime = 10, updateTime = 20)
        const val URL = "https://example.test/dav/"
        const val OTHER_URL = "https://example.test/other/"
    }
}
