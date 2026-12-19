package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.flatMap
import com.xingbaogu.core.common.result.map
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.settings.WebDavSettings
import com.xingbaogu.domain.repository.BackupRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.WebDavCredentialStore
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerFlow
import com.xingbaogu.domain.usecase.requireValue
import java.net.URI
import java.net.URISyntaxException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

public class ConfigureWebDavUseCase(
    private val config: ConfigRepository,
    private val credentials: WebDavCredentialStore,
    private val backup: BackupRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public fun observe(): Flow<Result<WebDavSettings>> = dispatchers.ledgerFlow {
        combine(config.observe(), credentials.observeHasCredential()) { settings, presence ->
            if (settings is Result.Failure) return@combine settings
            if (presence is Result.Failure) return@combine presence
            // The two flows can deliver changes in a different order from the writes.
            WebDavConfigurationLock.withLock {
                config.get().flatMap { current ->
                    credentials.observeHasCredential().first().map { hasCredential ->
                        WebDavSettings(
                            url = current.webDavUrl,
                            user = current.webDavUser,
                            hasCredential = hasCredential && !current.webDavUrl.isNullOrBlank() &&
                                !current.webDavUser.isNullOrBlank(),
                        )
                    }
                }
            }
        }.distinctUntilChanged()
    }

    public suspend fun saveCredentials(url: String, user: String, password: String): Result<Unit> =
        dispatchers.ledgerCall {
            val address = url.trim()
            val username = user.trim()
            validateConnection(address, username, password)
            editCredentials {
                val current = config.get().requireValue()
                if (current.webDavUrl != address || current.webDavUser != username) {
                    // A failed or interrupted replacement leaves the password absent until the user reconfigures.
                    credentials.clear().requireValue()
                    config.update { it.copy(webDavUrl = address, webDavUser = username) }.requireValue()
                }
                credentials.savePassword(password).requireValue()
            }
        }

    public suspend fun clearCredentials(): Result<Unit> = dispatchers.ledgerCall {
        editCredentials { credentials.clear().requireValue() }
    }

    /** Tests the form values without persisting them. */
    public suspend fun testConnection(url: String, user: String, password: String): Result<Unit> =
        dispatchers.ledgerCall {
            config.get().requireValue().requireNetwork()
            val address = url.trim()
            val username = user.trim()
            validateConnection(address, username, password)
            backup.testConnection(address, username, password).requireValue()
        }

    public suspend fun testConnection(): Result<Unit> = dispatchers.ledgerCall {
        val (url, user, password) = WebDavConfigurationLock.withLock {
            val current = config.get().requireValue()
            current.requireNetwork()
            val url = requireNotNull(current.webDavUrl)
            val user = requireNotNull(current.webDavUser)
            val password = credentials.readPassword().requireValue()
                ?: throw LedgerFailure(AppError.AUTHENTICATION)
            validateConnection(url, user, password)
            Triple(url, user, password)
        }
        backup.testConnection(url, user, password).requireValue()
    }

    private suspend fun editCredentials(action: suspend () -> Unit) {
        WebDavConfigurationLock.withLock {
            // Finish the local replacement once started, even if its caller is cancelled.
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) { action() }
        }
        currentCoroutineContext().ensureActive()
    }
}

/** Serializes edits and transport reads of the identity and password stored in separate repositories. */
public object WebDavConfigurationLock {
    private val mutex = Mutex()

    public suspend fun <T> withLock(action: suspend () -> T): T = mutex.withLock { action() }
}

private fun Config.requireNetwork() {
    if (!enableNetwork) throw LedgerFailure(AppError.NETWORK_DISABLED)
}

private fun validateConnection(url: String, user: String, password: String) {
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        throw IllegalArgumentException("Invalid WebDAV URL")
    }
    require(uri.scheme.equals("https", ignoreCase = true) && uri.host != null && uri.rawUserInfo == null &&
        uri.rawQuery == null && uri.rawFragment == null && (uri.port == -1 || uri.port in 1..65535))
    require(user.isNotBlank() && ':' !in user && user.none(Char::isISOControl))
    require(password.isNotEmpty())
}
