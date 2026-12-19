package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Asset
import kotlinx.coroutines.flow.Flow

public interface AssetRepository {
    public fun observeAssets(bookId: Long, includeHidden: Boolean = false): Flow<Result<List<Asset>>>
    public fun observeAsset(id: Long): Flow<Result<Asset?>>
    public suspend fun getAsset(id: Long): Result<Asset?>
    public suspend fun listAssets(bookId: Long, includeHidden: Boolean = false): Result<List<Asset>>

    /** Creates with the opening balance or updates metadata while keeping the current balance. */
    public suspend fun save(asset: Asset): Result<Long>

    /** Updates the balance and resets the interest calculation baseline atomically. */
    public suspend fun setBalance(id: Long, balance: Double, updatedAt: Long): Result<Unit>

    public suspend fun setHidden(id: Long, hidden: Boolean): Result<Unit>
    public suspend fun reorder(bookId: Long, orderedIds: List<Long>): Result<Unit>
    public suspend fun hasReferences(id: Long): Result<Boolean>

    /** Rechecks references atomically. */
    public suspend fun delete(id: Long): Result<Unit>
}
