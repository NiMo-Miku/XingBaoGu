package com.xingbaogu.core.database.backup

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

/** A pending journal always contains the full originals. Replaying it after a crash is idempotent. */
internal class RestoreJournal(private val directory: File, private val database: File, private val images: File) {
    private val pending = directory.resolve("pending")
    private val preparing = directory.resolve("preparing")
    private val retired = directory.resolve("retired")
    private val imageReplacement = images.resolveSibling(".${images.name}.restore")
    private val databaseReplacement = database.resolveSibling(".${database.name}.restore")

    val needsRecovery: Boolean get() = Files.exists(pending.toPath(), NOFOLLOW_LINKS)

    fun prepare(copyDatabase: (File) -> Unit): File {
        check(!needsRecovery)
        directory.ensureDirectory()
        directory.parentFile!!.syncDirectory()
        retired.removeTree()
        preparing.removeTree()
        preparing.ensureDirectory()
        copyDatabase(preparing.resolve(DATABASE))
        images.copyTreeSynced(preparing.resolve(IMAGES))
        preparing.syncDirectory()
        Files.move(preparing.toPath(), pending.toPath(), ATOMIC_MOVE)
        directory.syncDirectory()
        return pending
    }

    /** Requires the outgoing Room instance to be closed before either live path changes. */
    fun install(sourceDatabase: File, sourceImages: File) {
        check(needsRecovery)
        databaseReplacement.removeTree()
        sourceDatabase.copySynced(databaseReplacement)
        imageReplacement.removeTree()
        sourceImages.copyTreeSynced(imageReplacement)
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            Files.deleteIfExists(database.resolveSibling(database.name + suffix).toPath())
        }
        databaseReplacement.atomicReplace(database)
        images.removeTree()
        if (imageReplacement.exists()) Files.move(imageReplacement.toPath(), images.toPath(), ATOMIC_MOVE)
        images.parentFile!!.syncDirectory()
    }

    fun rollback() {
        if (!needsRecovery) return
        val original = pending.resolve(DATABASE)
        if (!Files.isRegularFile(original.toPath(), NOFOLLOW_LINKS)) throw IOException("Missing original database in restore journal")
        install(original, pending.resolve(IMAGES))
    }

    // Retire only after opening the installed database. The rename is the durable commit point.
    fun finish() {
        if (!needsRecovery) return
        Files.move(pending.toPath(), retired.toPath(), ATOMIC_MOVE)
        try {
            directory.syncDirectory()
        } catch (failure: IOException) {
            try {
                Files.move(retired.toPath(), pending.toPath(), ATOMIC_MOVE)
                directory.syncDirectory()
            } catch (rollback: IOException) {
                failure.addSuppressed(rollback)
            }
            throw failure
        }
        // A crash during cleanup leaves a retired directory that the next open can discard.
        runCatching { retired.removeTree() }
    }

    fun discardIncompletePreparation() {
        preparing.removeTree()
        retired.removeTree()
    }

    private companion object {
        const val DATABASE = "xingbaogu.db"
        const val IMAGES = "images"
    }
}
