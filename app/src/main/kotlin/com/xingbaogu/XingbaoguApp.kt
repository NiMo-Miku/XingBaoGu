package com.xingbaogu

import android.app.Application
import com.xingbaogu.backup.BackupScheduleLifecycle
import com.xingbaogu.income.FundIncomeSyncLifecycle
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class XingbaoguApp : Application() {
    @Inject internal lateinit var backupLifecycle: BackupScheduleLifecycle
    @Inject internal lateinit var fundIncomeSyncLifecycle: FundIncomeSyncLifecycle

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(backupLifecycle)
        registerActivityLifecycleCallbacks(fundIncomeSyncLifecycle)
        fundIncomeSyncLifecycle.start()
    }
}
