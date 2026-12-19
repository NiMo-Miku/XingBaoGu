package com.xingbaogu.core.database.seed

import com.xingbaogu.core.database.importer.LegacyBillColumn.*
import com.xingbaogu.core.database.importer.LegacyBillColumn
import com.xingbaogu.core.database.importer.LegacyBillCsvReader
import com.xingbaogu.core.database.importer.LegacyBillCsvRow
import java.io.InputStream

/** 只适配生成的调试样本，不改变用户手动导入时的去重和缺失引用规则。 */
internal fun fixtureRows(input: InputStream): List<LegacyBillCsvRow> {
    val csv = LegacyBillCsvReader.read(input) {}
    require(csv.malformedLine == null && csv.rows.isNotEmpty())
    return csv.rows.mapNotNull { row ->
        require(row.hasAllColumns)
        val fields = LegacyBillColumn.entries.map { row[it] }.toMutableList()
        val amount = row[AMOUNT].orEmpty().trim().replace(",", "").toBigDecimal()
        // 全额退款等零金额记录不符合账单正金额约束。
        if (amount.signum() == 0) return@mapNotNull null
        fields[AMOUNT.ordinal] = amount.toPlainString()
        if (row[ASSET].isNullOrBlank()) fields[ASSET.ordinal] = "无账户"
        if (row[TYPE] == "收入" && row[PARENT_CATEGORY] == "收入") {
            fields[PARENT_CATEGORY.ordinal] = row[CHILD_CATEGORY]
        }
        if (row[CHILD_CATEGORY].isNullOrBlank()) fields[CHILD_CATEGORY.ordinal] = "未细分"
        // 保留旧应用独有信息，不伪造额外的退款或报销流水。
        val notes = listOf(REFUND, REFUND_DETAIL, DISCOUNT, REIMBURSEMENT_ASSET,
            REIMBURSEMENT_AMOUNT, REIMBURSEMENT_DETAIL, OTHER).mapNotNull { col ->
            row[col]?.trim()?.takeIf { it.isNotEmpty() }?.let { "${col.header}：$it" }
        }
        if (notes.isNotEmpty()) fields[REMARK.ordinal] = (listOfNotNull(row[REMARK]) + notes).joinToString("\n")
        LegacyBillCsvRow(row.line, fields)
    }.also { require(it.isNotEmpty()) }
}
