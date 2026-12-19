package com.xingbaogu.core.model.backup

import com.xingbaogu.core.model.SnapshotList

public enum class ImportFormat {
    XINGBAOGU_CSV,
    TABLE_CSV,
    EXCEL_XLS,
    LEGACY_SQLITE,
    EXCEL_XLSX,
}

public sealed interface ImportLocation {
    public data class FileRow public constructor(public val lineNumber: Long) : ImportLocation

    public data class LegacyRecord public constructor(
        public val tableName: String,
        public val recordId: Long,
    ) : ImportLocation
}

public data class ImportError public constructor(
    public val location: ImportLocation,
    public val message: String,
)

@ConsistentCopyVisibility
public data class ImportPreview private constructor(
    public val archiveId: String,
    public val token: String,
    public val format: ImportFormat,
    public val importableCount: Int,
    public val skippedCount: Int,
    private val errorsSnapshot: SnapshotList<ImportError>,
    public val summary: String,
    public val zoneId: String,
) {
    public constructor(
        archiveId: String,
        token: String,
        format: ImportFormat,
        importableCount: Int,
        skippedCount: Int,
        errors: List<ImportError> = emptyList(),
        summary: String = "",
        zoneId: String = "UTC",
    ) : this(
        archiveId = archiveId,
        token = token,
        format = format,
        importableCount = importableCount,
        skippedCount = skippedCount,
        errorsSnapshot = SnapshotList(errors),
        summary = summary,
        zoneId = zoneId,
    )

    public val errors: List<ImportError> get() = errorsSnapshot

    public fun copy(
        archiveId: String = this.archiveId,
        token: String = this.token,
        format: ImportFormat = this.format,
        importableCount: Int = this.importableCount,
        skippedCount: Int = this.skippedCount,
        errors: List<ImportError> = this.errors,
    ): ImportPreview = ImportPreview(
        archiveId = archiveId,
        token = token,
        format = format,
        importableCount = importableCount,
        skippedCount = skippedCount,
        errors = errors,
        summary = summary,
        zoneId = zoneId,
    )
}

@ConsistentCopyVisibility
public data class ImportReport private constructor(
    public val format: ImportFormat,
    public val importedCount: Int,
    public val skippedCount: Int,
    private val errorsSnapshot: SnapshotList<ImportError>,
) {
    public constructor(
        format: ImportFormat,
        importedCount: Int,
        skippedCount: Int,
        errors: List<ImportError> = emptyList(),
    ) : this(
        format = format,
        importedCount = importedCount,
        skippedCount = skippedCount,
        errorsSnapshot = SnapshotList(errors),
    )

    public val errors: List<ImportError> get() = errorsSnapshot

    public fun copy(
        format: ImportFormat = this.format,
        importedCount: Int = this.importedCount,
        skippedCount: Int = this.skippedCount,
        errors: List<ImportError> = this.errors,
    ): ImportReport = ImportReport(
        format = format,
        importedCount = importedCount,
        skippedCount = skippedCount,
        errors = errors,
    )
}
