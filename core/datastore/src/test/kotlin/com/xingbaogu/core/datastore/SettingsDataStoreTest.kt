package com.xingbaogu.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.backup.BackupStatus
import com.xingbaogu.core.model.settings.DevicePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

class SettingsDataStoreTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun `new store has device defaults`() = runBlocking {
        withStore { settings ->
            assertEquals(DevicePreferences(), settings.observe().first())
        }
    }

    @Test
    fun `settings persist across reopening and optional fields can be cleared`() = runBlocking {
        val initial = DevicePreferences(
            activeBookId = 42,
            lastBackupStatus = BackupStatus.Success(
                completedAt = 123,
                entry = BackupEntry("archive-id", "杏鲍菇.zip", BackupLocation.WEBDAV, 456, 120),
            ),
            nextBackupAt = 789,
            consecutiveBackupFailures = 2,
        )
        withStore { settings ->
            assertEquals(initial, settings.update { initial })
        }
        withStore { settings ->
            assertEquals(initial, settings.observe().first())
            settings.update { DevicePreferences() }
        }
        withStore { settings ->
            assertEquals(DevicePreferences(), settings.observe().first())
        }
    }

    @Test
    fun `concurrent updates preserve increments and unrelated settings`() = runBlocking {
        withStore { settings ->
            settings.update { it.copy(activeBookId = 7) }
            coroutineScope {
                List(24) {
                    launch(Dispatchers.Default) {
                        settings.update { current ->
                            current.copy(consecutiveBackupFailures = current.consecutiveBackupFailures + 1)
                        }
                    }
                }.joinAll()
            }
            assertEquals(DevicePreferences(activeBookId = 7, consecutiveBackupFailures = 24), settings.observe().first())
        }
    }

    @Test
    fun `failed transform leaves the previous state intact`() = runBlocking {
        withStore { settings ->
            val previous = settings.update { it.copy(lastBackupStatus = BackupStatus.Failure(100)) }
            val failed = runCatching {
                settings.update { error("Injected failure") }
            }
            assertInstanceOf(IllegalStateException::class.java, failed.exceptionOrNull())
            assertEquals(previous, settings.observe().first())
        }
    }

    @Test
    fun `invalid stored backup status is a visible read failure`() = runBlocking {
        withPreferences { store ->
            store.edit { it[stringPreferencesKey("backup_status")] = "invalid" }
            val failed = runCatching { SettingsDataStore(store).observe().first() }
            assertInstanceOf(IOException::class.java, failed.exceptionOrNull())
        }
    }

    private suspend fun withStore(block: suspend (SettingsDataStore) -> Unit) {
        withPreferences { store -> block(SettingsDataStore(store)) }
    }

    private suspend fun withPreferences(block: suspend (DataStore<Preferences>) -> Unit) {
        val job = Job()
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file() }
            block(store)
        } finally {
            job.cancel()
            job.join()
        }
    }

    private fun file() = File(directory, "test.preferences_pb")
}
