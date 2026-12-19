package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.core.model.backup.ImportReport
import java.io.InputStream

/** Stages and maps supported legacy formats through the importer. */
public interface LegacyImportRepository {
    /** Reads the source during this call. The caller owns the stream. */
    public suspend fun preview(archiveId: String, source: InputStream): Result<ImportPreview>

    /** Atomically imports the rows bound to the preview token. */
    public suspend fun confirm(token: String): Result<ImportReport>

    public suspend fun cancel(token: String): Result<Unit>
}
