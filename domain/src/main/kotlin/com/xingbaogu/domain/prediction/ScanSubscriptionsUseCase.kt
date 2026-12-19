package com.xingbaogu.domain.prediction

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.prediction.SubscriptionCandidate
import com.xingbaogu.domain.repository.SubscriptionRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

public class ScanSubscriptionsUseCase(
    private val repository: SubscriptionRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var scannedCandidates: List<SubscriptionCandidate>? = null
    private var scannedVersion: Any? = null

    /** An explicit scan always runs the detector, including when the candidate snapshot is unchanged. */
    public suspend operator fun invoke(): Result<Unit> = scan(force = true)

    /** On page entry, check the current candidate projection before using persisted results. */
    public suspend fun scanIfDirty(): Result<Unit> = scan(force = false)

    private suspend fun scan(force: Boolean): Result<Unit> = dispatchers.ledgerCall {
        scanMutex.withLock {
            val candidates = repository.listCandidates().requireValue().toList()
            if (force || scannedVersion !== mergeVersion || candidates != scannedCandidates) {
                scannedVersion = null
                val guesses = withContext(dispatchers.default) { SubscriptionDetector.detect(candidates) }
                repository.mergeScan(guesses, now()).requireValue()
                // Leave the exact input as the clean snapshot. Edits made during detection or
                // merging still differ from it, even if their write timestamps match this scan.
                scannedCandidates = candidates
                mergeVersion = Any()
                scannedVersion = mergeVersion
            }
        }
    }

    private companion object {
        // Serialize scan commits even across different use case instances observing the same database.
        val scanMutex = Mutex()
        var mergeVersion = Any()
    }
}
