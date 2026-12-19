package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.bill.LedgerPage
import kotlinx.coroutines.flow.Flow

/** Read port for both bills and transfers. A missing detail is represented by a successful null. */
public interface BillRepository {
    /**
     * Ordered by time descending, bills before transfers at the same time, then ID descending.
     * The first page has 50 entries by default. Pass a null cursor for the initial load, a refresh,
     * or any query change. Use the returned next cursor with the same query only. A null next cursor marks the end.
     */
    public suspend fun getPage(query: BillQuery, cursor: LedgerCursor? = null): Result<LedgerPage>

    public fun observeDetail(id: LedgerEntryId): Flow<Result<LedgerItem?>>
}
