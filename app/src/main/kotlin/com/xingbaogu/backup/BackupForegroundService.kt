package com.xingbaogu.backup

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.backup.BackupStatus
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import com.xingbaogu.domain.usecase.backup.BackupUseCase
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class BackupForegroundService : Service() {
    @Inject internal lateinit var backup: BackupUseCase
    @Inject internal lateinit var schedules: BackupScheduleController
    @Inject internal lateinit var config: ConfigRepository
    @Inject internal lateinit var device: DevicePreferencesRepository
    @Inject internal lateinit var dispatchers: AppDispatchers

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notifications by lazy { BackupNotifications(this) }
    private var running: Job? = null
    private var currentDue = -1L
    private var timedOut = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val due = intent?.getLongExtra(EXTRA_BACKUP_DUE, -1L) ?: -1L
        if (running?.isActive == true) return START_NOT_STICKY
        if (due < 0L || timedOut) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = notifications.progress()
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(PROGRESS_ID, notification)
            }
        } catch (_: IllegalStateException) {
            deferAndStop(due)
            return START_NOT_STICKY
        } catch (_: SecurityException) {
            deferAndStop(due)
            return START_NOT_STICKY
        }

        currentDue = due
        running = scope.launch {
            try {
                withContext(dispatchers.io) { runBackup(due) }
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        timedOut = true
        running?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        val due = currentDue
        if (due >= 0L) {
            // The platform requires an immediate stop. The process can still save the outcome.
            CoroutineScope(dispatchers.io).launch {
                running?.join()
                val next = schedules.next()
                if (next is Result.Success && next.value == due) {
                    schedules.defer(due)
                } else {
                    recordFailure(AppError.TIMEOUT)
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runBackup(due: Long) {
        val interval = try {
            when (val current = config.get()) {
                is Result.Failure -> {
                    notifyScheduleError()
                    return
                }
                is Result.Success -> current.value.automaticBackupInterval()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notifyScheduleError()
            return
        }
        if (interval == null) {
            if (schedules.cancel() is Result.Failure) notifyScheduleError()
            return
        }

        when (val claim = schedules.claim(due, interval)) {
            is Result.Failure -> {
                notifyScheduleError()
                return
            }
            is Result.Success -> if (!claim.value) return
        }

        when (val result = withTimeoutOrNull(BACKUP_TIMEOUT_MILLIS) {
            backup(location = BackupLocation.WEBDAV, automatic = true)
        }) {
            null -> recordFailure(AppError.TIMEOUT)
            is Result.Success -> notifications.cancel(FAILURE_ID)
            is Result.Failure -> if (result.error != AppError.NETWORK_DISABLED) {
                val preferences = (device.get() as? Result.Success)?.value
                if (preferences?.lastBackupStatus is BackupStatus.Failure) {
                    notifyFailure(result.error, preferences.consecutiveBackupFailures)
                } else {
                    recordFailure(result.error)
                }
            }
        }
    }

    private suspend fun recordFailure(error: AppError) {
        val saved = device.update {
            it.copy(
                lastBackupStatus = BackupStatus.Failure(System.currentTimeMillis()),
                consecutiveBackupFailures = it.consecutiveBackupFailures.coerceAtMost(Int.MAX_VALUE - 1) + 1,
            )
        }
        when (saved) {
            is Result.Success -> notifyFailure(error, saved.value.consecutiveBackupFailures)
            is Result.Failure -> notifyScheduleError()
        }
    }

    private fun notifyFailure(error: AppError, count: Int) {
        if (count < 3) return
        val reason = when (error) {
            AppError.AUTHENTICATION -> "请检查 WebDAV 账号和应用密码。"
            AppError.PERMISSION_DENIED -> "请检查 WebDAV 目录权限。"
            AppError.QUOTA_EXCEEDED -> "请清理 WebDAV 存储空间。"
            AppError.TIMEOUT -> "备份超时，请检查连接后手动重试。"
            AppError.NETWORK -> "请检查网络和 WebDAV 服务。"
            AppError.STORAGE -> "请检查设备存储空间。"
            else -> "请打开杏鲍菇查看备份设置。"
        }
        notifications.show(FAILURE_ID, "自动备份已连续失败 ${count} 次。$reason")
    }

    private fun notifyScheduleError() = notifications.show(
        FAILURE_ID, "自动备份状态无法更新，请打开杏鲍菇检查备份设置。",
    )

    private fun deferAndStop(due: Long) {
        CoroutineScope(dispatchers.io).launch { schedules.defer(due) }
        stopSelf()
    }

    internal companion object {
        private const val PROGRESS_ID = 101
        private const val FAILURE_ID = 104
        private const val BACKUP_TIMEOUT_MILLIS = 10 * 60 * 1_000L

        fun tryStart(context: Context, due: Long): Boolean = try {
            val intent = Intent(context, BackupForegroundService::class.java).putExtra(EXTRA_BACKUP_DUE, due)
            context.startForegroundService(intent) != null
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
