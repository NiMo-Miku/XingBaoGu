package com.xingbaogu.core.datastore

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class SecureStoreTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val file get() = File(context.noBackupFilesDir, KeystoreSecureStore.FILE_NAME)

    @Before
    @After
    fun resetCredential() {
        runBlocking { KeystoreSecureStore(context).clearWebDavPassword() }
        deleteKey()
    }

    @Test
    fun persistsOnlyCiphertextAndClearRemovesCredential() = runBlocking {
        val store = KeystoreSecureStore(context)
        val password = "测试-WebDAV-pässword-123456789"
        assertNull(store.readWebDavPassword())
        store.writeWebDavPassword(password)
        val first = file.readBytes()
        assertFalse(first.toString(Charsets.UTF_8).contains(password))
        assertEquals(password, KeystoreSecureStore(context).readWebDavPassword())

        store.writeWebDavPassword(password)
        assertFalse(first.contentEquals(file.readBytes()))
        store.writeWebDavPassword("replacement")
        assertEquals("replacement", KeystoreSecureStore(context).readWebDavPassword())

        store.clearWebDavPassword()
        store.clearWebDavPassword()
        assertFalse(file.exists())
        assertNull(KeystoreSecureStore(context).readWebDavPassword())
    }

    @Test
    fun missingKeyRequiresExplicitCredentialReplacement() {
        val store = KeystoreSecureStore(context)
        runBlocking { store.writeWebDavPassword("old credential") }
        deleteKey()
        assertThrows(SecureStoreException::class.java) {
            runBlocking { store.readWebDavPassword() }
        }
        runBlocking {
            store.writeWebDavPassword("replacement")
            assertEquals("replacement", store.readWebDavPassword())
        }
    }

    @Test
    fun tamperedCiphertextFailsAuthentication() {
        val store = KeystoreSecureStore(context)
        runBlocking { store.writeWebDavPassword("test credential") }
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        file.writeBytes(bytes)
        assertThrows(SecureStoreException::class.java) {
            runBlocking { store.readWebDavPassword() }
        }
    }

    private fun deleteKey() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            .deleteEntry(KeystoreSecureStore.KEY_ALIAS)
    }
}
