package com.xingbaogu.core.datastore

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.map
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.domain.repository.WebDavCredentialStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

class WebDavCredentialStoreAdapter(private val secureStore: SecureStore) : WebDavCredentialStore {
    override fun observeHasCredential(): Flow<Result<Boolean>> = changes.map {
        readPassword().map { !it.isNullOrEmpty() }
    }.distinctUntilChanged()

    override suspend fun readPassword(): Result<String?> = resultOf({ AppError.CORRUPT_DATA }) {
        secureStore.readWebDavPassword()?.takeUnless(String::isEmpty)
    }

    override suspend fun savePassword(password: String): Result<Unit> {
        if (password.isEmpty()) return Result.Failure(AppError.VALIDATION)
        return mutate { secureStore.writeWebDavPassword(password) }
    }

    override suspend fun clear(): Result<Unit> = mutate(secureStore::clearWebDavPassword)

    private suspend fun mutate(action: suspend () -> Unit): Result<Unit> = resultOf({ AppError.STORAGE }) {
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            action()
            changes.update { it + 1 }
        }
        currentCoroutineContext().ensureActive()
    }

    private companion object {
        // All adapters over the process-wide credential file refresh after a write.
        val changes = MutableStateFlow(0L)
    }
}
