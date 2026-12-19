package com.xingbaogu.income

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.SyncTrigger
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.usecase.asset.SyncFundIncomeUseCase
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.ZonedDateTime

/**
 * 前台进入、跨午夜与每小时补偿同步；后台由持久化 JobScheduler 任务补算。
 * 领域层负责缺失行情重试、连续日期游标与重复入账保护。
 */
@Singleton
class FundIncomeSyncLifecycle @Inject constructor(
    private val syncFundIncome: SyncFundIncomeUseCase,
    private val config: ConfigRepository,
    private val schedules: FundIncomeScheduleController,
    private val events: FundIncomeSyncEvents,
) : Application.ActivityLifecycleCallbacks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running: Job? = null
    private var ticker: Job? = null
    private var watcher: Job? = null
    private var started = 0
    private var refreshRequested = false

    fun start() {
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            config.observe().map { result ->
                (result as? Result.Success)?.value?.let { it.enableNetwork && it.enableMarketSync }
            }.distinctUntilChanged().collect { allowed ->
                if (allowed != null) schedules.reconcile(allowed)
                if (allowed == true && started > 0) sync()
            }
        }
    }

    override fun onActivityStarted(activity: Activity) {
        started++
        start()
        sync(refreshOnCompletion = true)
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                val now = ZonedDateTime.now()
                val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                delay(minOf(3_600_000L, Duration.between(now, midnight).toMillis()).coerceAtLeast(1_000L))
                sync()
            }
        }
    }

    private fun sync(refreshOnCompletion: Boolean = false) {
        refreshRequested = refreshRequested || refreshOnCompletion
        if (running?.isActive == true) return
        running = scope.launch {
            val result = syncFundIncome(null, SyncTrigger.SCHEDULED)
            if (refreshRequested || result is Result.Success && result.value.results.any { it.syncedDays > 0 }) {
                events.notifyChanged()
            }
            refreshRequested = false
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        if (started == 0) { ticker?.cancel(); ticker = null }
    }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
