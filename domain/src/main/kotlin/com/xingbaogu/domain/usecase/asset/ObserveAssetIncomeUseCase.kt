package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.flatMap
import com.xingbaogu.core.common.result.map
import com.xingbaogu.core.model.asset.AssetHistory
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.domain.repository.IncomeRepository
import com.xingbaogu.domain.usecase.ledgerFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

public data class AssetIncomeDetails public constructor(
    public val binding: AssetIncome?,
    public val balanceHistory: List<AssetHistory>,
    public val interest: List<AssetInterest>,
)

public class ObserveAssetIncomeUseCase public constructor(
    private val income: IncomeRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public operator fun invoke(
        assetId: Long,
        startInclusive: String,
        endExclusive: String,
    ): Flow<Result<AssetIncomeDetails>> = dispatchers.ledgerFlow {
        require(assetId > 0 && parseIncomeDate(startInclusive) < parseIncomeDate(endExclusive))
        combine(
            income.observeBinding(assetId),
            income.observeBalanceHistory(assetId, startInclusive, endExclusive),
            income.observeInterest(assetId, startInclusive, endExclusive),
        ) { binding, history, interest ->
            binding.flatMap { bound ->
                history.flatMap { snapshots -> interest.map { entries -> AssetIncomeDetails(bound, snapshots, entries) } }
            }
        }
    }
}
