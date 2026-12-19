package com.xingbaogu.core.model.settings

import com.xingbaogu.core.model.backup.BackupStatus

public data class DevicePreferences public constructor(
    public val activeBookId: Long? = null,
    public val lastBackupStatus: BackupStatus = BackupStatus.Idle,
    public val nextBackupAt: Long? = null,
    public val consecutiveBackupFailures: Int = 0,
    /** 最近一次检查更新的日期（yyyy-MM-dd），每天只在首次启动时自动检查。 */
    public val lastUpdateCheckDate: String? = null,
    /** 下载更新包时使用的 gh 代理前缀；null 或空表示直连 GitHub。 */
    public val ghProxy: String? = null,
)

public data class WebDavSettings public constructor(
    public val url: String? = null,
    public val user: String? = null,
    public val hasCredential: Boolean = false,
)

public data class BackupSchedule public constructor(
    public val enabled: Boolean = false,
    public val intervalDays: Int = 7,
    public val nextRunAt: Long? = null,
)
