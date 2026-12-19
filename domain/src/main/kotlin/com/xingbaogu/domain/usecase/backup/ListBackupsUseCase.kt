package com.xingbaogu.domain.usecase.backup

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.domain.repository.BackupArchiveRepository
import com.xingbaogu.domain.repository.BackupRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue
import kotlinx.coroutines.sync.withLock

public class ListBackupsUseCase(
    private val remote: BackupRepository,
    private val archives: BackupArchiveRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public suspend operator fun invoke(location: BackupLocation = BackupLocation.LOCAL): Result<List<BackupEntry>> =
        dispatchers.ledgerCall {
            backupOperationLock.withLock {
                val entries = when (location) {
                    BackupLocation.LOCAL -> archives.listLocal()
                    BackupLocation.WEBDAV -> {
                        config.requireWebDav()
                        remote.list()
                    }
                }.requireValue()
                entries.sortedWith(compareByDescending<BackupEntry> { it.modifiedAt }.thenBy { it.name })
            }
        }
}
