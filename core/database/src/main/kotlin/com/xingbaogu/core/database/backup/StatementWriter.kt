package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.entity.*
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.backup.ImportedLedgerRows
import com.xingbaogu.domain.usecase.bill.REIMBURSEMENT_CATEGORY_CHILD_NAME
import com.xingbaogu.domain.usecase.bill.REIMBURSEMENT_CATEGORY_NAME

/** A read-only name resolver during preview. New IDs are allocated only in the confirmation transaction. */
internal class StatementWriter(private val db: XingbaoguDatabase, private val now: Long) {
    private val books = mutableMapOf<String, Long>()
    private val accounts = mutableMapOf<Pair<Long, String>, Long>()
    private val parents = mutableMapOf<Pair<Int, String>, Long>()
    private val children = mutableMapOf<Pair<Long, String>, Long>()
    private val tags = mutableMapOf<String, Long>()
    private var catalog = ImportCategoryMatcher.Catalog.EMPTY

    /** 外部分类名归到账本已有分类；预览去重与确认写入共用同一结果。 */
    private fun category(row: StatementEntry): ImportCategoryMatcher.Resolved =
        ImportCategoryMatcher.resolve(row.parent, row.child, row.remark, catalog)

    private fun <K> MutableMap<K, Long>.index(key: K, id: Long) {
        this[key] = if (containsKey(key)) -1L else id
    }

    suspend fun load() {
        for (book in db.bookDao().list()) {
            books.index(book.name, book.id)
            db.assetDao().list(book.id).forEach { accounts.index(book.id to it.name, it.id) }
        }
        val visibleParents = db.categoryDao().listParents()
        val visibleChildren = db.categoryDao().listChildren()
        visibleParents.forEach { parents.index(it.type to it.name, it.id) }
        visibleChildren.forEach { children.index(it.parentId to it.name, it.id) }
        val parentNames = visibleParents.associate { it.id to it.name }
        catalog = ImportCategoryMatcher.Catalog(
            visibleChildren.filter { it.parentId in parentNames }
                .groupBy({ parentNames.getValue(it.parentId) }, { it.name }),
        )
        db.tagDao().list().forEach { tags.index(it.name, it.id) }
    }

    private suspend fun account(book: Long, name: String): Long = accounts.getOrPut(book to name) {
        val type = when {
            name == "现金" || name == "无账户" -> AssetType.CASH_ACCOUNT
            name.contains("信用卡") || name == "花呗" -> AssetType.CREDIT_ACCOUNT
            name.contains("饭卡") || name.contains("储值") -> AssetType.RECHARGE_ACCOUNT
            name.contains("零钱通") || name.contains("余额宝") -> AssetType.INVESTMENT_ACCOUNT
            else -> AssetType.FUND_ACCOUNT
        }
        db.assetDao().insert(AssetEntity(bookId = book, name = name, type = type.code,
            balance = 0.0, intoTotalAsset = name != "无账户", createTime = now, updateTime = now))
    }

    private fun checkNames(row: StatementEntry) {
        val book = books[row.book]
        val resolved = category(row)
        val parent = parents[row.type.code to resolved.parent]
        val ids = listOf(book, parent, accounts[book to row.asset], accounts[book to row.receivedIn],
            children[parent to resolved.child]) + row.tags.map { tags[it] }
        requireBackup(-1L !in ids, AppError.CONFLICT, "存在无法区分的同名账户或分类")
    }

