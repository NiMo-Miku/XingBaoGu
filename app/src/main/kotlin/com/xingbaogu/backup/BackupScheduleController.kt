package com.xingbaogu.backup

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class BackupScheduleController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val device: DevicePreferencesRepository,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val lock = Mutex()

    /** Replaces the current alarm. The saved timestamp identifies this dispatch across process restarts. */
    suspend fun schedule(intervalDays: Int): Result<Long> {
        if (intervalDays <= 0) return Result.Failure(AppError.VALIDATION)
        return updateAlarm { arm(nextBackupTime(System.currentTimeMillis(), intervalDays)) }
    }

    suspend fun cancel(): Result<Unit> = updateAlarm {
        alarms.cancel(alarmIntent())
        clearDeferredBackup()
        when (val result = device.update { it.copy(nextBackupAt = null) }) {
            is Result.Success -> Result.Success(Unit)
            is Result.Failure -> result
        }
    }

    suspend fun next(): Result<Long?> = when (val result = device.get()) {
        is Result.Success -> Result.Success(result.value.nextBackupAt)
        is Result.Failure -> result
    }

    /** Boot can recreate an alarm but cannot launch a dataSync foreground service on Android 15. */
    internal suspend fun reconcile(intervalDays: Int, rearmOverdue: Boolean): Result<Long> = updateAlarm {
        when (val saved = next()) {
            is Result.Failure -> saved
            is Result.Success -> {
                val now = System.currentTimeMillis()
                val due = saved.value ?: nextBackupTime(now, intervalDays)
                if (due <= now && !rearmOverdue) Result.Success(due) else arm(due)
            }
        }
    }

    /** A stale intent must not consume a replacement alarm after settings change. */
    internal suspend fun claim(due: Long, intervalDays: Int): Result<Boolean> = updateAlarm {
        when (val saved = next()) {
            is Result.Failure -> saved
            is Result.Success -> {
                if (saved.value != due || due > System.currentTimeMillis()) {
                    Result.Success(false)
                } else {
                    when (val result = arm(nextBackupTime(System.currentTimeMillis(), intervalDays))) {
                        is Result.Failure -> result
                        is Result.Success -> {
                            clearDeferredBackup()
                            Result.Success(true)
                        }
                    }
                }
            }
        }
    }

    internal suspend fun defer(due: Long) = lock.withLock {
        // The overdue timestamp stays in DataStore and is retried when an activity resumes.
        if ((next() as? Result.Success)?.value == due) {
            BackupNotifications(context).show(DEFERRED_NOTICE, "系统暂缓了自动备份，下次打开杏鲍菇时继续。")
        }
    }

    private fun clearDeferredBackup() = BackupNotifications(context).cancel(DEFERRED_NOTICE)

    private suspend fun arm(due: Long): Result<Long> {
        val pending = alarmIntent(due)
        val trigger = maxOf(due, System.currentTimeMillis() + 1_000)
        var exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        if (exact) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            } catch (_: SecurityException) {
                exact = false
            }
        }
        if (!exact) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
        return when (val saved = device.update { it.copy(nextBackupAt = due) }) {
            is Result.Success -> Result.Success(due)
            is Result.Failure -> {
                alarms.cancel(pending)
                saved
            }
        }
    }

    private fun alarmIntent(due: Long? = null): PendingIntent {
        val intent = Intent(context, BackupAlarmReceiver::class.java).setAction(ACTION_BACKUP_DUE)
        if (due != null) intent.putExtra(EXTRA_BACKUP_DUE, due)
        val flags = PendingIntent.FLAG_IMMUTABLE or if (due != null) PendingIntent.FLAG_UPDATE_CURRENT else 0
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    private suspend fun <T> updateAlarm(block: suspend () -> Result<T>): Result<T> = lock.withLock {
        withContext(NonCancellable) {
            try {
                block()
            } catch (_: SecurityException) {
                Result.Failure(AppError.PERMISSION_DENIED)
            } catch (_: IllegalStateException) {
                Result.Failure(AppError.STORAGE)
            }
        }
    }

    private companion object {
        const val DEFERRED_NOTICE = 102
    }
}

internal const val ACTION_BACKUP_DUE = "com.xingbaogu.action.BACKUP_DUE"
internal const val EXTRA_BACKUP_DUE = "com.xingbaogu.extra.BACKUP_DUE"

internal fun Config.automaticBackupInterval(): Int? = webDavBackupInterval.takeIf {
    enableNetwork && webDavAutoBackup && !webDavUrl.isNullOrBlank() && !webDavUser.isNullOrBlank() && it > 0
}

internal fun nextBackupTime(now: Long, intervalDays: Int): Long {
    require(intervalDays > 0)
    val interval = Duration.ofDays(intervalDays.toLong()).toMillis()
    return now.coerceAtMost(Long.MAX_VALUE - interval) + interval
}
