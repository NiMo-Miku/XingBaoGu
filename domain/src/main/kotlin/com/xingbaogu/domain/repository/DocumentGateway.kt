package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import java.io.InputStream
import java.io.OutputStream

/** Opens user-selected documents by opaque identifiers. The gateway closes the scoped streams. */
public interface DocumentGateway {
    public suspend fun <T> withInput(
        documentId: String,
        read: suspend (InputStream) -> Result<T>,
    ): Result<T>

    public suspend fun <T> withOutput(
        documentId: String,
        write: suspend (OutputStream) -> Result<T>,
    ): Result<T>
}
