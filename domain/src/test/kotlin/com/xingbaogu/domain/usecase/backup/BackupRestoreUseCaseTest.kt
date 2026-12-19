package com.xingbaogu.domain.usecase.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.backup.BackupStatus
import com.xingbaogu.domain.usecase.requireValue
import com.xingbaogu.domain.usecase.settings.FakeConfig
import com.xingbaogu.domain.usecase.settings.FakeDevicePreferences
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BackupRestoreUseCaseTest {
    @TempDir lateinit var directory: Path
    private val config = FakeConfig(Config(enableNetwork = true, webDavAutoBackup = true, webDavUrl = "https://dav.example",
        webDavUser = "user", firstLaunchTime = 0, updateTime = 0))
    private val remote = RemoteBackupFake()
    private val preferences = FakeDevicePreferences()

    @Test
    fun `local backup and remote upload use the same archive and publish status`() = runTest {
        val local = LocalBackupFake(directory)
        val backup = BackupUseCase(remote, local, config, preferences, now = { 10L })
        val entry = backup(BackupLocation.WEBDAV).requireValue()
        assertEquals(BackupLocation.WEBDAV, entry.location)
        assertEquals(local.local.single().name, entry.name)
        assertEquals("live", remote.bytes.decodeToString())
        assertEquals(BackupStatus.Success(10L, entry), preferences.state.value.lastBackupStatus)
        val gateway = LocalDocuments(directory)
        backup.exportLocal(local.local.single(), "document.zip", gateway).requireValue()
        assertEquals("live", Files.readString(directory.resolve("document.zip")))
    }

    @Test
    fun `automatic backups reuse one remote name and retain three local copies`() = runTest {
        val local = LocalBackupFake(directory)
        var timestamp = 0L
        val backup = BackupUseCase(remote, local, config, preferences, now = { timestamp++ })
        repeat(4) { backup(BackupLocation.WEBDAV, automatic = true).requireValue() }
        assertEquals(List(4) { "杏鲍菇_auto.zip" }, remote.calls)
        assertEquals(3, local.local.size)
        remote.failure = Result.Failure(AppError.TIMEOUT)
        assertEquals(remote.failure, backup(BackupLocation.WEBDAV, automatic = true))
        assertEquals(1, preferences.state.value.consecutiveBackupFailures)
        assertTrue(preferences.state.value.lastBackupStatus is BackupStatus.Failure)
    }

    @Test
    fun `preview leaves existing data and only the bound token can confirm once`() = runTest {
        val local = LocalBackupFake(directory)
        val restore = RestoreUseCase(remote, local, config)
        val preview = restore.preview(remote.entry).requireValue()
        assertEquals("live", local.live)
        assertEquals(Result.Failure(AppError.CONFLICT), restore.confirm(preview.token.copy(checksum = "changed")))
        remote.bytes = "changed after preview".toByteArray()
        restore.confirm(preview.token).requireValue()
        assertEquals("snapshot", local.live)
        assertEquals(Result.Failure(AppError.CONFLICT), restore.confirm(preview.token))
        assertEquals(listOf("download"), remote.calls)
    }

    @Test
    fun `cancel discards a selected document preview and restore failure reaches caller`() = runTest {
        Files.writeString(directory.resolve("document"), "incoming")
        val local = LocalBackupFake(directory)
        val restore = RestoreUseCase(remote, local, config)
        val preview = suspend { restore.previewDocument("document", "shared.zip", LocalDocuments(directory)).requireValue() }
        val cancelled = preview().token
        restore.cancel(cancelled).requireValue()
        assertEquals(Result.Failure(AppError.CONFLICT), restore.confirm(cancelled))
        local.shouldRollback = true
        assertEquals(Result.Failure(AppError.STORAGE), restore.confirm(preview().token))
        assertEquals("live", local.live)
        assertEquals(1, local.confirmed)
    }

    @Test
    fun `failed or oversized download never reaches archive preflight`() = runTest {
        val local = LocalBackupFake(directory)
        val restore = RestoreUseCase(remote, local, config, downloadLimitBytes = 10)
        remote.failure = Result.Failure(AppError.NETWORK)
        assertEquals(remote.failure, restore.preview(remote.entry))
        remote.failure = null
        remote.bytes = ByteArray(11)
        assertEquals(Result.Failure(AppError.CORRUPT_DATA), restore.preview(remote.entry))
        assertEquals(0, local.previews)
    }

    @Test
    fun `CSV uses scoped documents and requires a confirmation token`() = runTest {
        Files.writeString(directory.resolve("input.csv"), "csv snapshot")
        val local = LocalBackupFake(directory)
        val csv = ImportExportUseCase(local, LocalDocuments(directory))
        assertEquals(Result.Failure(AppError.VALIDATION), csv.preview(""))
        val preview = csv.preview("input.csv").requireValue()
        assertEquals("live", local.live)
        csv.cancel(preview.token).requireValue()
        assertEquals(Result.Failure(AppError.CONFLICT), csv.confirm(preview.token))
        val accepted = csv.preview("input.csv").requireValue()
        assertEquals(1, csv.confirm(accepted.token).requireValue().importedCount)
        csv.export(1L, "output.csv").requireValue()
        assertEquals("csv snapshot", Files.readString(directory.resolve("output.csv")))
        assertEquals(Result.Failure(AppError.VALIDATION), csv.export(0L, "output.csv"))
    }
}
