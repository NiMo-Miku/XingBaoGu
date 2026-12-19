package com.xingbaogu.domain.usecase

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.resultOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

internal class LedgerFailure(val error: AppError) : Exception()

internal fun ledgerConflict(): Nothing = throw LedgerFailure(AppError.CONFLICT)

internal fun <T> Result<T>.requireValue(): T = when (this) {
    is Result.Success -> value
    is Result.Failure -> throw LedgerFailure(error)
}

private fun ledgerError(failure: Exception): AppError = when (failure) {
    is LedgerFailure -> failure.error
    is IllegalArgumentException -> AppError.VALIDATION
    else -> AppError.STORAGE
}

internal suspend fun <T> AppDispatchers.ledgerCall(block: suspend () -> T): Result<T> = withContext(io) {
    resultOf(::ledgerError) { block() }
}

internal fun <T> AppDispatchers.ledgerFlow(source: () -> Flow<Result<T>>): Flow<Result<T>> =
    flow { emitAll(source()) }.catch { failure ->
        if (failure is CancellationException || failure !is Exception) throw failure
        emit(Result.Failure(ledgerError(failure)))
    }.flowOn(io)
