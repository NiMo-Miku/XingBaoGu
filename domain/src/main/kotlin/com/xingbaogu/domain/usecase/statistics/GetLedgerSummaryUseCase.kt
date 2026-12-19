package com.xingbaogu.domain.usecase.statistics

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.statistics.LedgerSummary
import com.xingbaogu.domain.repository.StatisticsRepository
import kotlinx.coroutines.flow.Flow

/** 全账本累计：已记账笔数与首笔账单时间，供「我的」页顶部一行使用。 */
public class GetLedgerSummaryUseCase public constructor(
    private val repository: StatisticsRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public operator fun invoke(bookId: Long): Flow<Result<LedgerSummary>> = observeOnIo(dispatchers) {
        require(bookId > 0)
        repository.observeLedgerSummary(bookId)
    }
}
