package com.xingbaogu.core.database

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.database.seed.seedForBuild
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DebugSeedRegressionTest {
    @Test
    fun debugSeedUsesGeneratedCategoryIdsAndImportsEverySample() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val markerDirectory = File(instrumentation.targetContext.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val context = object : ContextWrapper(instrumentation.targetContext) {
            override fun getAssets() = instrumentation.context.assets
            override fun getNoBackupFilesDir() = markerDirectory
        }
        val database = Room.inMemoryDatabaseBuilder(context, XingbaoguDatabase::class.java).build()
        try {
            seedForBuild(context, database, 1)
            val book = database.bookDao().list().single()
            val bills = database.billDao().listInRange(book.id, 0, Long.MAX_VALUE)
            assertEquals(120, bills.size)
            assertTrue(bills.all { (it.childCategoryId ?: 0) > 0 })
            seedForBuild(context, database, 2)
            assertEquals(120, database.billDao().listInRange(book.id, 0, Long.MAX_VALUE).size)
        } finally {
            database.close()
            markerDirectory.deleteRecursively()
        }
    }
}
