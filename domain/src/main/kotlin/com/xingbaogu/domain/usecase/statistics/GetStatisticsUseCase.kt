package com.xingbaogu.domain.usecase.statistics

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsQuery
import com.xingbaogu.domain.repository.StatisticsRepository
import java.time.DateTimeException
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlin.coroutines.cancellation.CancellationException

public class GetStatisticsUseCase public constructor(
    private val repository: StatisticsRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public operator fun invoke(query: StatisticsQuery): Flow<Result<StatisticsData>> = observeOnIo(dispatchers) {
        val parentCategoryId = query.parentCategoryId
        require(query.bookId > 0 && (parentCategoryId == null || parentCategoryId > 0))
        require(query.range.startInclusive <= query.range.endExclusive)
        requireValidZone(query.zoneId)
        repository.observeStatistics(query)
    }
}

/** Validate before opening a repository stream, including when the repository throws while creating it. */
internal fun <T> observeOnIo(
    dispatchers: AppDispatchers,
    open: () -> Flow<Result<T>>,
): Flow<Result<T>> = flow {
    emitAll(open())
}.catch { failure ->
    if (failure is CancellationException || failure !is Exception) throw failure
    emit(Result.Failure(statisticsError(failure)))
}.flowOn(dispatchers.io)

internal fun requireValidZone(zoneId: String) {
    try {
        ZoneId.of(zoneId)
    } catch (failure: DateTimeException) {
        throw IllegalArgumentException("Invalid time zone", failure)
    }
}

internal fun statisticsError(failure: Exception): AppError = when (failure) {
    is IllegalArgumentException -> AppError.VALIDATION
    else -> AppError.STORAGE
}
