package com.xingbaogu.ui.format

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.enums.AssetType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** UI 层格式化与映射：只做展示转换，不重算任何业务口径。 */

private val ZH = Locale.CHINA
private val dateFmt = DateTimeFormatter.ofPattern("M月d日", ZH)
private val dateFullFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", ZH)
private val dateTimeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", ZH)
private val clockFmt = DateTimeFormatter.ofPattern("HH:mm", ZH)
private val weekdayFmt = DateTimeFormatter.ofPattern("EEEE", ZH)

fun Long.toLocalDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

fun Long.toLocalDateTime(zone: ZoneId = ZoneId.systemDefault()): LocalDateTime =
    Instant.ofEpochMilli(this).atZone(zone).toLocalDateTime()

fun epochOf(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long =
    date.atStartOfDay(zone).toInstant().toEpochMilli()

fun LocalDate.monthKey(): String = YearMonth.from(this).toString()

fun formatMonthZh(month: String): String = runCatching {
    val ym = YearMonth.parse(month)
    "${ym.year}年${ym.monthValue}月"
}.getOrDefault(month)

fun formatDayHeader(epoch: Long): String = epoch.toLocalDate().format(dateFmt) + " " + epoch.toLocalDate().format(weekdayFmt)

fun formatDate(epoch: Long): String = epoch.toLocalDate().format(dateFullFmt)

fun formatDateTime(epoch: Long): String = epoch.toLocalDateTime().format(dateTimeFmt)

fun formatClock(epoch: Long): String = epoch.toLocalDateTime().format(clockFmt)

fun daysAgo(epoch: Long, now: Long = System.currentTimeMillis()): String {
    val days = ((now - epoch).coerceAtLeast(0L)) / 86_400_000L
    return when {
        days <= 0L -> "今天"
        days == 1L -> "昨天"
        days < 30L -> "$days 天前"
        days < 365L -> "${days / 30} 个月前"
        else -> "${days / 365} 年前"
    }
}

/** 账户类型中文名。 */
fun AssetType.label(): String = when (this) {
    AssetType.CASH_ACCOUNT -> "现金账户"
    AssetType.FUND_ACCOUNT -> "资金账户"
    AssetType.CREDIT_ACCOUNT -> "信贷账户"
    AssetType.INVESTMENT_ACCOUNT -> "投资理财"
    AssetType.RECHARGE_ACCOUNT -> "充值账户"
}

/** 错误分类 → 用户可读文案（docs/04 错误分层：Presentation 负责映射）。 */
fun AppError.message(): String = when (this) {
    AppError.VALIDATION -> "输入有误，请检查必填项"
    AppError.NETWORK_DISABLED -> "网络未开启，请到「网络与行情」打开"
    AppError.PERMISSION_DENIED -> "缺少权限，无法完成操作"
    AppError.AUTHENTICATION -> "认证失败，请检查账号或应用密码"
    AppError.QUOTA_EXCEEDED -> "存储空间不足"
    AppError.TIMEOUT -> "操作超时，请重试"
    AppError.STORAGE -> "本地数据读写失败"
    AppError.CONFLICT -> "数据已变化，请刷新后重试"
    AppError.UNSUPPORTED_FORMAT -> "不支持的文件格式"
    AppError.CORRUPT_DATA -> "数据损坏，无法读取"
    AppError.NETWORK -> "网络异常，请稍后重试"
    AppError.UNKNOWN -> "未知错误"
}

/** 金额紧凑显示：大于等于一万显示「1.2万」。 */
fun compactAmount(value: Double): String {
    val abs = kotlin.math.abs(value)
    if (abs >= 10000) {
        return String.format(ZH, "%.1f万", value / 10000)
    }
    return String.format(ZH, "%,.2f", value)
}
