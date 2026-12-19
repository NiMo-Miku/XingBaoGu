package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.settings.DevicePreferences
import com.xingbaogu.domain.repository.BackupRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import com.xingbaogu.domain.repository.WebDavCredentialStore
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class FakeConfig(initial: Config) : ConfigRepository {
    val state = MutableStateFlow(initial)
    var writeFailure: Result.Failure? = null
    private val mutex = Mutex()

    override fun observe(): Flow<Result<Config>> = flow {
        state.collect { emit(Result.Success(it)) }
    }

    override suspend fun get(): Result<Config> = Result.Success(state.value)

    override suspend fun update(transform: (Config) -> Config): Result<Config> = mutex.withLock {
        writeFailure ?: Result.Success(transform(state.value).also { state.value = it })
    }
}

internal class FakeDevicePreferences : DevicePreferencesRepository {
    val state = MutableStateFlow(DevicePreferences())
    var failure: Exception? = null

    override fun observe(): Flow<Result<DevicePreferences>> = flow {
        failure?.let { throw it }
        state.collect { emit(Result.Success(it)) }
    }

    override suspend fun get(): Result<DevicePreferences> = Result.Success(state.value)

    override suspend fun update(transform: (DevicePreferences) -> DevicePreferences): Result<DevicePreferences> {
        failure?.let { throw it }
        return Result.Success(transform(state.value).also { state.value = it })
    }
}

internal class FakeCredentials : WebDavCredentialStore {
    val presence = MutableStateFlow<Result<Boolean>>(Result.Success(false))
    var password: String? = null
    var writeFailure: Result.Failure? = null
    var clearFailure: Result.Failure? = null
    var beforeSave: suspend () -> Unit = {}

    override fun observeHasCredential(): Flow<Result<Boolean>> = presence
    override suspend fun readPassword(): Result<String?> =
        presence.value as? Result.Failure ?: Result.Success(password)

    override suspend fun savePassword(password: String): Result<Unit> {
        writeFailure?.let { return it }
        beforeSave()
        this.password = password
        presence.value = Result.Success(true)
        return Result.Success(Unit)
    }

    override suspend fun clear(): Result<Unit> {
        clearFailure?.let { return it }
        password = null
        presence.value = Result.Success(false)
        return Result.Success(Unit)
    }
}

internal class FakeBackup : BackupRepository {
    val calls = mutableListOf<Triple<String, String, String>>()
    var result: Result<Unit> = Result.Success(Unit)

    override suspend fun testConnection(url: String, user: String, password: String): Result<Unit> {
        calls += Triple(url, user, password)
        return result
    }

    override suspend fun list(): Result<List<BackupEntry>> = error("Unexpected list")
    override suspend fun upload(name: String, source: InputStream): Result<BackupEntry> = error("Unexpected upload")
    override suspend fun download(entry: BackupEntry, destination: OutputStream): Result<Unit> = error("Unexpected download")
}
