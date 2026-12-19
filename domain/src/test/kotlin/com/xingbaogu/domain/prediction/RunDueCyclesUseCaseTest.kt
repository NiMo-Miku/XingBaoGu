package com.xingbaogu.domain.prediction

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.Cycle
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.repository.CycleRepository
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import io.mockk.mockk
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RunDueCyclesUseCaseTest {
    @Test
    fun `catch up on every due daily bill and retry without duplicating balance changes`() = runTest {
        val cycle = cycle()
        val store = FakeCycles(cycle)
        val run = runner(store)
        val through = millis("2024-01-03")

        assertEquals(listOf(1L, 2L, 3L), (run(through) as Result.Success).value.billIds)
        assertEquals((1..3).map { millis("2024-01-0$it") }, store.bills.map { it.time })
        assertEquals(25.0, store.balance)
        assertEquals(millis("2024-01-04"), store.current(cycle.id).nextTime)
        assertEquals(Result.Success(RunDueCyclesUseCase.Report(emptyList(), emptyList())), run(through))
        assertEquals(3, store.bills.size)
        assertEquals(25.0, store.balance)
    }

    @Test
    fun `monthly 31 skips short months and reminder retries return no duplicate`() = runTest {
        val cycle = cycle(rule = "FREQ=MONTHLY;BYMONTHDAY=31", start = "2024-01-31").copy(autoCreate = false)
        val store = FakeCycles(cycle)
        val run = runner(store)
        val through = millis("2024-04-30")

        val report = (run(through) as Result.Success).value
        assertEquals(listOf(millis("2024-01-31"), millis("2024-03-31")), report.reminders.map { it.scheduledAt })
        assertTrue(report.billIds.isEmpty())
        assertTrue(store.bills.isEmpty())
        assertEquals(millis("2024-05-31"), store.current(cycle.id).nextTime)
        assertTrue((run(through) as Result.Success).value.reminders.isEmpty())
    }

    @Test
    fun `weekly interval and leap year keep their cadence and disabled cycles stay untouched`() = runTest {
        val weekly = cycle("RRULE:FREQ=WEEKLY;INTERVAL=2")
        val yearly = cycle("FREQ=YEARLY", "2024-02-29").copy(
            id = 2, type = BillType.INCOME, parentCategoryId = 2, childCategoryId = 2,
        )
        val disabled = cycle().copy(id = 3, enabled = false)
        val store = FakeCycles(weekly, yearly, disabled)
        val run = runner(store)

        run(millis("2024-01-15"))
        assertEquals(millis("2024-01-29"), store.current(weekly.id).nextTime)
        store.schedules[weekly.id] = store.current(weekly.id).copy(enabled = false)
        assertEquals(1, (run(millis("2024-02-29")) as Result.Success).value.billIds.size)
        assertEquals(millis("2028-02-29"), store.current(yearly.id).nextTime)
        assertEquals(disabled, store.current(disabled.id))
        assertEquals(75.0, store.balance)
    }

    @Test
    fun `concurrent runners recheck stale candidates and both together create one bill`() = runTest {
        val store = FakeCycles(cycle())
        val run = runner(store)
        val time = millis("2024-01-01")
        val bothListed = CompletableDeferred<Unit>()
        var reads = 0
        store.afterList = {
            if (++reads == 2) bothListed.complete(Unit)
            bothListed.await()
        }
        val first = async { run(time) }
        val second = async { run(time) }

        assertEquals(1, listOf(first.await(), second.await()).sumOf { (it as Result.Success).value.billIds.size })
        assertEquals(1, store.bills.size)
        assertEquals(75.0, store.balance)
    }

    @Test
    fun `advancement failure rolls back the bill and balance before retry`() = runTest {
        val cycle = cycle()
        val store = FakeCycles(cycle)
        val run = runner(store)
        val time = millis("2024-01-01")
        store.failAdvance = true

        assertEquals(Result.Failure(AppError.STORAGE), run(time))
        assertEquals(cycle, store.current(cycle.id))
        assertTrue(store.bills.isEmpty())
        assertEquals(100.0, store.balance)
        store.failAdvance = false
        assertEquals(listOf(1L), (run(time) as Result.Success).value.billIds)
        assertEquals(75.0, store.balance)
    }

    @Test
    fun `unsupported rules fail without writing any due bills`() = runTest {
        val invalid = cycle("FREQ=DAILY;INTERVAL=0").copy(id = 2)
        val store = FakeCycles(cycle(), invalid)
        assertEquals(Result.Failure(AppError.VALIDATION), runner(store)(millis("2024-01-01")))
        assertTrue(store.bills.isEmpty())
        assertEquals(invalid, store.current(invalid.id))
    }

    private fun TestScope.runner(store: FakeCycles): RunDueCyclesUseCase {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return RunDueCyclesUseCase(store, store, ZoneOffset.UTC, AppDispatchers(dispatcher, dispatcher)) { 123 }
    }

    private fun cycle(rule: String = "FREQ=DAILY", start: String = "2024-01-01") = Cycle(
        id = 1, bookId = 1, type = BillType.EXPENSE, amount = 25.0, assetId = 1,
        parentCategoryId = 1, childCategoryId = 1, rule = rule, nextTime = millis(start),
        autoCreate = true, updateTime = 0,
    )

    private fun millis(day: String) = Instant.parse("${day}T09:00:00Z").toEpochMilli()

    private class FakeCycles(vararg cycles: Cycle) : CycleRepository, LedgerWriteRepository {
        private val mutex = Mutex()
        val schedules = cycles.associateBy { it.id }.toMutableMap()
        var bills = emptyList<Bill>()
            private set
        var balance = 100.0
            private set
        var failAdvance = false
        var afterList: suspend () -> Unit = {}

        fun current(id: Long) = schedules.getValue(id)

        override fun observeCycles(bookId: Long) = error("Unexpected call")
        override suspend fun save(cycle: Cycle) = error("Unexpected call")
        override suspend fun delete(id: Long) = error("Unexpected call")
        override suspend fun listDue(throughTime: Long): Result<List<Cycle>> {
            val due = schedules.values.filter { it.enabled && it.nextTime <= throughTime }
            afterList()
            return Result.Success(due)
        }

        override suspend fun <T> inTransaction(block: suspend LedgerWriteScope.() -> T): T = mutex.withLock {
            val pendingBills = bills.toMutableList()
            val pendingCycles = schedules.toMutableMap()
            var pendingBalance = balance
            val scope = object : LedgerWriteScope by mockk<LedgerWriteScope>() {
                override suspend fun findCycle(id: Long) = pendingCycles[id]

                override suspend fun updateCycle(cycle: Cycle) {
                    if (failAdvance) error("injected advancement failure")
                    pendingCycles[cycle.id] = cycle
                }

                override suspend fun insertBill(bill: Bill): Long {
                    val id = pendingBills.size + 1L
                    pendingBills += bill.copy(id = id)
                    return id
                }

                override suspend fun findBook(id: Long) = AccountBook(id = id, name = "book", createTime = 0, updateTime = 0)

                override suspend fun findAsset(id: Long) = Asset(
                    id = id, bookId = 1, name = "asset", type = AssetType.CASH_ACCOUNT,
                    balance = pendingBalance, createTime = 0, updateTime = 0,
                )

                override suspend fun findParentCategory(id: Long) = ParentCategory(
                    id = id, name = "parent", type = categoryType(id), updateTime = 0,
                )

                override suspend fun findChildCategory(id: Long) = ChildCategory(
                    id = id, parentId = id, name = "child", type = categoryType(id), updateTime = 0,
                )

                private fun categoryType(id: Long) = if (id == 1L) CategoryType.EXPENSE else CategoryType.INCOME

                override suspend fun adjustBalance(assetId: Long, delta: Double, updatedAt: Long) {
                    pendingBalance += delta
                }
            }
            val result = scope.block()
            bills = pendingBills
            balance = pendingBalance
            schedules.putAll(pendingCycles)
            result
        }
    }
}
