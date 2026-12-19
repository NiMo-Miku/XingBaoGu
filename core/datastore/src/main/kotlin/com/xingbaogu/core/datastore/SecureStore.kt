package com.xingbaogu.core.datastore

import java.io.IOException

/** Internal credential access for the WebDAV integration. */
interface SecureStore {
    /** Returns null for an absent credential. Unreadable credentials throw [SecureStoreException]. */
    suspend fun readWebDavPassword(): String?

    /** Atomically replaces the encrypted password or throws [SecureStoreException]. */
    suspend fun writeWebDavPassword(password: String)

    /** Removes the saved credential or throws [SecureStoreException]. */
    suspend fun clearWebDavPassword()
}

class SecureStoreException internal constructor(message: String, cause: Throwable) : IOException(message, cause)
