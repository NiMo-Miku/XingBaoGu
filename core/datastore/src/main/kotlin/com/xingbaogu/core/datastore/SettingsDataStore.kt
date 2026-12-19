package com.xingbaogu.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.xingbaogu.core.model.settings.DevicePreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File

/** Device-local state. Backed by a single process-wide DataStore in noBackupFilesDir. */
class SettingsDataStore internal constructor(private val store: DataStore<Preferences>) {
    /** Read errors propagate to the caller. */
    fun observe(): Flow<DevicePreferences> = store.data.map(SettingsKeys::read).distinctUntilChanged()

    /** Reads and writes in one transaction. A failed transform leaves the previous state intact. */
    suspend fun update(transform: (DevicePreferences) -> DevicePreferences): DevicePreferences {
        val updated = store.edit { preferences ->
            SettingsKeys.write(preferences, transform(SettingsKeys.read(preferences)))
        }
        return SettingsKeys.read(updated)
    }

    companion object {
        private const val FILE_NAME = "device_settings.preferences_pb"
        private var instance: SettingsDataStore? = null

        @Synchronized
        fun getInstance(context: Context): SettingsDataStore = instance ?: run {
            val file = File(context.applicationContext.noBackupFilesDir, FILE_NAME)
            SettingsDataStore(PreferenceDataStoreFactory.create { file }).also { instance = it }
        }
    }
}
