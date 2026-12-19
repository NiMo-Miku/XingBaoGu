package com.xingbaogu.core.network.webdav

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.network.HttpClientProvider
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.NetworkPurpose
import com.xingbaogu.domain.repository.BackupRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.WebDavCredentialStore
import com.xingbaogu.domain.usecase.settings.WebDavConfigurationLock
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Base64
import okhttp3.OkHttpClient

public class WebDavRepositoryAdapter internal constructor(
    private val config: ConfigRepository,
    private val credentials: WebDavCredentialStore,
    private val http: OkHttpClient,
) : BackupRepository {
    public constructor(config: ConfigRepository, credentials: WebDavCredentialStore) :
        this(config, credentials, HttpClientProvider.webDav)

    override suspend fun testConnection(url: String, user: String, password: String): Result<Unit> = webDavResult {
        requireNetworkEnabled()
        val dav = WebDavConfig(url, user, password)
        val client = WebDavClient(dav, NetworkAccessGate {
            requireNetworkEnabled()
            true
        }, http)
        client.ensureDirectory(DIRECTORY)
        client.testConnection(DIRECTORY)
    }

    override suspend fun list(): Result<List<BackupEntry>> = webDavResult {
        val session = openSession()
        session.client.propFind("$DIRECTORY/", depth = 1)
            .mapNotNull(session::toBackupEntry).distinctBy(BackupEntry::archiveId)
    }

    override suspend fun upload(name: String, source: InputStream): Result<BackupEntry> = webDavResult {
        require(isBackupName(name))
        val session = openSession()
        session.client.ensureDirectory(DIRECTORY)
        val stream = UploadStream(source)
        session.client.upload("$DIRECTORY/$name") { stream }
        session.entry(name, stream.bytesRead, modifiedAt = null)
    }

    override suspend fun download(entry: BackupEntry, destination: OutputStream): Result<Unit> = webDavResult {
        require(entry.location == BackupLocation.WEBDAV && isBackupName(entry.name))
        val session = openSession()
        if (entry.archiveId != session.archiveId(entry.name)) throw RepositoryFailure(AppError.CONFLICT)
        session.client.download("$DIRECTORY/${entry.name}", destination)
        Unit
    }

    private suspend fun openSession(): Session {
        val identity = WebDavConfigurationLock.withLock {
            val current = requireNetworkEnabled()
            val url = requireNotNull(current.webDavUrl)
            val user = requireNotNull(current.webDavUser)
            val password = credentials.readPassword().value()?.takeUnless(String::isEmpty)
                ?: throw RepositoryFailure(AppError.AUTHENTICATION)
            Identity(url, user, password)
        }
        val dav = WebDavConfig(identity.url, identity.user, identity.password)
        val gate = NetworkAccessGate { purpose ->
            if (purpose != NetworkPurpose.WEBDAV) return@NetworkAccessGate false
            WebDavConfigurationLock.withLock {
                val latest = requireNetworkEnabled()
                if (latest.webDavUrl != identity.url || latest.webDavUser != identity.user ||
                    credentials.readPassword().value() != identity.password
                ) throw RepositoryFailure(AppError.CONFLICT)
            }
            true
        }
        return Session(dav, identity.user, WebDavClient(dav, gate, http))
    }

    private suspend fun requireNetworkEnabled() = config.get().value().also {
        if (!it.enableNetwork) throw NetworkException.Disabled(NetworkPurpose.WEBDAV)
    }

    private class Identity(val url: String, val user: String, val password: String)

    private class Session(dav: WebDavConfig, private val user: String, val client: WebDavClient) {
        private val directory = dav.urlFor("$DIRECTORY/")
        private val parentSegments = directory.pathSegments.dropLast(1)

        fun toBackupEntry(remote: WebDavEntry): BackupEntry? {
            if (remote.isCollection == true || (remote.status != null && remote.status !in 200..299)) return null
            val url = directory.resolve(remote.href) ?: return null
            if (!url.sameOrigin(directory) || url.query != null || url.fragment != null ||
                url.encodedUsername.isNotEmpty() || url.encodedPassword.isNotEmpty() ||
                url.pathSegments.dropLast(1) != parentSegments
            ) return null
            val name = url.pathSegments.last()
            if (!isBackupName(name)) return null
            return entry(name, remote.contentLength, remote.lastModified?.let(::parseModifiedAt))
        }

        fun entry(name: String, sizeBytes: Long?, modifiedAt: Long?): BackupEntry =
            BackupEntry(archiveId(name), name, BackupLocation.WEBDAV, sizeBytes, modifiedAt)

        fun archiveId(name: String): String {
            val reference = "$directory\n$user\n$name"
            val digest = MessageDigest.getInstance("SHA-256").digest(reference.toByteArray(Charsets.UTF_8))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }
    }

    private companion object {
        const val DIRECTORY = "杏鲍菇"
    }
}

private fun isBackupName(name: String): Boolean = name.length > 4 && name.endsWith(".zip", ignoreCase = true) &&
    name.none { it == '/' || it == '\\' || it.isISOControl() }

private fun parseModifiedAt(value: String): Long? = try {
    Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(value)).toEpochMilli()
} catch (_: DateTimeParseException) {
    null
}

/** WebDavClient closes its input, while the domain port leaves stream ownership with the caller. */
private class UploadStream(source: InputStream) : FilterInputStream(source) {
    var bytesRead: Long = 0
        private set

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = super.read(buffer, offset, length).also {
        if (it > 0) bytesRead += it
    }

    override fun close() = Unit
}

private class RepositoryFailure(val error: AppError) : Exception()

private fun <T> Result<T>.value(): T = when (this) {
    is Result.Success -> value
    is Result.Failure -> throw RepositoryFailure(error)
}

private inline fun <T> webDavResult(block: () -> T): Result<T> = resultOf({ failure ->
    when (failure) {
        is RepositoryFailure -> failure.error
        is NetworkException.Disabled -> AppError.NETWORK_DISABLED
        is IllegalArgumentException, is WebDavException.Path -> AppError.VALIDATION
        is WebDavException.Auth -> AppError.AUTHENTICATION
        is WebDavException.Permission -> AppError.PERMISSION_DENIED
        is WebDavException.Quota -> AppError.QUOTA_EXCEEDED
        is WebDavException.Timeout -> AppError.TIMEOUT
        is WebDavException.LocalStream -> AppError.STORAGE
        is WebDavException.InvalidResponse, is WebDavException.EmptyBody -> AppError.CORRUPT_DATA
        is WebDavException.MethodNotAllowed -> AppError.UNSUPPORTED_FORMAT
        is NetworkException -> AppError.NETWORK
        else -> AppError.UNKNOWN
    }
}, block)
