package com.xingbaogu.core.network.update

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.core.network.NetworkAccessGate
import com.xingbaogu.core.network.NetworkException
import com.xingbaogu.core.network.NetworkPurpose
import com.xingbaogu.core.network.readResponse
import com.xingbaogu.core.network.requireAllowed
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/** GitHub 上最新一次发布的信息。[version] 不带前缀 v。 */
public data class AppRelease(
    public val version: String,
    public val notes: String,
    public val apkUrl: String?,
    public val apkSize: Long?,
    public val pageUrl: String,
)

/** gh 代理：把 GitHub 直链改写成 `prefix + 原链接`；[prefix] 为空表示不走代理。 */
public data class GhProxy(public val prefix: String) {
    public val enabled: Boolean get() = prefix.isNotBlank()

    public fun wrap(url: String): String = if (enabled) prefix.trimEnd('/') + "/" + url else url

    public companion object {
        public val NONE: GhProxy = GhProxy("")
        public val PRESETS: List<Pair<String, String>> = listOf(
            "不使用代理" to "",
            "ghproxy.net" to "https://ghproxy.net/",
            "gh-proxy.com" to "https://gh-proxy.com/",
        )
    }
}

/**
 * 读取 GitHub Releases 的最新版本并下载安装包；只依赖 OkHttp 与 kotlinx.serialization。
 * 失败返回带准确 [AppError] 的 Result：未开联网、超时或连不上 GitHub，不会混同为本地读写失败。
 */
public class UpdateApi(
    private val gate: NetworkAccessGate,
    private val client: OkHttpClient = updateClient(),
    public val repository: String = "NiMo-Miku/XingBaoGu",
    private val apiBase: String = "https://api.github.com",
) {
    private val endpoint: String get() = "$apiBase/repos/$repository/releases/latest"

    /** 最新一次发布；仓库还没有任何发布时值为 null。直连失败且配置了 [proxy] 时会再经代理试一次。 */
    public suspend fun latest(proxy: GhProxy = GhProxy.NONE): Result<AppRelease?> = updateResult {
        val direct = runCatching { fetch(endpoint) }
        val failure = direct.exceptionOrNull()
        when {
            failure == null || !proxy.enabled -> direct.getOrThrow()
            // 部分 gh 代理也转发 API；代理同样失败时仍按直连的错误上报。
            else -> runCatching { fetch(proxy.wrap(endpoint)) }.getOrElse { throw failure }
        }
    }

    /** 边下载边写入 [output] 并回报进度；阻塞 I/O 发生在 OkHttp 的回调线程上。 */
    public suspend fun download(url: String, output: OutputStream, onProgress: (Long, Long?) -> Unit = { _, _ -> }): Result<Unit> =
        updateResult {
            gate.requireAllowed(NetworkPurpose.UPDATE)
            val request = Request.Builder().url(url).header("User-Agent", "xingbaogu-app").build()
            client.readResponse(request) { response ->
                if (!response.isSuccessful) throw UpdateException("下载失败 HTTP ${response.code}")
                val total = response.body.contentLength().takeIf { it > 0 }
                val input = response.body.byteStream()
                val buffer = ByteArray(64 * 1024)
                var copied = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    copied += read
                    onProgress(copied, total)
                }
                output.flush()
                Unit
            }
        }

    private suspend fun fetch(url: String): AppRelease? {
        gate.requireAllowed(NetworkPurpose.UPDATE)
        val request = Request.Builder().url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "xingbaogu-app")
            .build()
        return client.readResponse(request) { response ->
            when {
                response.code == 404 -> null
                !response.isSuccessful -> throw UpdateException("GitHub 返回 ${response.code}")
                else -> try {
                    parse(response.body.string())
                } catch (_: Exception) {
                    // 代理可能返回网页而不是 JSON，统一按连不上处理。
                    throw UpdateException("发布信息格式无法识别")
                }
            }
        }
    }

    private fun parse(body: String): AppRelease {
        val root = Json.parseToJsonElement(body).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.content ?: throw UpdateException("发布信息缺少版本号")
        val apk = root["assets"]?.jsonArray?.map { it.jsonObject }?.firstOrNull { asset ->
            asset["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true
        }
        return AppRelease(
            version = tag.removePrefix("v"),
            notes = root["body"]?.jsonPrimitive?.content.orEmpty().trim(),
            apkUrl = apk?.get("browser_download_url")?.jsonPrimitive?.content,
            apkSize = apk?.get("size")?.jsonPrimitive?.content?.toLongOrNull(),
            pageUrl = root["html_url"]?.jsonPrimitive?.content.orEmpty(),
        )
    }
}

public class UpdateException(message: String) : IOException(message)

private inline fun <T> updateResult(block: () -> T): Result<T> = resultOf({ failure ->
    when (failure) {
        is NetworkException.Disabled -> AppError.NETWORK_DISABLED
        is NetworkException.Timeout -> AppError.TIMEOUT
        else -> AppError.NETWORK
    }
}, block)

private fun updateClient(): OkHttpClient = OkHttpClient.Builder()
    // 发布附件会 302 跳到对象存储，更新通道需要跟随重定向。
    .followRedirects(true)
    .followSslRedirects(true)
    .connectTimeout(15, SECONDS)
    .readTimeout(60, SECONDS)
    .callTimeout(0, SECONDS)
    .build()
