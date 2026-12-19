package com.xingbaogu

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log

internal fun migrateLauncher(context: Context) {
    try {
        val manager = context.packageManager
        val material = ComponentName(context, "com.xingbaogu.LauncherMd")
        val legacy = ComponentName(context, "com.xingbaogu.LauncherCrt")
        if (manager.getComponentEnabledSetting(material) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            manager.setComponentEnabledSetting(material, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        }
        if (manager.getComponentEnabledSetting(legacy) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            manager.setComponentEnabledSetting(legacy, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    } catch (failure: RuntimeException) {
        Log.w("LauncherMigration", "桌面入口迁移失败，将在下次启动时重试", failure)
    }
}
