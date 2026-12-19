package com.xingbaogu.core.network

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

public enum class NetworkPurpose { WEBDAV, MARKET, UPDATE }

public fun interface NetworkAccessGate {
    public suspend fun isAllowed(purpose: NetworkPurpose): Boolean
}

public data class NetworkPermissions(
    public val enableNetwork: Boolean = false,
    public val enableMarketSync: Boolean = false,
)

/** Reads the current flags for each attempt. WebDAV configuration is supplied separately. */
public class DefaultNetworkAccessGate(
    private val readPermissions: suspend () -> NetworkPermissions = { NetworkPermissions() },
) : NetworkAccessGate {
    public override suspend fun isAllowed(purpose: NetworkPurpose): Boolean {
        val permissions = readPermissions()
        // 行情与更新检查各自独立：行情受行情开关控制，更新检查只要求总联网开关。
        return permissions.enableNetwork && (purpose != NetworkPurpose.MARKET || permissions.enableMarketSync)
    }
}

internal suspend fun NetworkAccessGate.requireAllowed(purpose: NetworkPurpose) {
    currentCoroutineContext().ensureActive()
    val allowed = isAllowed(purpose)
    currentCoroutineContext().ensureActive()
    if (!allowed) throw NetworkException.Disabled(purpose)
}
