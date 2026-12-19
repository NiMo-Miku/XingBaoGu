package com.xingbaogu.domain.usecase.bill

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerPage
import com.xingbaogu.domain.repository.BillRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue

public class GetBillsUseCase(
    private val bills: BillRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    /** Start again with a null cursor on refresh or when changing the book or filters. */
    public suspend operator fun invoke(query: BillQuery, cursor: LedgerCursor? = null): Result<LedgerPage> =
        dispatchers.ledgerCall {
            require(query.bookId > 0 && query.pageSize in 1 until Int.MAX_VALUE)
            query.range?.let { require(it.startInclusive <= it.endExclusive) }
            if (query.minAmount != null && query.maxAmount != null) {
                require(checkNotNull(query.minAmount) <= checkNotNull(query.maxAmount))
            }
            require(cursor == null || cursor.id > 0)
            bills.getPage(query, cursor).requireValue()
        }
}
