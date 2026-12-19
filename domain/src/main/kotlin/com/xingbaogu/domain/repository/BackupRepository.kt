package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupEntry
import java.io.InputStream
import java.io.OutputStream

/** Remote WebDAV transport. Call only after the use case verifies explicit network permission. */
public interface BackupRepository {
    public suspend fun testConnection(url: String, user: String, password: String): Result<Unit>
    public suspend fun list(): Result<List<BackupEntry>>

    /** Reads [source] for this call only. The caller owns the stream. */
    public suspend fun upload(name: String, source: InputStream): Result<BackupEntry>

    /** Writes to [destination] for this call only. The caller owns the stream. */
    public suspend fun download(entry: BackupEntry, destination: OutputStream): Result<Unit>
}
