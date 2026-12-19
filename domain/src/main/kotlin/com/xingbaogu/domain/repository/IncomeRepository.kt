package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.AssetHistory
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.AssetInterest
import kotlinx.coroutines.flow.Flow

/** Income read port. Binding changes and accrual writes go through [LedgerWriteScope]. */
public interface IncomeRepository {
    public suspend fun getBinding(assetId: Long): Result<AssetIncome?>
    public suspend fun listAutoSyncBindings(): Result<List<AssetIncome>>
    public fun observeBinding(assetId: Long): Flow<Result<AssetIncome?>>

    /** ISO dates in the half-open range [startInclusive, endExclusive). */
    public fun observeInterest(
        assetId: Long,
        startInclusive: String,
        endExclusive: String,
    ): Flow<Result<List<AssetInterest>>>

    public fun observeBalanceHistory(
        assetId: Long,
        startInclusive: String,
        endExclusive: String,
    ): Flow<Result<List<AssetHistory>>>
}
