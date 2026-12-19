package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import kotlinx.coroutines.flow.Flow

/** Database-backed application settings, excluding secrets. */
public interface ConfigRepository {
    public fun observe(): Flow<Result<Config>>
    public suspend fun get(): Result<Config>

    /** Applies a side-effect-free field update to the latest value in the same transaction. */
    public suspend fun update(transform: (Config) -> Config): Result<Config>
}
