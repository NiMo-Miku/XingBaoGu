package com.xingbaogu.domain.usecase.update

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue
import java.time.LocalDate

/** 一次发布的信息，由网络层的 ReleaseSource 提供。 */
public data class ReleaseInfo(
    public val version: String,
    public val notes: String,
    public val apkUrl: String?,
    public val apkSize: Long?,
    public val pageUrl: String,
)

public fun interface ReleaseSource {
    /** [proxyPrefix] 为 null 表示直连；值为 null 表示 GitHub 上还没有任何发布。 */
    public suspend fun latest(proxyPrefix: String?): Result<ReleaseInfo?>
}

public data class UpdateInfo(
    public val release: ReleaseInfo,
    public val currentVersion: String,
) {
    public val hasNew: Boolean get() = compareVersions(release.version, currentVersion) > 0
}

/**
 * 检查更新：每天首次启动自动检查一次（[force] 为 false 时当天已检查就跳过），
 * 在关于页手动检查时总是请求。结果缓存在内存里供关于页展示更新日志。
 */
public class CheckUpdateUseCase(
    private val device: DevicePreferencesRepository,
    private val source: ReleaseSource,
    private val currentVersion: String,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private var cached: UpdateInfo? = null

    public suspend fun latest(): Result<UpdateInfo?> = dispatchers.ledgerCall { cached }

    public suspend fun check(force: Boolean = false): Result<UpdateInfo?> = dispatchers.ledgerCall {
        val date = today().toString()
        // 当天已检查过就不再联网，直接用内存里的结果（进程重启后为空）。
        if (!force && device.get().requireValue().lastUpdateCheckDate == date) return@ledgerCall cached
        val proxy = device.get().requireValue().ghProxy
        // 还没有任何发布时也记下今天查过，避免每次启动都白跑一趟。
        val release = source.latest(proxy).requireValue()
            ?: return@ledgerCall null.also { device.update { it.copy(lastUpdateCheckDate = date) } }
        val info = UpdateInfo(release, currentVersion)
        cached = info
        device.update { it.copy(lastUpdateCheckDate = date) }
        info
    }

    public suspend fun setGhProxy(prefix: String?): Result<Unit> = dispatchers.ledgerCall {
        val value = prefix?.trim()?.takeIf(String::isNotEmpty)
        if (value != null && !value.startsWith("https://")) throw LedgerFailure(AppError.VALIDATION)
        device.update { it.copy(ghProxy = value) }.requireValue()
    }

    public suspend fun ghProxy(): Result<String?> = dispatchers.ledgerCall { device.get().requireValue().ghProxy }
}

/** 比较点分版本号：左大返回正数，相等 0，右大返回负数；无法解析的段按 0 处理。 */
public fun compareVersions(a: String, b: String): Int {
    val left = a.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    val right = b.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(left.size, right.size)) {
        val diff = (left.getOrNull(i) ?: 0) - (right.getOrNull(i) ?: 0)
        if (diff != 0) return diff
    }
    return 0
}
