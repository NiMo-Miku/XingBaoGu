package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.settings.DevicePreferences
import kotlinx.coroutines.flow.Flow

/** Device preferences and backup status that stay outside the database archive. */
public interface DevicePreferencesRepository {
    public fun observe(): Flow<Result<DevicePreferences>>
    public suspend fun get(): Result<DevicePreferences>

    /** Applies a side-effect-free field update atomically to the latest value. */
    public suspend fun update(transform: (DevicePreferences) -> DevicePreferences): Result<DevicePreferences>
}
