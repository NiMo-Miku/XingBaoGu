package com.xingbaogu.backup

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.flatMap
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.domain.repository.ConfigRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class BackupAlarmReceiver : BroadcastReceiver() {
    @Inject internal lateinit var schedules: BackupScheduleController
    @Inject internal lateinit var config: ConfigRepository
    @Inject internal lateinit var dispatchers: AppDispatchers

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) com.xingbaogu.migrateLauncher(context)
        when (intent.action) {
            ACTION_BACKUP_DUE -> {
                val due = intent.getLongExtra(EXTRA_BACKUP_DUE, -1)
                if (due >= 0 && !BackupForegroundService.tryStart(context, due)) {
                    asynchronously { schedules.defer(due) }
                }
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> asynchronously {
                val result = resultOf({ AppError.STORAGE }) { config.get() }.flatMap { it }.flatMap { current ->
                    val interval = current.automaticBackupInterval()
                    if (interval == null) schedules.cancel() else schedules.reconcile(interval, rearmOverdue = true)
                }
                if (result is Result.Failure) {
                    BackupNotifications(context).show(103, "自动备份计划恢复失败，请打开杏鲍菇检查备份设置。")
                }
            }
        }
    }

    private fun asynchronously(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(dispatchers.io).launch {
            try {
                withTimeoutOrNull(8_000) { block() }
            } finally {
                pending.finish()
            }
        }
    }
}
