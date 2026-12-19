package com.xingbaogu.core.common.result

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

internal class AppErrorTest {
    @Test
    fun `error categories have stable names`() {
        assertEquals(
            setOf(
                "VALIDATION", "NETWORK_DISABLED", "PERMISSION_DENIED", "AUTHENTICATION",
                "QUOTA_EXCEEDED", "TIMEOUT", "STORAGE", "CONFLICT", "UNSUPPORTED_FORMAT",
                "CORRUPT_DATA", "NETWORK", "UNKNOWN",
            ),
            AppError.entries.map { it.name }.toSet(),
        )
    }

    @Test
    fun `successful values can be transformed and chained`() {
        val result = resultOf({ error("Success must skip error mapping") }) { 21 }
            .map { it * 2 }
            .flatMap { Result.Success(it.toString()) }

        assertEquals("42", result.getOrElse { error("Success must skip fallback") })
    }

    @Test
    fun `a successful null does not trigger fallback`() {
        val result: Result<String?> = Result.Success(null)
        assertEquals(null, result.getOrElse { "fallback" })
    }

    @Test
    fun `failure skips transformations and supplies its category to fallback`() {
        val result: Result<Int> = Result.Failure(AppError.QUOTA_EXCEEDED)

        assertSame(result, result.map { error("Failure must skip map") })
        assertSame(result, result.flatMap<Int, String> { error("Failure must skip flatMap") })
        assertEquals(0, result.getOrElse { category ->
            assertSame(AppError.QUOTA_EXCEEDED, category)
            0
        })
    }

    @Test
    fun `flatMap can return a new failure`() {
        val failure = Result.Failure(AppError.CONFLICT)
        assertSame(failure, Result.Success(42).flatMap { failure })
    }

    @Test
    fun `domain mapping keeps only the chosen category`() {
        val detail = "https://user:private-password@example.test/backup"
        val exception = IOException(detail)
        val result = resultOf({ failure ->
            assertSame(exception, failure)
            AppError.AUTHENTICATION
        }) { throw exception }

        assertEquals(Result.Failure(AppError.AUTHENTICATION), result)
        assertFalse(result.toString().contains(detail))
    }

    @Test
    fun `cancellation bypasses domain mapping`() {
        val cancellation = CancellationException("cancelled")

        val thrown = assertThrows(CancellationException::class.java) {
            resultOf({ error("Cancellation must skip error mapping") }) { throw cancellation }
        }

        assertSame(cancellation, thrown)
    }

    @Test
    fun `suspending timeout propagates as cancellation`() {
        assertThrows(TimeoutCancellationException::class.java) {
            runBlocking {
                resultOf({ AppError.TIMEOUT }) {
                    withTimeout(0L) { "unreachable" }
                }
            }
        }
    }

    @Test
    fun `result transformations propagate cancellation`() {
        val cancellation = CancellationException("cancelled")
        val success = Result.Success(42)
        val failure = Result.Failure(AppError.UNKNOWN)

        assertSame(cancellation, assertThrows(CancellationException::class.java) {
            success.map { throw cancellation }
        })
        assertSame(cancellation, assertThrows(CancellationException::class.java) {
            success.flatMap<Int, String> { throw cancellation }
        })
        assertSame(cancellation, assertThrows(CancellationException::class.java) {
            failure.getOrElse { throw cancellation }
        })
    }

    @Test
    fun `domain mapping leaves JVM errors visible`() {
        val error = AssertionError("invariant")

        val thrown = assertThrows(AssertionError::class.java) {
            resultOf({ AppError.UNKNOWN }) { throw error }
        }

        assertSame(error, thrown)
    }
}
