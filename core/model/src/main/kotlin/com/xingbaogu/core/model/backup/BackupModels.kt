package com.xingbaogu.core.model.backup

/** Metadata carried by manifest.json in a Xingbaogu archive. */
public data class BackupManifest public constructor(
    public val app: String = "Xingbaogu",
    public val version: String,
    public val dbVersion: Int,
    public val createdAt: Long,
    public val deviceName: String,
    public val recordCount: Int,
    public val checksum: String,
)

public enum class BackupLocation {
    LOCAL,
    WEBDAV,
}

public data class BackupEntry public constructor(
    public val archiveId: String,
    public val name: String,
    public val location: BackupLocation,
    public val sizeBytes: Long?,
    public val modifiedAt: Long?,
)

/** An opaque confirmation bound to the archive and checksum verified during preview. */
public data class RestoreToken public constructor(
    public val id: String,
    public val archiveId: String,
    public val checksum: String,
)

public data class RestorePreview public constructor(
    public val entry: BackupEntry,
    public val manifest: BackupManifest,
    public val token: RestoreToken,
    public val requiresMigration: Boolean,
)

public sealed interface BackupStatus {
    public data object Idle : BackupStatus

    public data class Running public constructor(public val startedAt: Long) : BackupStatus

    public data class Success public constructor(
        public val completedAt: Long,
        public val entry: BackupEntry,
    ) : BackupStatus

    public data class Failure public constructor(public val failedAt: Long) : BackupStatus
}
