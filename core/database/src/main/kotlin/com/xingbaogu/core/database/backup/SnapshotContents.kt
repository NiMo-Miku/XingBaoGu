package com.xingbaogu.core.database.backup

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal fun File.prepareForArchive(originalImages: File, archivedImages: File) {
    editDetached { db ->
        db.enableSecureDelete()
        db.execSQL("UPDATE config SET webDavPass = NULL")
        db.replaceAttachmentPaths { path ->
            val source = File(path)
            val relative = if (source.isAbsolute) {
                val root = originalImages.toPath().toAbsolutePath()
                val candidate = source.toPath()
                source.takeIf { candidate.startsWith(root) }?.let { root.relativize(candidate).toString() }
            } else path
            relative?.takeIf { validRelativePath(it) && archivedImages.resolve(it).isFile }
        }
        // The detached copy may contain historical values in free pages from before Config stopped storing passwords.
        db.execSQL("VACUUM")
    }
}

internal fun File.prepareForRestore(images: File, liveImages: File) {
    editDetached { db ->
        db.enableSecureDelete()
        db.execSQL("UPDATE config SET enableNetwork = 0, enableMarketSync = 0, webDavAutoBackup = 0, webDavPass = NULL")
        db.replaceAttachmentPaths { path ->
            corruptUnless(validRelativePath(path), "Invalid attachment reference in snapshot")
            if (Files.isRegularFile(images.resolve(path).toPath(), NOFOLLOW_LINKS)) liveImages.resolve(path).absolutePath
            else null
        }
        db.execSQL("VACUUM")
    }
}

internal fun File.backupMetadata(): Pair<Int, Int> = openDetached(SQLiteDatabase.OPEN_READONLY).use { db ->
    val count = db.rawQuery("SELECT (SELECT COUNT(*) FROM bill) + (SELECT COUNT(*) FROM transfer)", null).use { cursor ->
        check(cursor.moveToFirst())
        val total = cursor.getLong(0)
        corruptUnless(total in 0..Int.MAX_VALUE.toLong(), "Invalid number of ledger entries")
        total.toInt()
    }
    db.version to count
}

private fun SQLiteDatabase.enableSecureDelete() {
    rawQuery("PRAGMA secure_delete=ON", null).use { cursor -> check(cursor.moveToFirst() && cursor.getInt(0) == 1) }
}

private fun SQLiteDatabase.replaceAttachmentPaths(resolve: (String) -> String?) {
    val paths = rawQuery("SELECT DISTINCT imagePath FROM bill WHERE imagePath IS NOT NULL", null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }
    val changes = paths.mapNotNull { path ->
        val replacement = resolve(path)
        if (path == replacement) null else path to replacement
    }
    if (changes.isEmpty()) return
    beginTransaction()
    try {
        // Update by primary key so path replacements cannot cascade into one another.
        val replacement = changes.toMap()
        rawQuery("SELECT id, imagePath FROM bill WHERE imagePath IS NOT NULL", null).use { cursor ->
            val update = compileStatement("UPDATE bill SET imagePath = ? WHERE id = ?")
            update.use {
                while (cursor.moveToNext()) {
                    val path = cursor.getString(1)
                    if (!replacement.containsKey(path)) continue
                    val value = replacement[path]
                    if (value == null) update.bindNull(1) else update.bindString(1, value)
                    update.bindLong(2, cursor.getLong(0))
                    update.executeUpdateDelete()
                }
            }
        }
        setTransactionSuccessful()
    } finally {
        endTransaction()
    }
}
