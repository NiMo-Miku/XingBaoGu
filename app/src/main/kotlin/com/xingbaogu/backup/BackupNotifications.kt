package com.xingbaogu.backup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

internal class BackupNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun progress(): Notification = build(PROGRESS, "正在自动备份到 WebDAV", ongoing = true)

    fun show(id: Int, message: String) {
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(id, build(RESULT, message, ongoing = false))
        } catch (_: SecurityException) {
            // Notification permission can change between the check and dispatch.
        }
    }

    fun cancel(id: Int) = manager.cancel(id)

    private fun build(channel: String, message: String, ongoing: Boolean): Notification {
        val name = if (ongoing) "正在备份" else "备份结果"
        manager.createNotificationChannel(NotificationChannel(channel, name, NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("杏鲍菇备份")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .build()
    }

    private companion object {
        const val PROGRESS = "backup_progress"
        const val RESULT = "backup_result"
    }
}
