package com.xingbaogu.domain.usecase.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.backup.BackupManifest
import com.xingbaogu.core.model.backup.ImportFormat
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.core.model.backup.ImportReport
import com.xingbaogu.core.model.backup.RestorePreview
import com.xingbaogu.core.model.backup.RestoreToken
import com.xingbaogu.domain.repository.BackupArchiveRepository
import com.xingbaogu.domain.repository.BackupRepository
import com.xingbaogu.domain.repository.DocumentGateway
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path

internal fun backupEntry(name: String = "杏鲍菇.zip", location: BackupLocation = BackupLocation.LOCAL) =
    BackupEntry(name, name, location, null, null)

internal class RemoteBackupFake : BackupRepository {
    val calls = mutableListOf<String>()
    var bytes = "snapshot".toByteArray()
    var failure: Result.Failure? = null
    val entry = backupEntry(location = BackupLocation.WEBDAV)

    override suspend fun testConnection(url: String, user: String, password: String): Result<Unit> = error("Unexpected probe")
    override suspend fun list(): Result<List<BackupEntry>> {
        calls += "list"
        return failure ?: Result.Success(listOf(entry))
    }
    override suspend fun upload(name: String, source: InputStream): Result<BackupEntry> {
        calls += name
        bytes = source.readBytes()
        return failure ?: Result.Success(backupEntry(name, BackupLocation.WEBDAV))
    }
    override suspend fun download(entry: BackupEntry, destination: OutputStream): Result<Unit> {
        calls += "download"
        destination.write(bytes)
        return failure ?: Result.Success(Unit)
    }
}

internal class LocalBackupFake(private val directory: Path) : BackupArchiveRepository {
    var onCreate: () -> Unit = {}
    var live = "live"
    var shouldRollback = false
    var confirmed = 0
    var previews = 0
    private var staged: Pair<RestoreToken, String>? = null
    private var stagedCsv: String? = null
    val local = mutableListOf<BackupEntry>()

    override suspend fun create(name: String, includeImages: Boolean): Result<BackupEntry> {
        onCreate()
        Files.writeString(directory.resolve(name), live)
        return Result.Success(backupEntry(name).also(local::add))
    }
    override suspend fun listLocal(): Result<List<BackupEntry>> = Result.Success(local.toList())
    override suspend fun clearLedger(): Result<Unit> {
        live = ""
        return Result.Success(Unit)
    }
    override suspend fun deleteLocal(entry: BackupEntry): Result<Unit> {
        Files.delete(directory.resolve(entry.name))
        local.remove(entry)
        return Result.Success(Unit)
    }
    override suspend fun <T> withArchive(entry: BackupEntry, read: suspend (InputStream) -> Result<T>): Result<T> =
        Files.newInputStream(directory.resolve(entry.name)).use { read(it) }

    override suspend fun preview(entry: BackupEntry, source: InputStream?): Result<RestorePreview> {
        previews++
        val contents = source?.bufferedReader()?.readText() ?: Files.readString(directory.resolve(entry.name))
        val manifest = BackupManifest(version = "1", dbVersion = 1, createdAt = 1, deviceName = "test", recordCount = 1,
            checksum = "sha256:preview")
        val token = RestoreToken("preview-$previews", entry.archiveId, manifest.checksum)
        staged = token to contents
        return Result.Success(RestorePreview(entry, manifest, token, false))
    }
    override suspend fun confirm(token: RestoreToken): Result<Unit> {
        val pending = staged ?: return Result.Failure(AppError.CONFLICT)
        if (pending.first != token) return Result.Failure(AppError.CONFLICT)
        val original = live
        live = pending.second
        staged = null
        confirmed++
        if (shouldRollback) {
            live = original
            return Result.Failure(AppError.STORAGE)
        }
        return Result.Success(Unit)
    }
    override suspend fun cancel(token: RestoreToken): Result<Unit> {
        if (staged?.first == token) staged = null
        return Result.Success(Unit)
    }
    override suspend fun previewCsv(archiveId: String, source: InputStream): Result<ImportPreview> {
        stagedCsv = source.bufferedReader().readText()
        return Result.Success(ImportPreview(archiveId, "csv", ImportFormat.XINGBAOGU_CSV, 1, 0))
    }
    override suspend fun importCsv(token: String): Result<ImportReport> {
        if (token != "csv" || stagedCsv == null) return Result.Failure(AppError.CONFLICT)
        live = checkNotNull(stagedCsv)
        stagedCsv = null
        return Result.Success(ImportReport(ImportFormat.XINGBAOGU_CSV, 1, 0))
    }
    override suspend fun cancelCsv(token: String): Result<Unit> {
        stagedCsv = null
        return Result.Success(Unit)
    }
    override suspend fun exportCsv(bookId: Long, destination: OutputStream): Result<Unit> {
        destination.write(live.toByteArray())
        return Result.Success(Unit)
    }
}

internal class LocalDocuments(private val directory: Path) : DocumentGateway {
    override suspend fun <T> withInput(documentId: String, read: suspend (InputStream) -> Result<T>): Result<T> =
        Files.newInputStream(directory.resolve(documentId)).use { read(it) }

    override suspend fun <T> withOutput(documentId: String, write: suspend (OutputStream) -> Result<T>): Result<T> =
        Files.newOutputStream(directory.resolve(documentId)).use { write(it) }
}
