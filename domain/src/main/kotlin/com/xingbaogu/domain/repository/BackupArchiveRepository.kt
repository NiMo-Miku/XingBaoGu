package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.core.model.backup.ImportReport
import com.xingbaogu.core.model.backup.RestorePreview
import com.xingbaogu.core.model.backup.RestoreToken
import java.io.InputStream
import java.io.OutputStream

/** Local archive lifecycle and Xingbaogu CSV transfer. All streams supplied by callers remain caller-owned. */
public interface BackupArchiveRepository {
    /** Creates an archive from a consistent local snapshot with no device credentials. */
    public suspend fun create(name: String, includeImages: Boolean): Result<BackupEntry>
    public suspend fun listLocal(): Result<List<BackupEntry>>
    public suspend fun deleteLocal(entry: BackupEntry): Result<Unit>
    public suspend fun clearLedger(): Result<Unit>

    /** Opens the local archive for the duration of [read] and closes it on every exit. */
    public suspend fun <T> withArchive(entry: BackupEntry, read: suspend (InputStream) -> Result<T>): Result<T>

    /** Stages and validates an archive. A null source selects the existing local [entry]. */
    public suspend fun preview(entry: BackupEntry, source: InputStream? = null): Result<RestorePreview>

    /** Restores the staged archive bound to [token], restoring the original data on failure. */
    public suspend fun confirm(token: RestoreToken): Result<Unit>

    public suspend fun cancel(token: RestoreToken): Result<Unit>
    public suspend fun previewCsv(archiveId: String, source: InputStream): Result<ImportPreview>

    /** Applies all accepted rows from the preview in one transaction. */
    public suspend fun importCsv(token: String): Result<ImportReport>

    public suspend fun cancelCsv(token: String): Result<Unit>
    public suspend fun exportCsv(bookId: Long, destination: OutputStream): Result<Unit>
}
