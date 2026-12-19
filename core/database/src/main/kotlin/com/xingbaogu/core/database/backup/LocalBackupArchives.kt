package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.backup.BackupManifest
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal class LocalBackupArchives(
    private val directory: File,
    private val codec: BackupZipCodec,
    private val appVersion: String,
    private val deviceName: String,
    private val now: () -> Long,
) {
    fun initialize() {
        directory.ensureDirectory()
        files().filter { it.name.startsWith(".xingbaogu-") && it.name.endsWith(".tmp") }.forEach(File::removeTree)
    }

    fun list(): List<BackupEntry> = files().filter { validArchiveName(it.name) && Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS) }
        .map(::entry).sortedByDescending { it.modifiedAt }

    fun resolve(entry: BackupEntry): File {
        require(entry.location == BackupLocation.LOCAL && entry.archiveId == entry.name)
        val file = archiveFile(entry.name)
        requireBackup(Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS), AppError.CONFLICT, "Local archive no longer exists")
        return file
    }

    fun delete(entry: BackupEntry) {
        resolve(entry).removeTree()
        directory.syncDirectory()
    }

    fun create(name: String, snapshot: File, images: File, verifyActive: () -> Unit = {}): BackupEntry {
        val target = archiveFile(name)
        requireBackup(!Files.exists(target.toPath(), NOFOLLOW_LINKS), AppError.CONFLICT, "Local archive already exists")
        val (version, records) = snapshot.backupMetadata()
        val manifest = BackupManifest(version = appVersion, dbVersion = version, createdAt = now(),
            deviceName = deviceName, recordCount = records, checksum = "")
        return withTemporaryFile(Files.createTempFile(directory.toPath(), ".xingbaogu-", ".tmp").toFile()) { temp ->
            codec.encode(temp, snapshot, images, manifest, verifyActive)
            verifyActive()
            temp.atomicReplace(target)
            entry(target)
        }
    }

    private fun files(): Array<File> = directory.listFiles() ?: throw IOException("Cannot list local backups")

    private fun archiveFile(name: String): File {
        require(validArchiveName(name))
        return directory.resolve(name)
    }

    private fun entry(file: File): BackupEntry =
        BackupEntry(file.name, file.name, BackupLocation.LOCAL, file.length(), file.lastModified())
}

private fun validArchiveName(name: String): Boolean = validRelativePath(name) && '/' !in name &&
    name.length > 4 && name.endsWith(".zip", ignoreCase = true)