    // Compare multisets, not sets. Identical rows inside the same source may be separate real purchases.
    suspend fun unmatched(entries: List<StatementEntry>, check: () -> Unit): List<StatementEntry> {
        val remaining = mutableMapOf<ExistingKey, Int>()
        for ((name, group) in entries.groupBy { it.book }) {
            val book = books[name] ?: continue
            val first = group.minOf { it.time }
            val last = group.maxOf { it.time }
            for (b in db.billDao().listInRange(book, first, last + 1)) {
                check()
                val key = ExistingKey(b.bookId, b.time, b.type, b.amount, b.assetId, b.parentCategoryId,
                    b.childCategoryId, b.remark, b.poiAddress, b.tagIds.sorted(), b.excludeFromBudget, b.excludeFromTotal,
                    b.reimbursable, b.reimbursementAmount)
                remaining[key] = (remaining[key] ?: 0) + 1
            }
        }
        return entries.filter { row ->
            check()
            checkNames(row)
            val book = books[row.book] ?: return@filter true
            val resolved = category(row)
            val parent = parents[row.type.code to resolved.parent] ?: return@filter true
            val key = ExistingKey(book, row.time, row.type.code, row.amount.toDouble(),
                accounts[book to row.asset] ?: return@filter true, parent,
                resolved.child?.let { children[parent to it] ?: return@filter true }, row.remark, row.address,
                row.tags.map { tags[it] ?: return@filter true }.sorted(), row.excludeBudget, row.excludeTotal,
                row.reimbursable, row.received?.toDouble())
            val count = remaining[key] ?: 0
            if (count > 0) remaining[key] = count - 1
            count == 0
        }
    }

    private data class ExistingKey(val book: Long, val time: Long, val type: Int, val amount: Double,
        val account: Long, val parent: Long, val child: Long?, val remark: String?, val address: String?,
        val tags: List<Long>, val excludeBudget: Boolean, val excludeTotal: Boolean, val claim: Boolean, val received: Double?)

    suspend fun insert(scope: LedgerWriteScope, row: StatementEntry) {
        val book = books.getOrPut(row.book) {
            val id = db.bookDao().insert(AccountBookEntity(name = row.book, createTime = now, updateTime = now))
            account(id, "现金")
            account(id, "无账户")
            id
        }
        val asset = account(book, row.asset)
        val resolved = category(row)
        val parent = parents.getOrPut(row.type.code to resolved.parent) {
            db.categoryDao().insertParent(ParentCategoryEntity(name = resolved.parent, type = row.type.code, updateTime = now))
        }
        val child = resolved.child?.let { name -> children.getOrPut(parent to name) {
            db.categoryDao().insertChild(ChildCategoryEntity(name = name, parentId = parent, type = row.type.code, updateTime = now))
        } }
        val tagIds = row.tags.map { name -> tags.getOrPut(name) {
            db.tagDao().insert(TagEntity(name = name, color = 0xff00796b.toInt(), updateTime = now))
        } }
        val original = Bill(bookId = book, assetId = asset, time = row.time, type = row.type,
            amount = row.amount.toDouble(), parentCategoryId = parent, childCategoryId = child,
            tagIds = tagIds, poiAddress = row.address, remark = row.remark, reimbursable = row.reimbursable,
            excludeFromTotal = row.excludeTotal, excludeFromBudget = row.excludeBudget, createTime = now, updateTime = now)
        // A fully refunded source row is an audit record, not a second movement of funds.
        if (original.amount == 0.0 && row.refund != null) {
            scope.insertBill(original)
            return
        }
        ImportedLedgerRows.validate(scope, original).value()
        val receipt = row.received
        if (receipt == null) {
            ImportedLedgerRows.insert(scope, original, now)
            return
        }
        val destination = account(book, requireNotNull(row.receivedIn))
        val categories = db.categoryDao()
        val hidden = categories.listParents(BillType.INCOME.code, true)
            .first { it.hide && it.name == REIMBURSEMENT_CATEGORY_NAME }
        val sub = categories.listChildren(hidden.id, includeHidden = true)
            .first { it.hide && it.name == REIMBURSEMENT_CATEGORY_CHILD_NAME }
        val income = Bill(bookId = book, type = BillType.INCOME, amount = receipt.toDouble(), assetId = destination,
            parentCategoryId = hidden.id, childCategoryId = sub.id, time = requireNotNull(row.receivedAt),
            remark = "报销：${resolved.child ?: resolved.parent}", createTime = now, updateTime = now)
        ImportedLedgerRows.validate(scope, income).value()
        val incomeId = scope.insertBill(income)
        scope.adjustBalance(destination, income.amount, now)
        ImportedLedgerRows.insert(scope, original.copy(reimbursed = true, reimbursementAmount = income.amount,
            reimbursementAssetId = destination, reimbursementBillId = incomeId, reimbursedAt = income.time), now)
    }
}
