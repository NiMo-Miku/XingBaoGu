package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.asset.FundYield
import com.xingbaogu.core.model.asset.ManualYieldInput
import com.xingbaogu.core.model.asset.SyncTrigger.MANUAL
import com.xingbaogu.core.model.asset.SyncTrigger.PAGE
import com.xingbaogu.core.model.asset.SyncTrigger.SCHEDULED
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.usecase.bill.success
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal class SyncFundIncomeUseCaseTest {
    private val fixture = AssetIncomeFixture()

    @Test
    fun `first sync keeps original dates across months and compounds seven equal daily yields`() = runTest {
        fixture.bind()(1, "000539", "fund").success()
        val dates = (0L..6L).map { LocalDate.parse("2026-11-26").plusDays(it).toString() }
        fixture.fetch = { request ->
            assertEquals(AssetIncomeFixture.Request("000539", dates.first(), dates.last()), request)
            Result.Success((dates.reversed() + listOf(dates.first(), "2026-11-25", "2026-12-03"))
                .map { observation(request.code, it, 0.2433) })
        }
        val report = fixture.sync()(1, MANUAL).success()
        assertEquals(dates, fixture.state.interest.map { it.date })
        var balance = 10_000.0
        for (entry in fixture.state.interest) {
            assertEquals(balance, entry.balance)
            balance += balance / 10_000 * 0.2433
        }
        assertEquals(balance, fixture.state.assets.getValue(1).balance)
        assertEquals(7, report.results.single().syncedDays)
        assertEquals("2026-12-02", report.results.single().scannedThroughDate)
        assertEquals(0.2433, fixture.state.bindings.getValue(1).lastYield)
        assertTrue(report.warnings.isEmpty())
        assertEquals(0, fixture.sync()(1, MANUAL).success().results.single().syncedDays)
        assertEquals(1, fixture.requests.size)
    }

    @Test
    fun `over ninety days skips backfill and exactly ninety days still scans`() = runTest {
        val first = fixture.bind()(1, "000539", "one").success()
        val second = fixture.bind()(2, "000539", "two").success()
        val cutoff = LocalDate.now(fixture.clock).minusDays(90)
        fixture.state = fixture.state.copy(bindings = mapOf(
            1L to first.copy(lastSyncDate = cutoff.minusDays(1).toString()),
            2L to second.copy(lastSyncDate = cutoff.toString()),
        ))
        val expired = fixture.sync()(1, MANUAL).success()
        assertEquals("EXPIRED_WINDOW", expired.warnings.single().reason)
        assertEquals("2026-12-02", fixture.state.bindings.getValue(1).lastSyncDate)
        assertTrue(fixture.requests.isEmpty())
        assertEquals(89, fixture.sync()(2, MANUAL).success().warnings.size)
        assertEquals(cutoff.plusDays(1).toString(), fixture.requests.single().from)
    }

    @Test
    fun `missing and invalid days warn while manually posted and zero yield days are retained`() = runTest {
        fixture.bind()(1, "000539", "fund").success()
        val manual = fixture.manual()(ManualYieldInput(1, "2026-11-26", 1.0)).success()
        fixture.fetch = { request -> Result.Success(listOf(
            observation(request.code, "2026-11-26", 2.0),
            observation(request.code, "2026-11-27", 99.0),
            observation(request.code, "2026-12-01", 0.0),
            observation(request.code, "2026-12-02", 1.0),
            observation(request.code, "2026-12-02", 2.0),
        )) }
        val result = fixture.sync()(1, MANUAL).success()
        assertEquals(listOf(manual.date, "2026-12-01"), fixture.state.interest.map { it.date })
        assertEquals(10_001.0, fixture.state.assets.getValue(1).balance)
        assertEquals(1, result.results.single().syncedDays)
        assertEquals(5, result.warnings.size)
        assertEquals(listOf("2026-11-27", "2026-12-02"), result.warnings.filter { it.reason == "INVALID_YIELD" }.map { it.date })
        assertEquals("2026-11-26", fixture.state.bindings.getValue(1).lastSyncDate)
    }

    @Test
    fun `both switches gate manual refresh and disabled bindings require explicit refresh`() = runTest {
        fixture.bind()(1, "000539", "fund", autoSync = false).success()
        val settings = fixture.settings
        fixture.settings = settings.copy(enableNetwork = false)
        assertEquals(Result.Failure(AppError.NETWORK_DISABLED), fixture.sync()(1, MANUAL))
        fixture.settings = settings.copy(enableMarketSync = false)
        assertEquals(Result.Failure(AppError.NETWORK_DISABLED), fixture.sync()(1, MANUAL))
        fixture.settings = settings
        assertTrue(fixture.sync()(null, SCHEDULED).success().results.isEmpty())
        assertEquals(0, fixture.sync()(1, PAGE).success().results.single().syncedDays)
        assertTrue(fixture.requests.isEmpty())
        fixture.sync()(1, MANUAL).success()
        assertEquals(1, fixture.requests.size)
    }

    @Test
    fun `automatic triggers throttle incomplete yields for one hour and allow late publication retry`() = runTest {
        val binding = fixture.bind()(1, "000539", "fund").success()
        // 昨天同步过：今天首次自动触发应放行。
        fixture.state = fixture.state.copy(bindings = mapOf(1L to binding.copy(
            lastSyncDate = "2026-12-01", lastSyncTime = fixture.clock.millis() - 24 * 3_600_000,
        )))
        fixture.sync()(1, SCHEDULED).success()
        assertEquals(1, fixture.requests.size)
        assertEquals("2026-12-01", fixture.state.bindings.getValue(1).lastSyncDate)
        // 同一天内再次触发（无论 PAGE 还是 SCHEDULED）都不再请求。
        fixture.sync()(1, PAGE).success()
        fixture.sync()(1, SCHEDULED).success()
        assertEquals(1, fixture.requests.size)
        fixture.clock = Clock.offset(fixture.clock, java.time.Duration.ofHours(1))
        fixture.fetch = { request -> Result.Success(listOf(observation(request.code, request.to, 1.0))) }
        fixture.sync()(1, SCHEDULED).success()
        assertEquals(2, fixture.requests.size)
        assertEquals("2026-12-02", fixture.state.bindings.getValue(1).lastSyncDate)
        fixture.clock = Clock.offset(fixture.clock, java.time.Duration.ofHours(1))
        fixture.sync()(1, SCHEDULED).success()
        assertEquals(2, fixture.requests.size)
        // 手动触发不受每日限制。
        fixture.state = fixture.state.copy(bindings = fixture.state.bindings + (1L to
            fixture.state.bindings.getValue(1).copy(lastSyncDate = "2026-12-01")))
        fixture.sync()(1, MANUAL).success()
        assertEquals(3, fixture.requests.size)
    }

    @Test
    fun `opening principal comes from the balance at the start of the day, not the current balance`() = runTest {
        val binding = fixture.bind()(1, "000539", "fund").success()
        fixture.clock = Clock.fixed(Instant.parse("2026-12-04T12:00:00Z"), ZoneOffset.UTC)
        // 12-03 当天 00:00 的余额是 10_001；之后用户记了 11 元支出，当前余额 9_990。
        // 无可用快照时必须从当前余额倒推：9_990 − 已入账利息 0 − (−11) = 10_001。
        fixture.state = fixture.state.copy(
            bindings = mapOf(1L to binding.copy(lastSyncDate = "2026-12-02", lastSyncTime = 0)),
            assets = fixture.state.assets + (1L to fixture.state.assets.getValue(1).copy(balance = 9_990.0)),
            ledgerMovement = -11.0,
            interest = listOf(
                AssetInterest(assetId = 1, date = "2026-12-02", balance = 10_000.0,
                    tenThousandYield = 1.0, interest = 1.0, updateTime = 0),
            ),
        )
        fixture.fetch = { request -> Result.Success(listOf(observation(request.code, request.to, 1.0))) }
        fixture.sync()(1, MANUAL).success()
        // 12-03 的本金应是 10_001.0（12-02 收盘），而不是当前余额 9_990.0。
        val next = fixture.state.interest.single { it.date == "2026-12-03" }
        assertEquals(10_001.0, next.balance)
        assertEquals(1.0001, next.interest, 1e-9)
    }

    @Test
    fun `all fetch failures keep progress and a mixed outcome reports the failed account`() = runTest {
        fixture.bind()(1, "000539", "one").success()
        fixture.bind()(2, "000198", "two").success()
        val initial = fixture.state
        fixture.fetch = { Result.Failure(AppError.NETWORK) }
        assertEquals(Result.Failure(AppError.NETWORK), fixture.sync()(null, MANUAL))
        assertEquals(initial, fixture.state)
        fixture.fetch = { request ->
            if (request.code == "000539") Result.Failure(AppError.TIMEOUT)
            else Result.Success(listOf(observation(request.code, request.to, 1.0)))
        }
        val mixed = fixture.sync()(null, MANUAL).success()
        assertEquals(2L, mixed.results.single().assetId)
        assertEquals("TIMEOUT", mixed.warnings.single { it.assetId == 1L }.reason)
        assertEquals(initial.bindings[1], fixture.state.bindings[1])
    }

    @Test
    fun `cursor changes during fetch retry with the new range and the latest balance`() = runTest {
        val first = fixture.bind()(1, "000539", "fund").success()
        fixture.fetch = { request ->
            if (fixture.requests.size == 1) {
                val asset = fixture.state.assets.getValue(1).copy(balance = 20_000.0)
                fixture.state = fixture.state.copy(assets = fixture.state.assets + (1L to asset),
                    bindings = mapOf(1L to first.copy(lastSyncDate = "2026-12-01")))
            }
            Result.Success(listOf(observation(request.code, request.to, 1.0)))
        }
        fixture.sync()(1, MANUAL).success()
        assertEquals(listOf("2026-11-26", "2026-12-02"), fixture.requests.map { it.from })
        assertEquals(20_000.0, fixture.state.interest.single().balance)
        assertEquals(20_002.0, fixture.state.assets.getValue(1).balance)
    }

    @Test
    fun `response from the old fund is discarded when binding changes during fetch`() = runTest {
        fixture.bind()(1, "000539", "old").success()
        fixture.fetch = { request ->
            fixture.bind()(1, "000198", "new").success()
            Result.Success(listOf(observation(request.code, request.to, 5.0)))
        }
        assertEquals(0, fixture.sync()(1, MANUAL).success().results.single().syncedDays)
        assertEquals("000539", fixture.requests.single().code)
        assertEquals("000198", fixture.state.bindings.getValue(1).fundCode)
        assertTrue(fixture.state.interest.isEmpty())
    }

    @Test
    fun `storage failure rolls back entries balance and progress and permits an idempotent retry`() = runTest {
        fixture.bind()(1, "000539", "fund").success()
        fixture.fetch = { request -> Result.Success(listOf(observation(request.code, request.to, 1.0))) }
        val initial = fixture.state
        fixture.failSave = true
        assertEquals(Result.Failure(AppError.STORAGE), fixture.sync()(1, MANUAL))
        assertEquals(initial, fixture.state)
        fixture.failSave = false
        repeat(2) { fixture.sync()(1, MANUAL).success() }
        assertEquals(1, fixture.state.interest.size)
        assertEquals(10_001.0, fixture.state.assets.getValue(1).balance)
    }

    @Test
    fun `two successful concurrent fetches credit a single row`() = runTest {
        val binding = fixture.bind()(1, "000539", "fund").success()
        fixture.state = fixture.state.copy(bindings = mapOf(1L to binding.copy(lastSyncDate = "2026-12-01")))
        val bothFetching = CompletableDeferred<Unit>()
        fixture.fetch = { request ->
            if (fixture.requests.size == 2) bothFetching.complete(Unit)
            bothFetching.await()
            Result.Success(listOf(observation(request.code, request.to, 1.0)))
        }
        val useCase = fixture.sync()
        val syncs = List(2) { async { useCase(1, MANUAL).success().results.single().syncedDays } }
        assertEquals(listOf(0, 1), syncs.awaitAll().sorted())
        assertEquals(2, fixture.requests.size)
        assertEquals(1, fixture.state.interest.size)
        assertEquals(10_001.0, fixture.state.assets.getValue(1).balance)
    }

    @Test
    fun `multiple accounts same day aggregate into one fund income bill and backfill bill ids`() = runTest {
        fixture.bind()(1, "000539", "fund one").success()
        fixture.bind()(2, "000198", "fund two").success()
        fixture.fetch = { request -> Result.Success(listOf(observation(request.code, request.to, 1.0))) }

        val report = fixture.sync()(null, MANUAL).success()
        assertEquals(2, report.results.size)
        val dayEntries = fixture.state.interest.filter { it.date == "2026-12-02" }
        assertEquals(2, dayEntries.size)
        assertEquals(1, fixture.state.bills.size)
        val bill = fixture.state.bills.single()
        assertEquals(BillType.INCOME, bill.type)
        assertEquals(dayEntries.sumOf { it.interest }, bill.amount, 1e-9)
        assertEquals(1L, bill.parentCategoryId)
        assertEquals(1L, bill.childCategoryId)
        assertTrue(bill.remark?.startsWith("基金收益｜") == true)
        assertTrue(bill.remark?.contains("asset 1") == true)
        assertTrue(bill.remark?.contains("asset 2") == true)
        assertEquals(setOf(bill.id), dayEntries.map { it.billId }.toSet())
    }

    @Test
    fun `next day page sync automatically creates that day's aggregate fund income bill`() = runTest {
        fixture.bind()(1, "000539", "fund one").success()
        fixture.bind()(2, "000198", "fund two").success()
        fixture.fetch = { request -> Result.Success(listOf(observation(request.code, request.to, 1.0))) }
        fixture.sync()(null, MANUAL).success()
        assertEquals(1, fixture.state.bills.size)

        fixture.clock = Clock.fixed(Instant.parse("2026-12-04T12:00:00Z"), ZoneOffset.UTC)
        val report = fixture.sync()(null, PAGE).success()
        assertEquals(2, report.results.size)
        assertEquals(2, fixture.state.bills.size)
        val next = fixture.state.bills.first { it.id != fixture.state.bills.first().id }
        val dayEntries = fixture.state.interest.filter { it.date == "2026-12-03" }
        assertEquals(2, dayEntries.size)
        assertEquals(dayEntries.sumOf { it.interest }, next.amount, 1e-9)
        assertEquals(setOf(next.id), dayEntries.map { it.billId }.toSet())
    }

    private fun observation(code: String, date: String, amount: Double) = FundYield(code, date, amount, "test")
}
