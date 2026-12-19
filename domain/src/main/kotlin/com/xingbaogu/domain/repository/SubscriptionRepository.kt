package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Subscription
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.prediction.SubscriptionCandidate
import com.xingbaogu.core.model.prediction.SubscriptionGuess
import kotlinx.coroutines.flow.Flow

public interface SubscriptionRepository {
    public fun observeSubscriptions(includeIgnored: Boolean = false): Flow<Result<List<Subscription>>>
    public suspend fun listCandidates(): Result<List<SubscriptionCandidate>>
    public suspend fun listExpected(range: TimeRange): Result<List<Subscription>>

    /** Merges the scan by child category and exact amount, keeping ignored entries across rescans. */
    public suspend fun mergeScan(guesses: List<SubscriptionGuess>, scannedAt: Long): Result<Unit>

    public suspend fun setIgnored(id: Long, ignored: Boolean, updatedAt: Long): Result<Unit>
}
