package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.ledgerConflict

internal suspend fun LedgerWriteScope.validateReferences(bill: Bill, previous: Bill? = null, restore: Boolean = false) {
    requireBook(bill.bookId, restore || previous?.bookId == bill.bookId)
    val parts = bill.paymentParts.ifEmpty { mapOf(bill.assetId to bill.amount) }
    require(parts.values.all { it > 0.0 && it.isFinite() } && kotlin.math.abs(parts.values.sum() - bill.amount) < 0.000001)
    require(bill.assetId in parts)
    for (id in parts.keys) {
        val retained = previous != null && previous.bookId == bill.bookId &&
            (previous.assetId == id || id in previous.paymentParts)
        requireAsset(id, bill.bookId, restore || retained)
    }
    val parent = findParentCategory(bill.parentCategoryId) ?: ledgerConflict()
    require(parent.type.code == bill.type.code)
    val child = bill.childCategoryId?.let { findChildCategory(it) ?: ledgerConflict() }
    if (child != null) require(child.parentId == parent.id && child.type == parent.type)
    val retainingCategory = previous != null && previous.parentCategoryId == parent.id && previous.childCategoryId == bill.childCategoryId
    require(restore || retainingCategory || (!parent.hide && (child == null || !child.hide)) ||
        (child != null && DefaultIncomeCategories.isCarrier(parent, child)))
    requireTags(bill.tagIds)
}

internal suspend fun LedgerWriteScope.validateReferences(
    transfer: Transfer,
    previous: Transfer? = null,
    restore: Boolean = false,
) {
    require(transfer.fromAssetId != transfer.toAssetId)
    requireBook(transfer.bookId, restore || previous?.bookId == transfer.bookId)
    val sameBook = previous?.bookId == transfer.bookId
    requireAsset(transfer.fromAssetId, transfer.bookId, restore || (sameBook && previous?.fromAssetId == transfer.fromAssetId))
    requireAsset(transfer.toAssetId, transfer.bookId, restore || (sameBook && previous?.toAssetId == transfer.toAssetId))
    requireTags(transfer.tagIds)
}

private suspend fun LedgerWriteScope.requireBook(id: Long, allowHidden: Boolean) {
    val book = findBook(id) ?: ledgerConflict()
    require(allowHidden || !book.hide)
}

private suspend fun LedgerWriteScope.requireAsset(id: Long, bookId: Long, allowHidden: Boolean) {
    val asset = findAsset(id) ?: ledgerConflict()
    require(asset.bookId == bookId && (allowHidden || !asset.hide))
}

private suspend fun LedgerWriteScope.requireTags(ids: List<Long>) {
    if (ids.isNotEmpty() && findTags(ids).map { it.id }.toSet() != ids.toSet()) ledgerConflict()
}

internal suspend fun LedgerWriteScope.applyBalance(bill: Bill, now: Long, reverse: Boolean = false) {
    val delta = if (bill.type == BillType.EXPENSE) -1 else 1
    val parts = bill.paymentParts.ifEmpty { mapOf(bill.assetId to bill.amount) }
    parts.forEach { (assetId, amount) -> adjustBalance(assetId, if (reverse) -delta * amount else delta * amount, now) }
}

internal suspend fun LedgerWriteScope.applyBalance(transfer: Transfer, now: Long, reverse: Boolean = false) {
    val debit = transfer.fromAmount + transfer.serviceCharge
    require(debit.isFinite())
    adjustBalance(transfer.fromAssetId, if (reverse) debit else -debit, now)
    adjustBalance(transfer.toAssetId, if (reverse) -transfer.toAmount else transfer.toAmount, now)
}
