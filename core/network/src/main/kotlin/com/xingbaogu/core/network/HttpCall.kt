package com.xingbaogu.core.network

import java.io.IOException
import java.io.InterruptedIOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** The callback owns the response until the last byte is consumed, including on cancellation. */
internal suspend fun <T> OkHttpClient.readResponse(request: Request, read: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        if (!continuation.isActive) return@suspendCancellableCoroutine
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e.toNetworkException())
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use { if (continuation.isActive) read(it) else return }
                } catch (e: Exception) {
                    continuation.resumeWithException(if (e is IOException) e.toNetworkException() else e)
                    return
                }
                continuation.resume(result)
            }
        })
    }

// OkHttp I/O errors can embed server URLs. Do not propagate them across the data layer.
private fun IOException.toNetworkException(): NetworkException = when (this) {
    is RequestBodyIOException -> error
    is InterruptedIOException -> NetworkException.Timeout()
    else -> NetworkException.Transport()
}

/** OkHttp requires I/O failures from RequestBody.writeTo to extend IOException. */
internal class RequestBodyIOException(val error: NetworkException) : IOException(error.message)
