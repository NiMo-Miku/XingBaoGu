package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import kotlinx.coroutines.flow.Flow

/** Credentials for use by backup and connection use cases. Settings observe presence only. */
public interface WebDavCredentialStore {
    public fun observeHasCredential(): Flow<Result<Boolean>>
    public suspend fun readPassword(): Result<String?>
    public suspend fun savePassword(password: String): Result<Unit>
    public suspend fun clear(): Result<Unit>
}
