package com.xingbaogu.core.model

public data class Config public constructor(
    public val id: Long = 1L,

    public val enableHabitMemory: Boolean = true,

    public val enableNetwork: Boolean = false,
    public val enableMarketSync: Boolean = false,
    public val marketSyncInterval: Int = 24,

    public val webDavUrl: String? = null,
    public val webDavUser: String? = null,
    public val webDavAutoBackup: Boolean = false,
    public val webDavBackupInterval: Int = 7,

    public val themeId: Long = 1L,
    public val darkMode: Int = 0,
    public val monthStartDay: Int = 1,

    public val firstLaunchTime: Long,
    public val updateTime: Long,
)
