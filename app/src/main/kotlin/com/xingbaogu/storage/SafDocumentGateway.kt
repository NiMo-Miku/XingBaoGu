package com.xingbaogu.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.flatMap
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.domain.repository.DocumentGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class SafDocumentGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) : DocumentGateway {
    override suspend fun <T> withInput(
        documentId: String,
        read: suspend (InputStream) -> Result<T>,
    ): Result<T> = access(documentId) { uri ->
        val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
        input.use { read(it) }
    }

    override suspend fun <T> withOutput(
        documentId: String,
        write: suspend (OutputStream) -> Result<T>,
    ): Result<T> = access(documentId) { uri ->
        // Complete the export before opening the user's document in truncating mode.
        val staged = File.createTempFile("xingbaogu-export-", ".tmp", context.cacheDir)
        try {
            val prepared = staged.outputStream().use { write(it) }
            if (prepared is Result.Success) {
                val caller = currentCoroutineContext()
                caller.ensureActive()
                val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException()
                output.use { destination -> staged.inputStream().use { it.copyTo(destination) } }
            }
            prepared
        } finally {
            staged.delete()
        }
    }

    private suspend fun <T> access(documentId: String, block: suspend (Uri) -> Result<T>): Result<T> =
        withContext(dispatchers.io) {
            resultOf({ failure ->
                when (failure) {
                    is IllegalArgumentException -> AppError.VALIDATION
                    is SecurityException -> AppError.PERMISSION_DENIED
                    is IOException -> AppError.STORAGE
                    else -> AppError.UNKNOWN
                }
            }) {
                val uri = Uri.parse(documentId)
                require(uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrEmpty())
                block(uri)
            }.flatMap { it }
        }
}
