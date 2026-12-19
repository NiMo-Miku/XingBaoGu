package com.xingbaogu.core.datastore

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.backup.BackupStatus
import com.xingbaogu.core.model.settings.DevicePreferences
import java.io.IOException

internal object SettingsKeys {
    private val activeBookId = longPreferencesKey("active_book_id")
    private val nextBackupAt = longPreferencesKey("next_backup_at")
    private val consecutiveBackupFailures = intPreferencesKey("consecutive_backup_failures")
    private val backupStatus = stringPreferencesKey("backup_status")
    private val backupStatusAt = longPreferencesKey("backup_status_at")
    private val archiveId = stringPreferencesKey("backup_archive_id")
    private val archiveName = stringPreferencesKey("backup_archive_name")
    private val archiveLocation = stringPreferencesKey("backup_archive_location")
    private val archiveSize = longPreferencesKey("backup_archive_size")
    private val archiveModifiedAt = longPreferencesKey("backup_archive_modified_at")
    private val lastUpdateCheckDate = stringPreferencesKey("last_update_check_date")
    private val ghProxy = stringPreferencesKey("gh_proxy")

    fun read(preferences: Preferences): DevicePreferences = DevicePreferences(
        activeBookId = preferences[activeBookId],
        lastBackupStatus = readBackupStatus(preferences),
        nextBackupAt = preferences[nextBackupAt],
        consecutiveBackupFailures = preferences[consecutiveBackupFailures] ?: 0,
        lastUpdateCheckDate = preferences[lastUpdateCheckDate],
        ghProxy = preferences[ghProxy],
    )

    fun write(preferences: MutablePreferences, value: DevicePreferences) {
        preferences.putOrRemove(activeBookId, value.activeBookId)
        preferences.putOrRemove(nextBackupAt, value.nextBackupAt)
        preferences[consecutiveBackupFailures] = value.consecutiveBackupFailures
        preferences.putOrRemove(lastUpdateCheckDate, value.lastUpdateCheckDate)
        preferences.putOrRemove(ghProxy, value.ghProxy?.takeIf(String::isNotBlank))
        writeBackupStatus(preferences, value.lastBackupStatus)
    }

    private fun readBackupStatus(preferences: Preferences): BackupStatus = when (preferences[backupStatus]) {
        null -> BackupStatus.Idle
        "running" -> BackupStatus.Running(preferences.requireValue(backupStatusAt))
        "failure" -> BackupStatus.Failure(preferences.requireValue(backupStatusAt))
        "success" -> BackupStatus.Success(
            completedAt = preferences.requireValue(backupStatusAt),
            entry = BackupEntry(
                archiveId = preferences.requireValue(archiveId),
                name = preferences.requireValue(archiveName),
                location = when (preferences.requireValue(archiveLocation)) {
                    "local" -> BackupLocation.LOCAL
                    "webdav" -> BackupLocation.WEBDAV
                    else -> throw IOException("Unknown backup archive location")
                },
                sizeBytes = preferences[archiveSize],
                modifiedAt = preferences[archiveModifiedAt],
            ),
        )
        else -> throw IOException("Unknown backup status")
    }

    private fun writeBackupStatus(preferences: MutablePreferences, status: BackupStatus) {
        val (kind, timestamp, entry) = when (status) {
            BackupStatus.Idle -> Triple(null, null, null)
            is BackupStatus.Running -> Triple("running", status.startedAt, null)
            is BackupStatus.Failure -> Triple("failure", status.failedAt, null)
            is BackupStatus.Success -> Triple("success", status.completedAt, status.entry)
        }
        val location = when (entry?.location) {
            BackupLocation.LOCAL -> "local"
            BackupLocation.WEBDAV -> "webdav"
            null -> null
        }
        preferences.putOrRemove(backupStatus, kind)
        preferences.putOrRemove(backupStatusAt, timestamp)
        preferences.putOrRemove(archiveId, entry?.archiveId)
        preferences.putOrRemove(archiveName, entry?.name)
        preferences.putOrRemove(archiveLocation, location)
        preferences.putOrRemove(archiveSize, entry?.sizeBytes)
        preferences.putOrRemove(archiveModifiedAt, entry?.modifiedAt)
    }

    private fun <T> Preferences.requireValue(key: Preferences.Key<T>): T =
        this[key] ?: throw IOException("Missing device preference: ${key.name}")

    private fun <T> MutablePreferences.putOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else this[key] = value
    }
}
