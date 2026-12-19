package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillDraft
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.bill.TransferDraft
import com.xingbaogu.domain.repository.BillRepository
import com.xingbaogu.domain.usecase.ledgerFlow
import kotlinx.coroutines.flow.Flow

public class GetBillDetailUseCase(
    private val bills: BillRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public operator fun invoke(id: LedgerEntryId): Flow<Result<LedgerItem?>> = dispatchers.ledgerFlow {
        require(id.id > 0)
        bills.observeDetail(id)
    }

    /** Copy the editable fields with a fresh identity. The caller may choose a different entry time. */
    public fun copyBill(item: LedgerItem.Bill): BillDraft = with(item.bill) {
        BillDraft(
            bookId = bookId, type = type, amount = amount, assetId = assetId,
            parentCategoryId = parentCategoryId, childCategoryId = childCategoryId, time = time,
            remark = remark, tagIds = tagIds, imagePath = imagePath, currencyInfo = currencyInfo,
            currencyAmount = currencyAmount, currencyRate = currencyRate, excludeFromBudget = excludeFromBudget,
            excludeFromTotal = excludeFromTotal, poiAddress = poiAddress,
        )
    }

    public fun copyTransfer(item: LedgerItem.Transfer): TransferDraft = with(item.transfer) {
        TransferDraft(
            bookId = bookId, fromAssetId = fromAssetId, toAssetId = toAssetId, fromAmount = fromAmount,
            toAmount = toAmount, serviceCharge = serviceCharge, time = time, remark = remark, tagIds = tagIds,
        )
    }
}
