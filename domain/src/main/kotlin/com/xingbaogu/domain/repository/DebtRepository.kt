package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.DebtDetail
import kotlinx.coroutines.flow.Flow

/** 借贷记录的只读端口；写入统一走 [LedgerWriteRepository] 的事务与借贷用例。 */
public interface DebtRepository {
    public fun observeDebts(bookId: Long): Flow<Result<List<DebtDetail>>>
}
