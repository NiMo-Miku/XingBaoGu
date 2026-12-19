package com.xingbaogu.domain.usecase.backup

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.backup.RestorePreview
import com.xingbaogu.core.model.backup.RestoreToken
import com.xingbaogu.domain.repository.BackupArchiveRepository
import com.xingbaogu.domain.repository.BackupRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.DocumentGateway
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import kotlinx.coroutines.sync.withLock

public class RestoreUseCase(
    private val remote: BackupRepository,
    private val archives: BackupArchiveRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val downloadLimitBytes: Long = 2L * 1024 * 1024 * 1024,
) {
    public suspend fun preview(entry: BackupEntry): Result<RestorePreview> = dispatchers.ledgerCall {
        backupOperationLock.withLock {
            when (entry.location) {
                BackupLocation.LOCAL -> archives.preview(entry).requireValue()
                BackupLocation.WEBDAV -> downloadPreview(entry)
            }
        }
    }

    public suspend fun previewDocument(
        documentId: String,
        name: String,
        documents: DocumentGateway,
    ): Result<RestorePreview> = dispatchers.ledgerCall {
        require(documentId.isNotBlank() && name.isNotBlank())
        val entry = BackupEntry(documentId, name, BackupLocation.LOCAL, null, null)
        backupOperationLock.withLock {
            documents.withInput(documentId) { archives.preview(entry, it) }.requireValue()
        }
    }

    public suspend fun confirm(token: RestoreToken): Result<Unit> = dispatchers.ledgerCall {
        backupOperationLock.withLock { archives.confirm(token).requireValue() }
    }

    public suspend fun cancel(token: RestoreToken): Result<Unit> = dispatchers.ledgerCall {
        backupOperationLock.withLock { archives.cancel(token).requireValue() }
    }

    public suspend fun clearLedger(): Result<Unit> = dispatchers.ledgerCall {
        backupOperationLock.withLock { archives.clearLedger().requireValue() }
    }

    private suspend fun downloadPreview(entry: BackupEntry): RestorePreview {
        config.requireWebDav()
        if (entry.sizeBytes?.let { it !in 1..downloadLimitBytes } == true) {
            throw LedgerFailure(AppError.CORRUPT_DATA)
        }
        val file = Files.createTempFile("xingbaogu-download-", ".zip")
        try {
            Files.newOutputStream(file).use { output ->
                val bounded = BoundedDownload(output, downloadLimitBytes)
                val result = try {
                    remote.download(entry, bounded)
                } catch (_: DownloadLimitExceeded) {
                    throw LedgerFailure(AppError.CORRUPT_DATA)
                }
                if (bounded.exceeded) throw LedgerFailure(AppError.CORRUPT_DATA)
                result.requireValue()
                if (bounded.size == 0L) throw LedgerFailure(AppError.CORRUPT_DATA)
            }
            return Files.newInputStream(file).use { archives.preview(entry, it).requireValue() }
        } finally {
            Files.deleteIfExists(file)
        }
    }
}

private class BoundedDownload(private val output: OutputStream, private val limit: Long) : OutputStream() {
    var size: Long = 0L
        private set
    var exceeded: Boolean = false
        private set

    override fun write(value: Int) {
        reserve(1)
        output.write(value)
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        reserve(length)
        output.write(bytes, offset, length)
    }

    private fun reserve(length: Int) {
        if (length > limit - size) {
            exceeded = true
            throw DownloadLimitExceeded()
        }
        size += length
    }
}

private class DownloadLimitExceeded : IOException("Backup download exceeds the size limit")
