package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.core.model.backup.ImportReport
import com.xingbaogu.core.model.backup.RestorePreview
import com.xingbaogu.core.model.backup.RestoreToken
import com.xingbaogu.domain.repository.BackupArchiveRepository
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Owns app-private archives and preview files. Use one instance for the live database owner. */
internal class RoomBackupArchiveRepository(
    private val database: DatabaseSnapshot,
    archiveDirectory: File,
    private val stagingDirectory: File,
    appVersion: String,
    deviceName: String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : BackupArchiveRepository {
    private val codec = BackupZipCodec(DatabaseSnapshot.VERSION)
    private val local = LocalBackupArchives(archiveDirectory, codec, appVersion, deviceName, now)
    private val csv = RoomCsvLedger(database, now)
    private val lock = Mutex()
    private var initialized = false
    private val restoreStages = mutableMapOf<String, StagedRestore>()
    private val csvStages = mutableMapOf<String, StagedCsv>()

    override suspend fun create(name: String, includeImages: Boolean): Result<BackupEntry> = operation {
        withTemporaryFile(Files.createTempDirectory(stagingDirectory.toPath(), "create-").toFile()) { stage ->
            val snapshot = stage.resolve("xingbaogu.db")
            val images = stage.resolve("images")
            val context = currentCoroutineContext()
            database.capture(snapshot, images, includeImages)
            snapshot.prepareForArchive(database.imagesDirectory, images)
            local.create(name, snapshot, images, context::ensureActive)
        }
    }

    override suspend fun listLocal(): Result<List<BackupEntry>> = operation { local.list() }

    override suspend fun deleteLocal(entry: BackupEntry): Result<Unit> = operation { local.delete(entry) }

    override suspend fun clearLedger(): Result<Unit> = operation {
        database.withDatabase { db ->
            // Deliberately separate from restore(): clearing must never capture a recovery archive.
            com.xingbaogu.core.database.seed.DefaultDataSeeder(db).resetLedger(now())
            withContext(NonCancellable) {
                csvStages.values.forEach { runCatching { it.file.removeTree() } }
                restoreStages.values.forEach { runCatching { it.directory.removeTree() } }
                csvStages.clear()
                restoreStages.clear()
                runCatching { database.imagesDirectory.removeTree() }
            }
        }
        Unit
    }

    override suspend fun <T> withArchive(entry: BackupEntry, read: suspend (InputStream) -> Result<T>): Result<T> =
        operation { local.resolve(entry).inputStream().use { read(it).value() } }

    override suspend fun preview(entry: BackupEntry, source: InputStream?): Result<RestorePreview> = operation {
        val stage = Files.createTempDirectory(stagingDirectory.toPath(), "restore-").toFile()
        var retained = false
        try {
            val context = currentCoroutineContext()
            val manifest = if (source == null) codec.decode(local.resolve(entry), stage, context::ensureActive)
            else withTemporaryFile(stage.resolve("download.zip")) { zip ->
                zip.outputStream().use { source.copyBounded(it, BackupZipCodec.MAX_ARCHIVE, context::ensureActive) }
                codec.decode(zip, stage, context::ensureActive)
            }
            val snapshot = stage.resolve(BackupZipCodec.DATABASE)
            database.validateAndMigrate(snapshot, manifest.dbVersion)
            snapshot.prepareForRestore(stage.resolve(BackupZipCodec.IMAGES), database.imagesDirectory)
            corruptUnless(snapshot.backupMetadata().second == manifest.recordCount, "Backup ledger count does not match the manifest")
            context.ensureActive()
            val token = RestoreToken(UUID.randomUUID().toString(), entry.archiveId, manifest.checksum)
            val imageHashes = codec.attachmentHashes(stage.resolve(BackupZipCodec.IMAGES), context::ensureActive)
            restoreStages[token.id] = StagedRestore(token, stage, snapshot.sha256(context::ensureActive), imageHashes)
            retained = true
            RestorePreview(entry, manifest, token, manifest.dbVersion < DatabaseSnapshot.VERSION)
        } finally {
            if (!retained) stage.removeTree()
        }
    }

    override suspend fun confirm(token: RestoreToken): Result<Unit> = operation {
        val stage = restoreStages[token.id]
        requireBackup(stage != null && stage.token == token, AppError.CONFLICT, "Restore token is stale or mismatched")
        checkNotNull(stage)
        val snapshot = stage.directory.resolve(BackupZipCodec.DATABASE)
        val images = stage.directory.resolve(BackupZipCodec.IMAGES)
        val context = currentCoroutineContext()
        corruptUnless(snapshot.sha256(context::ensureActive) == stage.checksum &&
            codec.attachmentHashes(images, context::ensureActive) == stage.imageHashes, "Staged backup has changed")
        context.ensureActive()
        withContext(NonCancellable) {
            restoreStages.remove(token.id)
            try {
                database.restore(snapshot, images, ::saveRecoveryPoint)
            } finally {
                // The outcome of the database switch is independent of private staging cleanup.
                runCatching { stage.directory.removeTree() }
            }
        }
    }

    override suspend fun cancel(token: RestoreToken): Result<Unit> = operation {
        val stage = restoreStages[token.id] ?: return@operation
        requireBackup(stage.token == token, AppError.CONFLICT, "Mismatched restore token")
        stage.directory.removeTree()
        restoreStages.remove(token.id)
        Unit
    }

    override suspend fun previewCsv(archiveId: String, source: InputStream): Result<ImportPreview> = operation {
        require(archiveId.isNotBlank())
        val stage = Files.createTempFile(stagingDirectory.toPath(), "csv-", ".csv").toFile()
        var retained = false
        try {
            val preview = csv.preview(archiveId, source, stage)
            val context = currentCoroutineContext()
            csvStages[preview.token] = StagedCsv(preview, stage, stage.sha256(context::ensureActive))
            retained = true
            preview
        } finally {
            if (!retained) stage.removeTree()
        }
    }

    override suspend fun importCsv(token: String): Result<ImportReport> = operation {
        val stage = csvStages[token] ?: throw BackupFailure(AppError.CONFLICT, "CSV token is stale")
        val caller = currentCoroutineContext()
        corruptUnless(stage.file.sha256(caller::ensureActive) == stage.checksum, "Staged CSV has changed")
        caller.ensureActive()
        withContext(NonCancellable) {
            val report = csv.import(stage.preview, stage.file, caller::ensureActive)
            csvStages.remove(token)
            // Commit consumed the token. Leftover staging files are cleared on the next process start.
            runCatching { stage.file.removeTree() }
            report
        }
    }

    override suspend fun cancelCsv(token: String): Result<Unit> = operation {
        val stage = csvStages[token] ?: return@operation
        stage.file.removeTree()
        csvStages.remove(token)
        Unit
    }

    override suspend fun exportCsv(bookId: Long, destination: OutputStream): Result<Unit> = operation {
        require(bookId > 0)
        csv.export(bookId, destination)
    }

    private fun saveRecoveryPoint(point: File) {
        val original = point.resolve("xingbaogu.db")
        val images = point.resolve("images")
        withTemporaryFile(Files.createTempFile(stagingDirectory.toPath(), "recovery-", ".db").toFile()) { copy ->
            original.copySynced(copy)
            copy.prepareForArchive(database.imagesDirectory, images)
            local.create("杏鲍菇_恢复点_${now()}_${UUID.randomUUID()}.zip", copy, images)
        }
    }

    private suspend fun <T> operation(block: suspend () -> T): Result<T> = withContext(io) {
        backupResult {
            lock.withLock {
                if (!initialized) {
                    local.initialize()
                    stagingDirectory.ensureDirectory()
                    val abandoned = stagingDirectory.listFiles() ?: throw IOException("Cannot list private staging directory")
                    abandoned.forEach(File::removeTree)
                    initialized = true
                }
                block()
            }
        }
    }

    private data class StagedRestore(
        val token: RestoreToken, val directory: File, val checksum: String, val imageHashes: Map<String, String>,
    )
    private data class StagedCsv(val preview: ImportPreview, val file: File, val checksum: String)
}

internal fun <T> Result<T>.value(): T = when (this) {
    is Result.Success -> value
    is Result.Failure -> throw BackupFailure(error, "Backup operation failed")
}
