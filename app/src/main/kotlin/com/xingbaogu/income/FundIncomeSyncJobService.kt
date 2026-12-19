package com.xingbaogu.income

import android.app.job.JobParameters
import android.app.job.JobService
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.SyncTrigger
import com.xingbaogu.domain.usecase.asset.SyncFundIncomeUseCase
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@AndroidEntryPoint
class FundIncomeSyncJobService : JobService() {
    @Inject internal lateinit var sync: SyncFundIncomeUseCase
    @Inject internal lateinit var events: FundIncomeSyncEvents
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = scope.launch {
            val retry = try {
                when (val result = sync(null, SyncTrigger.SCHEDULED)) {
                    is Result.Success -> {
                        if (result.value.results.any { it.syncedDays > 0 }) events.notifyChanged()
                        false // 缺行情由下一小时周期重试。
                    }
                    is Result.Failure -> result.error != AppError.NETWORK_DISABLED
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                true
            }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        running = null
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
