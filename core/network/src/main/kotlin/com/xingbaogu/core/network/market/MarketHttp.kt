package com.xingbaogu.core.network.market

import com.xingbaogu.core.network.HttpClientProvider
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.NetworkPurpose
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.readResponse
import com.xingbaogu.core.network.requireAllowed
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal class MarketHttp internal constructor(
    private val gate: NetworkAccessGate,
    private val http: OkHttpClient = HttpClientProvider.market,
) {
    suspend fun get(url: HttpUrl, referer: String? = null, source: MarketSource = MarketSource.EAST_MONEY): ByteArray {
        val request = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").apply {
            if (referer != null) header("Referer", referer)
        }.build()
        gate.requireAllowed(NetworkPurpose.MARKET)
        return try {
            http.readResponse(request) { response ->
                if (!response.isSuccessful) throw MarketException.HttpStatus(source, response.code)
                val body = response.body?.source() ?: throw MarketException.InvalidResponse(source)
                if (body.request(MAX_BODY_BYTES + 1)) throw MarketException.InvalidResponse(source)
                body.readByteArray()
            }
        } catch (_: NetworkException.Timeout) {
            throw MarketException.Timeout(source)
        } catch (_: NetworkException.Transport) {
            throw MarketException.Transport(source)
        }
    }
}

internal val marketJson: Json = Json { ignoreUnknownKeys = true }

internal suspend fun <T> decodeMarket(source: MarketSource, parse: () -> T): T = withContext(Dispatchers.Default) {
    try {
        parse()
    } catch (_: IllegalArgumentException) {
        throw MarketException.InvalidResponse(source)
    } catch (_: CharacterCodingException) {
        throw MarketException.InvalidResponse(source)
    }
}

private const val MAX_BODY_BYTES = 2L * 1024 * 1024
