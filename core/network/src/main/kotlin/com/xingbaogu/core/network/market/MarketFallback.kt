package com.xingbaogu.core.network.market

import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.market.model.MarketSource
import com.xingbaogu.core.network.market.model.QuoteDto
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal interface QuoteProvider {
    val source: MarketSource
    fun supports(symbol: MarketSymbol): Boolean
    suspend fun quote(symbol: MarketSymbol): QuoteDto
}

internal class MarketFallback(
    private val providers: List<QuoteProvider>,
    private val sourceTimeoutMillis: Long = 5_000L,
    private val totalTimeoutMillis: Long = 15_000L,
) {
    private val cache = LinkedHashMap<String, QuoteDto>(16, 0.75f, true)

    suspend fun quote(rawSymbol: String): QuoteDto {
        val symbol = MarketSymbol.parse(rawSymbol)
        val failures = mutableListOf<MarketException>()
        var denied: NetworkException.Disabled? = null
        val result = withTimeoutOrNull(totalTimeoutMillis) {
            for (provider in providers) {
                if (!provider.supports(symbol)) continue
                try {
                    val fresh = withTimeoutOrNull(sourceTimeoutMillis) { provider.quote(symbol) }
                        ?: throw MarketException.Timeout(provider.source)
                    return@withTimeoutOrNull Attempt(fresh)
                } catch (e: NetworkException.Disabled) {
                    denied = e
                    break
                } catch (e: MarketException) {
                    failures += e
                }
            }
            Attempt(null)
        }
        currentCoroutineContext().ensureActive()
        result?.quote?.let { fresh ->
            synchronized(cache) {
                val previous = cache[symbol.secid]
                if (previous == null || fresh.timestamp >= previous.timestamp) cache[symbol.secid] = fresh
                if (cache.size > MAX_CACHED_QUOTES) cache.remove(cache.keys.first())
            }
            return fresh
        }
        synchronized(cache) { cache[symbol.secid] }?.let { return it.copy(isStale = true) }
        denied?.let { throw it }
        throw MarketException.Unavailable(result == null, failures.toList())
    }

    private data class Attempt(val quote: QuoteDto?)

    private companion object {
        const val MAX_CACHED_QUOTES = 256
    }
}

internal data class MarketSymbol(val secid: String, val code: String, val mainlandTicker: String?) {
    companion object {
        private val SECID = Regex("(0|[1-9][0-9]{0,2})\\.([A-Za-z0-9][A-Za-z0-9_-]{0,23})")
        private val MAINLAND = Regex("(sh|sz)([0-9]{6})", RegexOption.IGNORE_CASE)
        private val MAINLAND_CODE = Regex("[0-9]{6}")

        fun parse(value: String): MarketSymbol {
            val raw = value.trim()
            val parts = MAINLAND.matchEntire(raw)?.let { match ->
                (if (match.groupValues[1].equals("sh", ignoreCase = true)) "1" else "0") to match.groupValues[2]
            } ?: SECID.matchEntire(raw)?.let { it.groupValues[1] to it.groupValues[2] }
                ?: throw IllegalArgumentException("Invalid market symbol")
            val (market, code) = parts
            val ticker = if (!MAINLAND_CODE.matches(code)) null else when (market) {
                "1" -> "sh$code"
                "0" -> "sz$code"
                else -> null
            }
            return MarketSymbol("$market.$code", code, ticker)
        }
    }
}
