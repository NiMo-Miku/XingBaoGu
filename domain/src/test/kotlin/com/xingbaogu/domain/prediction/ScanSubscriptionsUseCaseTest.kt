package com.xingbaogu.domain.prediction

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Subscription
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.prediction.SubscriptionCandidate
import com.xingbaogu.core.model.prediction.SubscriptionGuess
import com.xingbaogu.domain.repository.SubscriptionRepository
import java.util.concurrent.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ScanSubscriptionsUseCaseTest {
    @Test
    fun `observing the page scans initial candidates and explicit rescan refreshes clean results`() = runTest {
        val repo = FakeSubscriptions(monthlyBills())
        val manager = manager(repo)

        val first = manager.observe().first().value().single()
        assertEquals(30, first.cycleDays)
        assertEquals(60 * DAY, first.nextExpectTime)
        assertEquals(1, repo.merges)
        assertEquals(first, manager.observe().first().value().single())
        assertEquals(1, repo.merges)
        assertEquals(Result.Success(Unit), manager.rescan())
        assertEquals(2, repo.merges)
    }

    @Test
    fun `ignoring hides a subscription and keeps its id through rescans and deletion of source bills`() = runTest {
        val repo = FakeSubscriptions(monthlyBills())
        val manager = manager(repo)
        val id = manager.observe().first().value().single().id

        assertEquals(Result.Success(Unit), manager.setIgnored(id))
        assertTrue(manager.observe().first().value().isEmpty())
        repo.candidates = monthlyBills() + monthlyBills().last().copy(time = 60 * DAY)
        manager.rescan().value()
        val refreshed = manager.observe(includeIgnored = true).first().value().single()
        assertEquals(id, refreshed.id)
        assertTrue(refreshed.ignored)
        assertEquals(90 * DAY, refreshed.nextExpectTime)

        repo.candidates = emptyList()
        manager.rescan().value()
        assertEquals(refreshed, manager.observe(includeIgnored = true).first().value().single())
    }

    @Test
    fun `a modification during merge leaves the page dirty even at the same clock time`() = runTest {
        val repo = FakeSubscriptions(monthlyBills())
        val manager = manager(repo)
        repo.duringMerge = { repo.candidates = monthlyBills("更新会员") }
        manager.rescan().value()
        repo.duringMerge = {}

        val updated = manager.observe().first().value().single()
        assertEquals("更新会员", updated.name)
        assertEquals(2, repo.merges)
        repo.candidates = repo.candidates.dropLast(1)
        assertTrue(manager.observe().first().value().isEmpty())
        assertEquals(3, repo.merges)
    }

    @Test
    fun `a failed merge preserves previous results and the next access retries`() = runTest {
        val repo = FakeSubscriptions(monthlyBills())
        val manager = manager(repo)
        val previous = manager.observe().first().value()
        repo.candidates = monthlyBills("新会员")
        repo.duringMerge = { error("injected before commit") }

        assertEquals(Result.Failure(AppError.STORAGE), manager.rescan())
        assertEquals(previous, repo.rows.value)
        assertEquals(Result.Failure(AppError.STORAGE), manager.observe().first())
        repo.duringMerge = {}
        assertEquals("新会员", manager.observe().first().value().single().name)
    }

    @Test
    fun `cancellation propagates and a later scan can retry`() = runTest {
        val repo = FakeSubscriptions(monthlyBills())
        val manager = manager(repo)
        repo.duringMerge = { throw CancellationException() }
        assertThrows<CancellationException> { manager.rescan() }
        repo.duringMerge = {}
        assertEquals(1, manager.observe().first().value().size)
    }

    private fun TestScope.manager(repo: FakeSubscriptions): ManageSubscriptionsUseCase {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(dispatcher, dispatcher)
        return ManageSubscriptionsUseCase(repo, dispatchers) { 99 }
    }

    private fun monthlyBills(remark: String = "云存储会员") = List(2) { index ->
        SubscriptionCandidate(LedgerDisplayType.EXPENSE, index * 30 * DAY, 25.0, 1, 2, "软件", remark)
    }

    private class FakeSubscriptions(var candidates: List<SubscriptionCandidate>) : SubscriptionRepository {
        val rows = MutableStateFlow(emptyList<Subscription>())
        var merges = 0
        var duringMerge: () -> Unit = {}
        private var lastId = 0L

        override fun observeSubscriptions(includeIgnored: Boolean): Flow<Result<List<Subscription>>> =
            rows.map { values -> Result.Success(values.filter { includeIgnored || !it.ignored }) }

        override suspend fun listCandidates() = Result.Success(candidates)

        override suspend fun listExpected(range: TimeRange): Result<List<Subscription>> = error("Unexpected call")

        override suspend fun mergeScan(guesses: List<SubscriptionGuess>, scannedAt: Long): Result<Unit> {
            merges++
            val remaining = rows.value.associateBy { it.categoryId to it.amount }.toMutableMap()
            val refreshed = guesses.map { guess ->
                val previous = remaining.remove(guess.categoryId to guess.amount)
                Subscription(
                    previous?.id ?: ++lastId, guess.name, guess.amount, guess.cycleDays, guess.assetId,
                    guess.categoryId, guess.lastBillTime, guess.nextExpectTime, guess.confidence,
                    previous?.ignored ?: false, scannedAt,
                )
            }
            duringMerge()
            rows.value = refreshed + remaining.values.filter { it.ignored }
            return Result.Success(Unit)
        }

        override suspend fun setIgnored(id: Long, ignored: Boolean, updatedAt: Long): Result<Unit> {
            rows.value = rows.value.map { row ->
                if (row.id == id) row.copy(ignored = ignored, updateTime = updatedAt) else row
            }
            return Result.Success(Unit)
        }
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}

private fun <T> Result<T>.value(): T = (this as Result.Success<T>).value
