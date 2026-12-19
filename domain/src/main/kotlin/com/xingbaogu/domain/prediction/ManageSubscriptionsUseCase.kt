package com.xingbaogu.domain.prediction

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Subscription
import com.xingbaogu.domain.repository.SubscriptionRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerFlow
import com.xingbaogu.domain.usecase.requireValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onStart

public class ManageSubscriptionsUseCase(
    private val repository: SubscriptionRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val scan = ScanSubscriptionsUseCase(repository, dispatchers, now)

    public fun observe(includeIgnored: Boolean = false): Flow<Result<List<Subscription>>> =
        dispatchers.ledgerFlow { repository.observeSubscriptions(includeIgnored) }.onStart {
            val result = scan.scanIfDirty()
            if (result is Result.Failure) emit(result)
        }

    public suspend fun rescan(): Result<Unit> = scan()

    public suspend fun setIgnored(id: Long, ignored: Boolean = true): Result<Unit> = dispatchers.ledgerCall {
        require(id > 0)
        repository.setIgnored(id, ignored, now()).requireValue()
    }
}
