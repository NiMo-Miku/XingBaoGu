package com.xingbaogu.core.database.importer

import com.xingbaogu.core.database.importer.LegacyBillColumn.*
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.core.model.enums.BillType
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.math.abs

internal data class LegacyBillReferences(
    val books: List<AccountBook>,
    val assets: List<Asset>,
    val parents: List<ParentCategory>,
    val children: List<ChildCategory>,
    val tags: List<Tag>,
)

internal data class LegacyBillMapping(val bill: Bill?, val messages: List<String>)

internal class LegacyBillMapper(references: LegacyBillReferences, private val zone: ZoneId) {
    private val books = references.books.groupBy { it.name }
    private val assets = references.assets.groupBy { it.bookId to it.name }
    private val parents = references.parents.groupBy { it.type.code to it.name }
    private val children = references.children.groupBy { Triple(it.parentId, it.type.code, it.name) }
    private val tags = references.tags.groupBy { it.name }

    fun map(row: LegacyBillCsvRow, timestamp: Long): LegacyBillMapping {
        if (!row.hasAllColumns) return skip("InvalidColumns（需要 24 列）")
        val time = parseTime(row.name(DATE)) ?: return skip("InvalidDate（日期格式或取值无效）")
        val type = when (row.name(TYPE)) {
            "支出" -> BillType.EXPENSE
            "收入" -> BillType.INCOME
            else -> return skip("UnsupportedBillType（只支持收入和支出）")
        }
        val amount = row.name(AMOUNT).toDoubleOrNull()?.let(::abs)?.takeIf { it.isFinite() && it > 0.0 }
            ?: return skip("InvalidAmount（金额需为有限的非零数字）")
        val book = books[row.name(BOOK)]?.singleOrNull()
            ?: return skip("MissingBook（账本为空或没有唯一的同名账本）")
        val asset = assets[book.id to row.name(ASSET)]?.singleOrNull()
            ?: return skip("MissingAsset（账本内没有唯一的同名账户）")
        val parent = parents[type.code to row.name(PARENT_CATEGORY)]?.singleOrNull()
            ?: return skip("MissingCategory（没有收支类型一致的唯一同名父分类）")
        val childName = row.name(CHILD_CATEGORY)
        val child = children[Triple(parent.id, type.code, childName)]?.singleOrNull()
        if (childName.isEmpty() || child == null) {
            return skip("MissingCategory（二级分类为空或父分类下没有唯一的同名二级分类）")
        }

        val messages = mutableListOf<String>()
        val tagIds = tagNames(row.name(TAGS)).mapNotNull { name ->
            tags[name]?.singleOrNull()?.id ?: run {
                messages += "MissingTag（没有唯一的同名标签：$name）"
                null
            }
        }
        val ignored = unsupportedColumns.filter { !row[it].isNullOrBlank() }.joinToString("、") { it.header }
        if (ignored.isNotEmpty()) messages += "UnsupportedFields（未导入 $ignored）"
        return LegacyBillMapping(
            Bill(
                bookId = book.id, type = type, amount = amount, assetId = asset.id,
                parentCategoryId = parent.id, childCategoryId = child.id, time = time,
                remark = row[REMARK]?.takeUnless { it.isBlank() }, tagIds = tagIds,
                poiAddress = row[ADDRESS]?.takeUnless { it.isBlank() },
                createTime = timestamp, updateTime = timestamp,
            ),
            messages,
        )
    }

    private fun LegacyBillCsvRow.name(column: LegacyBillColumn): String = this[column].orEmpty().trim()

    private fun skip(message: String) = LegacyBillMapping(null, listOf(message))

    private fun tagNames(value: String): List<String> = when {
        value.isEmpty() -> emptyList()
        value in tags -> listOf(value)
        else -> value.split(tagSeparators).map(String::trim).filter(String::isNotEmpty).distinct()
    }

    private fun parseTime(value: String): Long? {
        val local = try {
            LocalDateTime.parse(value, if ('/' in value) slashDate else dashDate)
        } catch (_: DateTimeParseException) {
            return null
        }
        if (local.year !in 1..9999) return null
        val offset = zone.rules.getValidOffsets(local).firstOrNull() ?: return null
        return local.toInstant(offset).toEpochMilli()
    }

    private companion object {
        val dashDate: DateTimeFormatter = strictDate("uuuu-MM-dd HH:mm")
        val slashDate: DateTimeFormatter = strictDate("uuuu/MM/dd HH:mm")
        val tagSeparators = Regex("[,，、;；\\r\\n]")
        val unsupportedColumns = listOf(
            REFUND, REFUND_DETAIL, DISCOUNT, REIMBURSEMENT_ASSET, REIMBURSEMENT_AMOUNT, REIMBURSEMENT_DETAIL,
            CURRENCY, CREATED_BY, OTHER, ATTACHMENT_1, ATTACHMENT_2, ATTACHMENT_3, ATTACHMENT_4, ATTACHMENT_5,
        )

        fun strictDate(pattern: String): DateTimeFormatter =
            DateTimeFormatter.ofPattern(pattern, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    }
}
