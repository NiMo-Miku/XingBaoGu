package com.xingbaogu.core.common.result

import kotlin.coroutines.cancellation.CancellationException

/** Outcome exposed by the domain layer. Coroutine cancellation propagates as an exception. */
public sealed interface Result<out T> {
    public data class Success<T> public constructor(public val value: T) : Result<T>

    public data class Failure public constructor(public val error: AppError) : Result<Nothing>
}

/** Transforms a successful value. Exceptions from [transform] propagate to the caller. */
public inline fun <T, R> Result<T>.map(transform: (T) -> R): Result<R> = when (this) {
    is Result.Success -> Result.Success(transform(value))
    is Result.Failure -> this
}

/** Chains operations that already produce a [Result]. */
public inline fun <T, R> Result<T>.flatMap(transform: (T) -> Result<R>): Result<R> = when (this) {
    is Result.Success -> transform(value)
    is Result.Failure -> this
}

/** Returns the value on success and evaluates [onFailure] only for a failure. */
public inline fun <T> Result<T>.getOrElse(onFailure: (AppError) -> T): T = when (this) {
    is Result.Success -> value
    is Result.Failure -> onFailure(error)
}

/** Maps Data exceptions to categories at the Domain boundary and rethrows cancellation. */
public inline fun <T> resultOf(mapError: (Exception) -> AppError, block: () -> T): Result<T> =
    try {
        Result.Success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.Failure(mapError(failure))
    }
