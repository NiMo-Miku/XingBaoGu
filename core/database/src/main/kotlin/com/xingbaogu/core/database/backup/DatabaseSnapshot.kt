package com.xingbaogu.core.database.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.sqlite.db.SupportSQLiteDatabase
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.database.XingbaoguDatabase
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext.Key

/** 当前协程是否已持有 withDatabase 的锁并带入已打开的 db，用于同协程内可重入。 */
private class HeldDatabase(val db: XingbaoguDatabase) : AbstractCoroutineContextElement(HeldDatabase) {
    companion object Key : CoroutineContext.Key<HeldDatabase>
}

/**
 * Process-wide owner for the on-disk DB and its attachments. All live reads, writes and attachment mutations
 * must be scoped through [withDatabase]. Consumers rebuild Room-backed observers on [generation] changes.
 * [stopScheduling] cancels dispatch without reentering this owner or joining a backup waiting for it.
 */
internal class DatabaseSnapshot(
    context: Context,
    private val databaseName: String,
    internal val imagesDirectory: File,
    journalDirectory: File,
    private val stopScheduling: suspend () -> Unit,
) {
    private val context = context.applicationContext
    private val file = this.context.getDatabasePath(databaseName.also { require(validRelativePath(it) && '/' !in it) })
    private val journal = RestoreJournal(journalDirectory, file, imagesDirectory)
    private val lock = Mutex()
    private var current: XingbaoguDatabase? = null
    private val changes = MutableStateFlow(0L)
    val generation: StateFlow<Long> = changes.asStateFlow()

    suspend fun <T> withDatabase(block: suspend (XingbaoguDatabase) -> T): T {
        // 同一协程内可重入：若已持有锁并带入打开的 db，直接复用，避免业务用例在事务内再读 config 等造成自锁死锁。
        val held = currentCoroutineContext()[HeldDatabase]
        if (held != null) return block(held.db)
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val db = open()
                withContext(HeldDatabase(db)) { block(db) }
            }
        }
    }

    suspend fun capture(destination: File, images: File, includeImages: Boolean) = withDatabase { db ->
        val context = currentCoroutineContext()
        checkpointAndCopy(db, file, destination, context::ensureActive)
        if (includeImages) imagesDirectory.copyTreeSynced(images, context::ensureActive)
    }

    suspend fun restore(
        stageDatabase: File,
        stageImages: File,
        saveRecoveryPoint: (File) -> Unit,
    ) = lock.withLock {
        val original = open()
        stopScheduling()
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            try {
                val restorePoint = journal.prepare { checkpointAndCopy(original, file, it) }
                saveRecoveryPoint(restorePoint)
                val liveConfig = original.openHelper.writableDatabase.query("SELECT webDavUrl, webDavUser FROM config WHERE id = 1")
                    .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else null to null }
                // Pair this device's stored password only with this device's existing WebDAV identity.
                stageDatabase.editDetached { db ->
                    db.execSQL("UPDATE config SET webDavUrl = ?, webDavUser = ?", arrayOf(liveConfig.first, liveConfig.second))
                }
                closeCurrent()
                journal.install(stageDatabase, stageImages)
                current = openRoom(databaseName)
                journal.finish()
                changes.value++
            } catch (failure: Exception) {
                if (journal.needsRecovery) {
                    try {
                        closeCurrent()
                        journal.rollback()
                        current = openRoom(databaseName)
                        journal.finish()
                        changes.value++
                    } catch (rollback: Exception) {
                        failure.addSuppressed(rollback)
                    }
                }
                throw failure
            }
        }
    }

    suspend fun close() = lock.withLock { closeCurrent() }

    /** Uses Room's production migration paths on the separate staged file, then verifies SQLite integrity. */
    fun validateAndMigrate(staged: File, expectedVersion: Int) {
        try {
            corruptUnless(staged.length() >= 100, "Invalid SQLite database header")
            staged.editDetached { db ->
                corruptUnless(db.version == expectedVersion, "SQLite version does not match the manifest")
                db.rawQuery("PRAGMA quick_check(1)", null).use { cursor ->
                    corruptUnless(cursor.moveToFirst() && cursor.getString(0) == "ok", "SQLite integrity check failed")
                }
                db.rawQuery("SELECT 1 FROM sqlite_master WHERE type IN ('trigger', 'view') LIMIT 1", null).use { cursor ->
                    corruptUnless(!cursor.moveToFirst(), "Unexpected SQL objects in the archive")
                }
                // Room checks declared columns, indices and foreign keys when the identity table is absent.
                if (expectedVersion == VERSION) db.execSQL("DROP TABLE IF EXISTS room_master_table")
            }
            val room = openRoom(staged.absolutePath)
            try {
                val db = room.openHelper.writableDatabase
                db.query("PRAGMA foreign_key_check").use { cursor ->
                    corruptUnless(!cursor.moveToFirst(), "SQLite foreign key check failed")
                }
                checkpoint(db, staged)
            } finally {
                room.close()
            }
        } catch (failure: IllegalStateException) {
            throw BackupFailure(AppError.UNSUPPORTED_FORMAT, "Room schema or migration is unavailable", failure)
        } catch (failure: SQLiteException) {
            throw BackupFailure(AppError.CORRUPT_DATA, "Cannot read the archived SQLite database", failure)
        }
    }

    private suspend fun open(): XingbaoguDatabase {
        if (journal.needsRecovery) {
            stopScheduling()
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                closeCurrent()
                journal.rollback()
                current = openRoom(databaseName)
                journal.finish()
                changes.value++
            }
        }
        return current ?: openRoom(databaseName).also {
            current = it
            journal.discardIncompletePreparation()
        }
    }

    private fun openRoom(name: String): XingbaoguDatabase = XingbaoguDatabase.open(context, name).also { room ->
        try {
            room.openHelper.writableDatabase
        } catch (failure: Exception) {
            room.close()
            throw failure
        }
    }

    private fun closeCurrent() {
        current?.close()
        current = null
    }

    companion object {
        const val VERSION = 1
    }
}

private fun checkpointAndCopy(
    room: XingbaoguDatabase, file: File, destination: File, verifyActive: () -> Unit = {},
) {
    checkpoint(room.openHelper.writableDatabase, file)
    file.copySynced(destination, verifyActive)
}

private fun checkpoint(db: SupportSQLiteDatabase, file: File) {
    db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
        if (!cursor.moveToFirst() || cursor.getInt(0) != 0 || cursor.getInt(1) != cursor.getInt(2)) {
            throw IOException("SQLite checkpoint could not finish")
        }
    }
    for (suffix in listOf("-wal", "-journal")) {
        if (file.resolveSibling(file.name + suffix).length() != 0L) throw IOException("SQLite has unmerged pages")
    }
}

internal fun File.openDetached(flags: Int): SQLiteDatabase {
    if (!Files.isRegularFile(toPath(), NOFOLLOW_LINKS)) throw IOException("Snapshot is unavailable")
    return SQLiteDatabase.openDatabase(absolutePath, null, flags or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
}

internal fun File.editDetached(block: (SQLiteDatabase) -> Unit) {
    openDetached(SQLiteDatabase.OPEN_READWRITE).use { db ->
        db.rawQuery("PRAGMA journal_mode=DELETE", null).use { cursor ->
            check(cursor.moveToFirst() && cursor.getString(0).equals("delete", ignoreCase = true))
        }
        block(db)
    }
}
