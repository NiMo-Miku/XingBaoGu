package com.xingbaogu.core.datastore

import androidx.datastore.core.CorruptionException
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.core.model.settings.DevicePreferences
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class DevicePreferencesRepositoryAdapter(private val settings: SettingsDataStore) : DevicePreferencesRepository {
    override fun observe(): Flow<Result<DevicePreferences>> = settings.observe()
        .map<DevicePreferences, Result<DevicePreferences>> { Result.Success(it) }
        .catch { failure ->
            if (failure is CancellationException || failure !is Exception) throw failure
            emit(Result.Failure(preferenceError(failure)))
        }

    override suspend fun get(): Result<DevicePreferences> = resultOf(::preferenceError) {
        settings.observe().first()
    }

    override suspend fun update(transform: (DevicePreferences) -> DevicePreferences): Result<DevicePreferences> =
        resultOf(::preferenceError) { settings.update(transform) }
}

private fun preferenceError(failure: Exception): AppError = when (failure) {
    is CorruptionException -> AppError.CORRUPT_DATA
    is IllegalArgumentException -> AppError.VALIDATION
    else -> AppError.STORAGE
}
