package com.xingbaogu.core.network

import java.util.concurrent.TimeUnit.SECONDS
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol

internal object HttpClientProvider {
    val webDav: OkHttpClient by lazy {
        baseClient()
            .connectTimeout(10, SECONDS)
            .readTimeout(30, SECONDS)
            .writeTimeout(30, SECONDS)
            .callTimeout(180, SECONDS)
            .build()
    }

    val market: OkHttpClient by lazy {
        baseClient()
            .connectTimeout(5, SECONDS)
            .readTimeout(5, SECONDS)
            .writeTimeout(5, SECONDS)
            .callTimeout(5, SECONDS)
            .build()
    }

    private fun baseClient(): OkHttpClient.Builder = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(3, 120, SECONDS))
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        // Disable HTTP/2 origin coalescing and its automatic 421 retry.
        .protocols(listOf(Protocol.HTTP_1_1))
        // Prevent OkHttp's automatic 503 retry, even when the server requests it.
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            if (response.code == 503) response.newBuilder().removeHeader("Retry-After").build() else response
        }
}
