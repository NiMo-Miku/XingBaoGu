package com.xingbaogu

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.di.AppBackends
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupScheduleTest {
    @Test
    fun scheduleAndCancelArePersisted() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = EntryPointAccessors.fromApplication(context, AppBackends::class.java)
        val schedules = app.schedules()
        try {
            val scheduled = schedules.schedule(7) as Result.Success
            assertTrue(scheduled.value > System.currentTimeMillis())
            assertEquals(scheduled.value, (schedules.next() as Result.Success).value)
        } finally {
            assertTrue(schedules.cancel() is Result.Success)
        }
        assertNull((schedules.next() as Result.Success).value)
    }
}

