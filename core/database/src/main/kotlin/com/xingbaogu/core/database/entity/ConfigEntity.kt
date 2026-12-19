package com.xingbaogu.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "config")
internal data class ConfigEntity(
    @PrimaryKey
    val id: Long = 1L,
    val enableHabitMemory: Boolean = true,
    val enableNetwork: Boolean = false,
    val enableMarketSync: Boolean = false,
    val marketSyncInterval: Int = 24,
    val webDavUrl: String? = null,
    val webDavUser: String? = null,
    /** Reserved for schema compatibility. Credentials belong in SecureStore. */
    val webDavPass: String? = null,
    val webDavAutoBackup: Boolean = false,
    val webDavBackupInterval: Int = 7,
    val themeId: Long = 1L,
    val darkMode: Int = 0,
    val monthStartDay: Int = 1,
    val firstLaunchTime: Long,
    val updateTime: Long,
)
