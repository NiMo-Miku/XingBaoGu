package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.AccountBook
import kotlinx.coroutines.flow.Flow

public interface BookRepository {
    public fun observeBooks(includeHidden: Boolean = false): Flow<Result<List<AccountBook>>>
    public suspend fun save(book: AccountBook): Result<Long>
    public suspend fun setHidden(id: Long, hidden: Boolean): Result<Unit>
    public suspend fun reorder(orderedIds: List<Long>): Result<Unit>
    public suspend fun hasReferences(id: Long): Result<Boolean>

    /** Rechecks references atomically before deleting an unused book. */
    public suspend fun delete(id: Long): Result<Unit>
}
