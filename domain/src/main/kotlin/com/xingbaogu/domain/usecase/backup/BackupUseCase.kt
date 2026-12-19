package com.xingbaogu.domain.usecase.backup

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.backup.BackupStatus
import com.xingbaogu.domain.repository.BackupArchiveRepository
import com.xingbaogu.domain.repository.BackupRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import com.xingbaogu.domain.repository.DocumentGateway
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

public class BackupUseCase(
    private val remote: BackupRepository,
    private val archives: BackupArchiveRepository,
    private val config: ConfigRepository,
    private val preferences: DevicePreferencesRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    public suspend operator fun invoke(
        location: BackupLocation = BackupLocation.LOCAL,
        includeImages: Boolean = true,
        automatic: Boolean = false,
    ): Result<BackupEntry> = dispatchers.ledgerCall {
        backupOperationLock.withLock {
            require(!automatic || location == BackupLocation.WEBDAV)
            if (location == BackupLocation.WEBDAV) config.requireWebDav(automatic)
            val timestamp = now()
            val prefix = if (automatic) "杏鲍菇_auto-local" else "杏鲍菇"
            val name = "${prefix}_${fileTime.format(Instant.ofEpochMilli(timestamp))}.zip"
            var outcome: BackupStatus = BackupStatus.Idle
            try {
                preferences.update { it.copy(lastBackupStatus = BackupStatus.Running(timestamp)) }.requireValue()
                val local = archives.create(name, includeImages).requireValue()
                if (automatic) pruneAutomaticArchives()
                val saved = if (location == BackupLocation.LOCAL) local else archives.withArchive(local) {
                    config.requireWebDav(automatic)
                    remote.upload(if (automatic) "杏鲍菇_auto.zip" else local.name, it)
                }.requireValue()
                outcome = BackupStatus.Success(now(), saved)
                saved
            } catch (failure: Exception) {
                if (failure !is CancellationException) outcome = BackupStatus.Failure(now())
                throw failure
            } finally {
                withContext(NonCancellable) {
                    val persisted = preferences.update { current ->
                        current.copy(lastBackupStatus = outcome, consecutiveBackupFailures = when {
                            !automatic -> current.consecutiveBackupFailures
                            outcome is BackupStatus.Success -> 0
                            outcome is BackupStatus.Failure -> (current.consecutiveBackupFailures.toLong() + 1)
                                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                            else -> current.consecutiveBackupFailures
                        })
                    }
                    if (outcome is BackupStatus.Success) persisted.requireValue()
                }
            }
        }
    }

    private suspend fun pruneAutomaticArchives() {
        archives.listLocal().requireValue().filter { it.name.startsWith("杏鲍菇_auto-local_") }
            .sortedByDescending { it.name }.drop(3).forEach { archives.deleteLocal(it).requireValue() }
    }

    public suspend fun exportLocal(entry: BackupEntry, documentId: String, documents: DocumentGateway): Result<Unit> =
        dispatchers.ledgerCall {
            require(entry.location == BackupLocation.LOCAL && documentId.isNotBlank())
            documents.withOutput(documentId) { destination ->
                archives.withArchive(entry) { source ->
                    source.copyTo(destination)
                    Result.Success(Unit)
                }
            }.requireValue()
        }
}

internal val backupOperationLock: Mutex = Mutex()
internal val fileTime: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuuMMdd_HHmmss_SSS").withZone(ZoneOffset.UTC)

internal suspend fun ConfigRepository.requireWebDav(automatic: Boolean = false) {
    val settings = get().requireValue()
    if (!settings.enableNetwork || (automatic && !settings.webDavAutoBackup)) {
        throw LedgerFailure(AppError.NETWORK_DISABLED)
    }
    if (settings.webDavUrl.isNullOrBlank() || settings.webDavUser.isNullOrBlank()) {
        throw LedgerFailure(AppError.VALIDATION)
    }
}
