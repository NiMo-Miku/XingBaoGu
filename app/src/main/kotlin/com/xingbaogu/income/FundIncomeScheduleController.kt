package com.xingbaogu.income

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 系统持久化周期任务：联网后补算，允许 Doze/省电延后，不依赖精确闹钟权限。 */
@Singleton
class FundIncomeScheduleController @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scheduler = context.getSystemService(JobScheduler::class.java)

    fun reconcile(enabled: Boolean) {
        if (!enabled) {
            scheduler.cancel(JOB_ID)
            return
        }
        if (scheduler.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, FundIncomeSyncJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setPeriodic(3_600_000L, 900_000L)
            .setBackoffCriteria(900_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build()
        runCatching { scheduler.schedule(job) }
            .onSuccess { result ->
                if (result != JobScheduler.RESULT_SUCCESS) {
                    Log.w("FundIncomeSchedule", "系统未接受收益同步计划，将在前台补偿")
                }
            }
            .onFailure { Log.w("FundIncomeSchedule", "收益同步计划注册失败，将在前台补偿", it) }
    }

    private companion object { const val JOB_ID = 204 }
}
