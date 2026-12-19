package com.xingbaogu.domain.usecase.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.domain.usecase.requireValue
import com.xingbaogu.domain.usecase.settings.FakeConfig
import com.xingbaogu.domain.usecase.settings.FakeDevicePreferences
import java.nio.file.Path
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class NetworkGatingTest {
    @TempDir lateinit var directory: Path
    private val config = FakeConfig(Config(webDavUrl = "https://dav.example", webDavUser = "user", firstLaunchTime = 0, updateTime = 0))
    private val remote = RemoteBackupFake()

    @Test
    fun `local backup list and restore work offline while every remote action is blocked`() = runTest {
        val local = LocalBackupFake(directory)
        val backup = BackupUseCase(remote, local, config, FakeDevicePreferences())
        val list = ListBackupsUseCase(remote, local, config)
        val restore = RestoreUseCase(remote, local, config)
        val disabled = Result.Failure(AppError.NETWORK_DISABLED)
        assertEquals(disabled, backup(BackupLocation.WEBDAV))
        assertEquals(disabled, list(BackupLocation.WEBDAV))
        assertEquals(disabled, restore.preview(remote.entry))
        val entry = backup().requireValue()
        assertEquals(listOf(entry), list().requireValue())
        restore.confirm(restore.preview(entry).requireValue().token).requireValue()
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun `authorization is checked again immediately before remote upload`() = runTest {
        config.state.value = config.state.value.copy(enableNetwork = true)
        val local = LocalBackupFake(directory).apply {
            onCreate = { config.state.value = config.state.value.copy(enableNetwork = false) }
        }
        val backup = BackupUseCase(remote, local, config, FakeDevicePreferences())
        assertEquals(Result.Failure(AppError.NETWORK_DISABLED), backup(BackupLocation.WEBDAV))
        assertEquals(1, local.local.size)
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun `enabled network requires configuration and automatic backup requires its own switch`() = runTest {
        val original = config.state.value.copy(enableNetwork = true)
        config.state.value = original.copy(webDavUser = null)
        val local = LocalBackupFake(directory)
        assertEquals(Result.Failure(AppError.VALIDATION), ListBackupsUseCase(remote, local, config)(BackupLocation.WEBDAV))
        config.state.value = original
        val backup = BackupUseCase(remote, local, config, FakeDevicePreferences())
        assertEquals(Result.Failure(AppError.NETWORK_DISABLED), backup(BackupLocation.WEBDAV, automatic = true))
        assertTrue(remote.calls.isEmpty())
    }
}
