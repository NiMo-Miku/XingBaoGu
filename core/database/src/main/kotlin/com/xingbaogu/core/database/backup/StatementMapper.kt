package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.database.importer.LegacyBillColumn
import com.xingbaogu.core.database.importer.LegacyBillColumn.*
import com.xingbaogu.core.model.backup.ImportError
import com.xingbaogu.core.model.backup.ImportLocation
import com.xingbaogu.core.model.enums.BillType
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

internal data class StatementEntry(
    val book: String, val asset: String, val time: Long, val type: BillType, val amount: BigDecimal,
    val parent: String, val child: String?, val tags: List<String>, val remark: String?, val address: String?,
    val excludeBudget: Boolean, val excludeTotal: Boolean, val reimbursable: Boolean,
    val received: BigDecimal?, val receivedAt: Long?, val receivedIn: String?, val refund: BigDecimal?,
)

internal data class StatementBatch(
    val entries: List<StatementEntry>, val skipped: Int, val issues: List<ImportError>, val columns: String,
) {
    fun summary(): String {
        val income = entries.filter { it.type == BillType.INCOME }.sumOf { it.amount }
        val expense = entries.filter { it.type == BillType.EXPENSE }.sumOf { it.amount }
        val receipts = entries.mapNotNull { it.received }
        return buildString {
            append("识别列：$columns\n原表收入 ¥${income.toPlainString()} · 支出 ¥${expense.toPlainString()}")
            if (receipts.isNotEmpty()) append("\n另生成 ${receipts.size} 笔关联报销收入 ¥${receipts.sumOf { it }.toPlainString()}")
            if (entries.any { it.refund != null }) append("\n退款沿用原表净额，明细保留在备注。")
            append("\n将按名称匹配或新建账本、账户、分类与标签。空账户归入无账户。")
        }
    }
}

internal object StatementMapper {
    private enum class Source(val defaultAccount: String) {
        WECHAT("微信钱包"), ALIPAY("支付宝"), OTHER("无账户")
    }

