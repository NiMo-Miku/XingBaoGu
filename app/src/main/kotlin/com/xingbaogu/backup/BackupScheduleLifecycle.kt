package com.xingbaogu.backup

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.domain.repository.ConfigRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal class BackupScheduleLifecycle @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: ConfigRepository,
    private val schedules: BackupScheduleController,
) : Application.ActivityLifecycleCallbacks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null
    private var previousInterval: Int? = null

    override fun onActivityResumed(activity: Activity) {
        if (watcher?.isActive != true) {
            watcher = scope.launch {
                config.observe().map { result ->
                    when (result) {
                        is Result.Success -> Result.Success(result.value.automaticBackupInterval())
                        is Result.Failure -> result
                    }
                }
                    .distinctUntilChanged()
                    .collect { result ->
                        when (result) {
                            is Result.Success -> sync(result.value)
                            is Result.Failure -> notifyError()
                        }
                    }
            }
        } else {
            scope.launch { sync(previousInterval) }
        }
    }

    private suspend fun sync(interval: Int?) {
        if (interval == null) {
            if (schedules.cancel() is Result.Failure) notifyError()
            previousInterval = null
            return
        }
        val previous = previousInterval
        val result = if (previous != null && previous != interval) schedules.schedule(interval)
        else schedules.reconcile(interval, rearmOverdue = false)
        when (result) {
            is Result.Failure -> notifyError()
            is Result.Success -> {
                previousInterval = interval
                resumeDueBackup(result.value)
            }
        }
    }

    private suspend fun resumeDueBackup(due: Long) {
        if (due <= System.currentTimeMillis() && !BackupForegroundService.tryStart(context, due)) {
            schedules.defer(due)
        }
    }

    private fun notifyError() = BackupNotifications(context).show(103, "自动备份计划无法更新，请检查备份设置。")

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
