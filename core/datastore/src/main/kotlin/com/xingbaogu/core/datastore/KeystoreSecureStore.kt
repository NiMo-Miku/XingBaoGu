package com.xingbaogu.core.datastore

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreSecureStore(context: Context) : SecureStore {
    private val file = File(context.applicationContext.noBackupFilesDir, FILE_NAME).toPath()

    override suspend fun readWebDavPassword(): String? = access("Read WebDAV credential") {
        val payload = try {
            Files.readAllBytes(file)
        } catch (_: NoSuchFileException) {
            return@access null
        }
        if (payload.size < HEADER_SIZE + TAG_BITS / Byte.SIZE_BITS || payload[0] != FORMAT_VERSION) {
            throw IOException("Invalid encrypted credential format")
        }
        val key = loadKeyStore().getKey(KEY_ALIAS, null) as? SecretKey
            ?: throw GeneralSecurityException("WebDAV credential key is missing")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, payload, 1, IV_SIZE))
        val plaintext = cipher.doFinal(payload, HEADER_SIZE, payload.size - HEADER_SIZE)
        try {
            plaintext.toString(Charsets.UTF_8)
        } finally {
            plaintext.fill(0)
        }
    }

    override suspend fun writeWebDavPassword(password: String): Unit = access("Save WebDAV credential") {
        val key = (loadKeyStore().getKey(KEY_ALIAS, null) as? SecretKey) ?: generateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        if (iv.size != IV_SIZE) throw GeneralSecurityException("Unexpected GCM IV size")
        val plaintext = password.toByteArray(Charsets.UTF_8)
        val ciphertext = try {
            cipher.doFinal(plaintext)
        } finally {
            plaintext.fill(0)
        }
        writeAtomically(iv, ciphertext)
    }

    override suspend fun clearWebDavPassword(): Unit = access("Clear WebDAV credential") {
        // The key stays in Android Keystore. Credential deletion is a single filesystem operation.
        Files.deleteIfExists(file)
    }

    private fun writeAtomically(iv: ByteArray, ciphertext: ByteArray) {
        val staged = Files.createTempFile(file.parent, FILE_NAME, ".tmp").toFile()
        try {
            FileOutputStream(staged).use { output ->
                output.write(FORMAT_VERSION.toInt())
                output.write(iv)
                output.write(ciphertext)
                output.fd.sync()
            }
            Files.move(staged.toPath(), file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            staged.delete()
        }
    }

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }

    private fun generateKey(): SecretKey {
        val specification = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).run {
            init(specification)
            generateKey()
        }
    }

    private suspend fun <T> access(operation: String, block: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                block()
            } catch (failure: GeneralSecurityException) {
                throw SecureStoreException(operation, failure)
            } catch (failure: ProviderException) {
                throw SecureStoreException(operation, failure)
            } catch (failure: IOException) {
                throw SecureStoreException(operation, failure)
            } catch (failure: SecurityException) {
                throw SecureStoreException(operation, failure)
            }
        }
    }

    companion object {
        internal const val FILE_NAME = "webdav_credential.enc"
        internal const val KEY_ALIAS = "com.xingbaogu.core.datastore.webdav.v1"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val IV_SIZE = 12
        private const val HEADER_SIZE = 1 + IV_SIZE
        private const val FORMAT_VERSION: Byte = 1
        private val mutex = Mutex()
    }
}