    private fun normalized(s: String) = s.lowercase(Locale.ROOT)
        .replace(Regex("[\\s_（）()￥¥:：/-]|人民币"), "")
        .trimEnd('元')
    private val names = buildMap {
        LegacyBillColumn.entries.forEach { put(normalized(it.header), it) }
        fun aliases(column: LegacyBillColumn, vararg labels: String) = labels.forEach { put(normalized(it), column) }
        aliases(DATE, "交易日期", "时间", "交易时间", "记账时间", "账单日期", "日期时间", "发生时间", "date", "datetime", "time")
        aliases(TYPE, "收支", "收/支", "类型", "方向", "收支方向", "type", "direction", "kind")
        aliases(AMOUNT, "交易金额", "收支金额", "发生金额", "金额(CNY)", "金额(元)", "amount", "money")
        aliases(PARENT_CATEGORY, "分类", "一级分类", "大类", "一级类别", "父分类", "交易分类", "category", "parentCategory")
        aliases(CHILD_CATEGORY, "子分类", "小类", "二级类别", "subcategory", "childCategory")
        aliases(ASSET, "账号", "帐户", "资产账户", "支付方式", "付款方式", "收付款方式", "支付账户", "收支账户", "账户名称", "account", "asset")
        aliases(BOOK, "帐本", "账本名称", "book", "ledger")
        aliases(REMARK, "说明", "摘要", "交易说明", "商品说明", "商品", "交易对方", "对方", "备注信息", "note", "description", "remark")
        aliases(TAGS, "标记", "tags", "tag")
        aliases(ADDRESS, "位置", "地点", "address")
    }
    private val incomeColumns = setOf("收入", "收入金额", "入账金额", "income", "credit")
    private val expenseColumns = setOf("支出", "支出金额", "出账金额", "expense", "debit")
    private val statusColumns = setOf("当前状态", "交易状态", "状态")
    private val closedStatuses = listOf("交易关闭", "已关闭", "交易失败", "已取消", "已撤销", "已失效", "支付失败")
    private val amountPattern = Regex("[+-]?(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]+)?")
    private val dates = listOf("uuuu-M-d H:mm:ss", "uuuu-M-d H:mm", "uuuu-M-d").map {
        DateTimeFormatter.ofPattern(it, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    }
    private val receipt = Regex("(\\d{4}[-/]\\d{1,2}[-/]\\d{1,2})(.+?)到账\\s*[￥¥]?([0-9.,]+)")

    private fun number(raw: String): BigDecimal {
        val text = raw.replace("￥", "").replace("¥", "").replace('−', '-').replace('，', ',').trim()
        require(amountPattern.matches(text)) { "金额格式不正确" }
        return text.replace(",", "").toBigDecimal().stripTrailingZeros().let {
            require(it.precision() <= 15 && it.scale() in -14..8) { "金额超出精度范围" }
            it.setScale(maxOf(it.scale(), 2))
        }
    }

    /** 「退款」列在其他导出格式里是文本「否」，原应用导出里是数字；文本布尔按无退款处理。 */
    private val noRefundTexts = setOf("否", "无", "没有", "false", "False", "FALSE")

    private fun refundOf(raw: String): BigDecimal? {
        val text = raw.trim()
        if (text.isEmpty() || text in noRefundTexts) return null
        return number(text).takeIf { it.signum() > 0 }
    }

    private fun date(text: String, zone: ZoneId): Long {
        val value = text.replace('/', '-').replace('年', '-').replace('月', '-').replace("日", "").replace('T', ' ')
        val parsed = dates.firstNotNullOfOrNull { fmt ->
            try {
                if (':' in value) LocalDateTime.parse(value, fmt) else LocalDate.parse(value, fmt).atStartOfDay()
            } catch (_: java.time.DateTimeException) { null }
        } ?: throw IllegalArgumentException("日期或时间无效")
        val offset = zone.rules.getValidOffsets(parsed).firstOrNull() ?: throw IllegalArgumentException("本地时间无效")
        return parsed.toInstant(offset).toEpochMilli()
    }

    fun parse(rows: List<CsvRecord>, zone: ZoneId, check: () -> Unit = {}): StatementBatch {
        val header = rows.take(30).indexOfFirst { row ->
            val text = row.fields.map { normalized(it.orEmpty()) }
            text.any { names[it] == DATE } && text.any { names[it] == AMOUNT || it in incomeColumns || it in expenseColumns }
        }
        requireBackup(header >= 0, AppError.UNSUPPORTED_FORMAT, "没有找到日期和金额列")
        val labels = rows[header].fields.map { normalized(it.orEmpty()) }
        val preamble = rows.take(header).flatMap { it.fields }.filterNotNull().joinToString("\n")
        val source = when {
            "微信支付账单" in preamble || "交易单号" in labels || "商户单号" in labels -> Source.WECHAT
            "支付宝" in preamble || "交易订单号" in labels || "商家订单号" in labels -> Source.ALIPAY
            else -> Source.OTHER
        }
        val mapping = mutableMapOf<LegacyBillColumn, MutableList<Int>>()
        labels.forEachIndexed { index, label -> names[label]?.let { column ->
            mapping.getOrPut(column) { mutableListOf() }.add(index)
        } }
        val credit = labels.indexOfFirst { it in incomeColumns }
        val debit = labels.indexOfFirst { it in expenseColumns }
        val statusIndex = labels.indexOfFirst { it in statusColumns }
        val entries = mutableListOf<StatementEntry>()
        val errors = mutableListOf<ImportError>()
        var skipped = 0
        for (row in rows.drop(header + 1)) {
            check()
            fun clean(raw: String?) = raw?.trim().orEmpty().let { if (it == "/") "" else it }
            fun values(column: LegacyBillColumn): List<String> = mapping[column].orEmpty()
                .map { clean(row.fields.getOrNull(it)) }.filter { it.isNotEmpty() }
            fun value(column: LegacyBillColumn) = values(column).firstOrNull().orEmpty()
            try {
                val status = statusIndex.takeIf { it >= 0 }?.let { clean(row.fields.getOrNull(it)) }.orEmpty()
                require(closedStatuses.none { status.contains(it) }) { "交易状态：$status" }
                require(row.fields.size <= labels.size) { "列数超过表头，请检查分隔符" }
                val time = date(value(DATE), zone)
                val raw = value(AMOUNT)
                val incoming = row.fields.getOrNull(credit)?.trim()?.takeIf { it.isNotEmpty() }?.let(::number)
                val outgoing = row.fields.getOrNull(debit)?.trim()?.takeIf { it.isNotEmpty() }?.let(::number)
                require(incoming?.signum().orZero() == 0 || outgoing?.signum().orZero() == 0) { "收入和支出不能同时有值" }
                val amount = when {
                    raw.isNotBlank() -> number(raw)
                    incoming != null && incoming.signum() != 0 -> incoming.abs()
                    outgoing != null -> -outgoing.abs()
                    else -> throw IllegalArgumentException("缺少金额")
                }
                val rawType = row.fields.getOrNull(mapping[TYPE]?.firstOrNull() ?: -1)?.trim().orEmpty()
                require(rawType != "/" && rawType != "不计收支" && rawType != "中性交易") { "不计收支，已跳过" }
                val type = when (value(TYPE).lowercase(Locale.ROOT)) {
                    "支出", "支", "付款", "消费", "expense", "debit", "-" -> BillType.EXPENSE
                    "收入", "收", "收款", "income", "credit", "+" -> BillType.INCOME
                    "" -> if (amount.signum() < 0) BillType.EXPENSE else BillType.INCOME
                    else -> throw IllegalArgumentException("无法识别收支类型")
                }
                val refund = refundOf(value(REFUND))
                require(amount.signum() != 0 || (refund != null && type == BillType.EXPENSE)) { "金额为零且无退款" }
                val received = value(REIMBURSEMENT_AMOUNT).takeIf(String::isNotEmpty)?.let(::number)?.also {
                    require(it.signum() >= 0) { "报销金额无效" }
                }?.takeIf { it.signum() > 0 }
                val detail = value(REIMBURSEMENT_DETAIL)
                val match = receipt.matchEntire(detail)
                val who = value(REIMBURSEMENT_ASSET)
                require(received == null || type == BillType.EXPENSE && (match != null || (detail.isEmpty() && who.isNotEmpty()))) { "报销入账信息不完整" }
                if (match != null) require(number(match.groupValues[3]) == received) { "报销金额与明细不符" }
                val other = value(OTHER)
                val notes = buildList {
                    for (remark in values(REMARK)) add(remark)
                    if (refund != null) add("${REFUND.header}：${value(REFUND)}")
                    for (column in listOf(REFUND_DETAIL, DISCOUNT, REIMBURSEMENT_ASSET, REIMBURSEMENT_DETAIL,
                        CURRENCY, CREATED_BY, ATTACHMENT_1, ATTACHMENT_2, ATTACHMENT_3, ATTACHMENT_4, ATTACHMENT_5)) {
                        if (value(column).isNotEmpty()) add("${column.header}：${value(column)}")
                    }
                    if (other.replace("不计入预算", "").replace("不计入收支", "").trim('、', ' ', ',').isNotEmpty()) add("其他：$other")
                }
                entries += StatementEntry(
                    value(BOOK).ifBlank { "日常账本" }, accountName(source, value(ASSET)), time, type, amount.abs(),
                    value(PARENT_CATEGORY).ifBlank { "其他" }, value(CHILD_CATEGORY).ifEmpty { null },
                    value(TAGS).split(',', '，', '、', ';', '；', '|', '\n').map { it.trim().removePrefix("#") }.filter(String::isNotEmpty).distinct(),
                    notes.joinToString("\n").ifEmpty { null }, value(ADDRESS).ifEmpty { null },
                    "不计入预算" in other, "不计入收支" in other, who.isNotEmpty() || received != null || "可报销" in other,
                    received, received?.let { match?.let { date(it.groupValues[1], zone) } ?: time },
                    received?.let { match?.groupValues?.get(2)?.trim() ?: who }, refund,
                )
            } catch (e: IllegalArgumentException) {
                skipped++
                if (errors.size < 100) errors += ImportError(ImportLocation.FileRow(row.line), e.message ?: "字段无效")
            }
        }
        val columns = mapping.keys.filter { it.ordinal <= BOOK.ordinal || it in listOf(REMARK, TAGS) }.map { it.header } +
            listOfNotNull("收入".takeIf { credit >= 0 }, "支出".takeIf { debit >= 0 })
        return StatementBatch(entries, skipped, errors, columns.joinToString("、"))
    }

    private fun Int?.orZero() = this ?: 0

    /** 微信/支付宝账单的支付方式统一归到预设账户；银行卡保留原文，其余回退到平台默认账户。 */
    private fun accountName(source: Source, raw: String): String {
        val text = raw.trim()
        if (source == Source.OTHER) return text.ifBlank { "无账户" }
        if (text.isEmpty() || text == "/") return source.defaultAccount
        val base = text.substringBefore('&').substringBefore('+').trim()
        return when {
            base.contains("零钱通") -> "零钱通"
            base.contains("余额宝") -> "余额宝"
            base.contains("花呗") -> "花呗"
            base.contains("白条") -> "白条"
            base.contains("零钱") -> "微信钱包"
            base.contains("账户余额") -> "支付宝"
            base.contains("银行") || base.contains("信用卡") || base.contains("储蓄卡") -> base
            else -> source.defaultAccount
        }
    }
}
