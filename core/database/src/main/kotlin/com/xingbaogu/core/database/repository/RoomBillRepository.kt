package com.xingbaogu.core.database.repository

import androidx.room.withTransaction
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.dao.TransferWithRelations
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.database.relation.BillWithRelations
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerEntryKind
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.bill.LedgerPage
import com.xingbaogu.core.model.bill.LedgerTag
import com.xingbaogu.core.model.bill.ReimbursementSource
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.repository.BillRepository
import kotlinx.coroutines.flow.Flow

internal class RoomBillRepository(private val db: XingbaoguDatabase) : BillRepository {
    private val bills = db.billDao()
    private val transfers = db.transferDao()
    private val tags = db.tagDao()

    override suspend fun getPage(query: BillQuery, cursor: LedgerCursor?): Result<LedgerPage> {
        if (query.pageSize !in 1 until Int.MAX_VALUE) return Result.Failure(AppError.VALIDATION)
        val range = query.range
        if (range != null && range.startInclusive >= range.endExclusive) {
            return if (range.startInclusive == range.endExclusive) Result.Success(LedgerPage(emptyList()))
            else Result.Failure(AppError.VALIDATION)
        }
        return Result.Success(db.withTransaction { loadPage(query, cursor) })
    }

    private suspend fun loadPage(query: BillQuery, cursor: LedgerCursor?): LedgerPage = with(query) {
        val start = range?.startInclusive ?: Long.MIN_VALUE
        val end = range?.endExclusive
        val text = keyword?.takeIf { it.isNotBlank() }
        val limit = pageSize + 1
        val billRows = if (type == LedgerDisplayType.TRANSFER) emptyList() else bills.page(
            bookId, start, end, limit, assetId,
            type = when (type) {
                LedgerDisplayType.EXPENSE -> BillType.EXPENSE.code
                LedgerDisplayType.INCOME -> BillType.INCOME.code
                else -> null
            },
            parentCategoryId = parentCategoryId, childCategoryId = childCategoryId,
            parentOnlyCategory = if (parentOnlyCategory) 1 else 0,
            tagId = tagId, minAmount = minAmount, maxAmount = maxAmount, keyword = text,
            reimbursableOnly = if (reimbursableOnly) 1 else 0,
            reimbursedOnly = if (reimbursedOnly) 1 else 0,
            beforeTime = cursor?.time, beforeId = cursor?.takeIf { it.kind == LedgerEntryKind.BILL }?.id,
        )
        val includeTransfers = !parentOnlyCategory && parentCategoryId == null && childCategoryId == null &&
            (type == null || type == LedgerDisplayType.TRANSFER)
        val transferRows = if (!includeTransfers) emptyList() else transfers.page(
            bookId, start, end, limit, assetId, tagId, minAmount, maxAmount, text,
            beforeTime = cursor?.time, beforeId = cursor?.takeIf { it.kind == LedgerEntryKind.TRANSFER }?.id,
            includeCursorTime = cursor?.kind == LedgerEntryKind.BILL,
        )
        val ordered = (billRows.map { it.toItem() } + transferRows.map { it.toItem() }).sortedWith(pageOrder)
        val page = ordered.take(pageSize)
        val next = page.lastOrNull()?.takeIf { ordered.size > pageSize }?.let {
            LedgerCursor(it.time, it.entryId.kind, it.entryId.id)
        }
        LedgerPage(withTags(page), next)
    }

    override fun observeDetail(id: LedgerEntryId): Flow<Result<LedgerItem?>> =
        db.observeRows("bill", "transfer", "asset", "parent_category", "child_category", "tag") {
            db.withTransaction {
                val item = when (id.kind) {
                    LedgerEntryKind.BILL -> bills.detail(id.id)?.toItem()
                    LedgerEntryKind.TRANSFER -> transfers.detail(id.id)?.toItem()
                }
                item?.let { withTags(listOf(it)).single() }
            }
        }

    private suspend fun withTags(items: List<LedgerItem>): List<LedgerItem> {
        val lookup = tags.resolveIds(items.flatMap { it.tagIds }).associate { it.id to LedgerTag(it.id, it.name) }
        val incomeIds = items.filterIsInstance<LedgerItem.Bill>()
            .filter { it.bill.type == BillType.INCOME }
            .map { it.bill.id }
        val reimbursementSources = mutableMapOf<Long, ReimbursementSource>()
        incomeIds.chunked(900).forEach { chunk ->
            bills.reimbursementSources(chunk).forEach { source ->
                val sourceBill = source.bill.toModel()
                val incomeId = sourceBill.reimbursementBillId ?: return@forEach
                reimbursementSources[incomeId] = ReimbursementSource(
                    billId = sourceBill.id,
                    title = sourceBill.remark?.takeIf(String::isNotBlank) ?: source.childCategoryName ?: source.parentCategoryName,
                    amount = sourceBill.amount,
                )
            }
        }
        return items.map { item ->
            val related = item.tagIds.distinct().mapNotNull(lookup::get)
            when (item) {
                is LedgerItem.Bill -> item.copy(
                    tags = related,
                    reimbursementSource = reimbursementSources[item.bill.id],
                )
                is LedgerItem.Transfer -> item.copy(tags = related)
            }
        }
    }
}

private val pageOrder = compareByDescending<LedgerItem> { it.time }
    .thenBy { it.entryId.kind }.thenByDescending { it.entryId.id }

private val LedgerItem.tagIds: List<Long>
    get() = when (this) {
        is LedgerItem.Bill -> bill.tagIds
        is LedgerItem.Transfer -> transfer.tagIds
    }

private fun BillWithRelations.toItem() = LedgerItem.Bill(
    bill.toModel(), assetName, parentCategoryName, childCategoryName ?: "仅一级",
    assetIconUrl = assetIconUrl, parentCategoryIconUrl = parentCategoryIconUrl, childCategoryIconUrl = childCategoryIconUrl,
)

private fun TransferWithRelations.toItem() = LedgerItem.Transfer(
    transfer.toModel(), fromAssetName.orEmpty(), toAssetName.orEmpty(),
    fromAssetIconUrl = fromAssetIconUrl, toAssetIconUrl = toAssetIconUrl,
)
