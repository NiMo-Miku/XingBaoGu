package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.resultOf
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.READ
import java.security.MessageDigest
import java.util.Locale

internal class BackupFailure(val error: AppError, message: String, cause: Throwable? = null) : IOException(message, cause)

internal fun requireBackup(condition: Boolean, error: AppError, message: String) {
    if (!condition) throw BackupFailure(error, message)
}

internal fun corruptUnless(condition: Boolean, message: String) = requireBackup(condition, AppError.CORRUPT_DATA, message)

internal suspend fun <T> backupResult(block: suspend () -> T): Result<T> = resultOf({ failure ->
    when (failure) {
        is BackupFailure -> failure.error
        is IllegalArgumentException -> AppError.VALIDATION
        is SecurityException -> AppError.PERMISSION_DENIED
        else -> AppError.STORAGE
    }
}) { block() }

internal fun File.sha256(verifyActive: () -> Unit = {}): String = inputStream().buffered().use { input ->
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        verifyActive()
        val count = input.read(buffer)
        if (count == -1) break
        digest.update(buffer, 0, count)
    }
    "sha256:" + digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
}

internal fun InputStream.copyBounded(destination: OutputStream, limit: Long, verifyActive: () -> Unit = {}): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var count = 0L
    while (true) {
        verifyActive()
        val read = read(buffer)
        if (read == -1) return count
        corruptUnless(read <= limit - count, "Backup size limit exceeded")
        destination.write(buffer, 0, read)
        count += read
    }
}

internal fun File.ensureDirectory() {
    if (!mkdirs() && !Files.isDirectory(toPath(), NOFOLLOW_LINKS)) throw IOException("Backup directory unavailable")
}

internal fun File.syncDirectory() {
    FileChannel.open(toPath(), READ).use { it.force(true) }
}

internal fun File.copySynced(target: File, verifyActive: () -> Unit = {}) {
    if (!Files.isRegularFile(toPath(), NOFOLLOW_LINKS)) throw IOException("Expected a private regular file")
    inputStream().use { input ->
        target.outputStream().use { output ->
            input.copyBounded(output, Long.MAX_VALUE, verifyActive)
            output.fd.sync()
        }
    }
}

internal fun File.copyTreeSynced(target: File, verifyActive: () -> Unit = {}) {
    if (!Files.exists(toPath(), NOFOLLOW_LINKS)) return
    if (!Files.isDirectory(toPath(), NOFOLLOW_LINKS)) throw IOException("Invalid attachment directory")
    target.ensureDirectory()
    val entries = listFiles() ?: throw IOException("Cannot list attachments")
    for (entry in entries) {
        val destination = target.resolve(entry.name)
        verifyActive()
        if (Files.isDirectory(entry.toPath(), NOFOLLOW_LINKS)) entry.copyTreeSynced(destination, verifyActive)
        else entry.copySynced(destination, verifyActive)
    }
    target.syncDirectory()
}

/** Removes private staging data without following links. */
internal fun File.removeTree() {
    if (Files.isDirectory(toPath(), NOFOLLOW_LINKS)) {
        val entries = listFiles() ?: throw IOException("Cannot list staging directory")
        entries.forEach(File::removeTree)
    }
    Files.deleteIfExists(toPath())
}

/** Cleanup must preserve the original operation's error, including cancellation. */
internal inline fun <T> withTemporaryFile(file: File, block: (File) -> T): T {
    var failure: Throwable? = null
    try {
        return block(file)
    } catch (error: Throwable) {
        failure = error
        throw error
    } finally {
        try {
            file.removeTree()
        } catch (cleanup: Exception) {
            if (failure == null) throw cleanup
            failure.addSuppressed(cleanup)
        }
    }
}

internal fun File.atomicReplace(target: File) {
    Files.move(toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    target.parentFile!!.syncDirectory()
}

internal fun validRelativePath(path: String): Boolean = path.length in 1..512 &&
    path.split('/').let { parts ->
        parts.size <= 16 && parts.all { part ->
            part.length in 1..120 && part != "." && part != ".." &&
                part.none { it == '\\' || it == ':' || it.isISOControl() }
        }
    }
