package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.FundYield
import com.xingbaogu.core.model.asset.ManualYieldInput
import com.xingbaogu.core.model.asset.SyncTrigger
import com.xingbaogu.domain.usecase.bill.success
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal class IncomePostingDateTest {
    private val fixture = AssetIncomeFixture()
    private val shanghai = ZoneId.of("Asia/Shanghai")

    @Test
    fun `December 18 sync retains December 17 source date and posts at December 18 midnight in clock zone`() = runTest {
        fixture.clock = Clock.fixed(Instant.parse("2026-12-18T04:00:00Z"), shanghai)
        val binding = fixture.bind()(1, "000539", "fund").success()
        fixture.state = fixture.state.copy(bindings = mapOf(1L to binding.copy(lastSyncDate = "2026-12-16")))
        fixture.fetch = { r -> Result.Success(listOf(FundYield(r.code, r.to, 1.0, "test"))) }
        fixture.sync()(1, SyncTrigger.SCHEDULED).success()
        assertEquals("2026-12-17", fixture.state.interest.single().date)
        assertEquals(Instant.parse("2026-12-17T16:00:00Z").toEpochMilli(), fixture.state.bills.single().time)
        val before = fixture.state
        fixture.sync()(1, SyncTrigger.MANUAL).success()
        assertEquals(before, fixture.state)
    }

    @Test
    fun `manual backfill posts next midnight without changing earlier bills`() = runTest {
        fixture.clock = Clock.fixed(Instant.parse("2026-12-18T04:00:00Z"), shanghai)
        fixture.manual()(ManualYieldInput(1, "2026-12-17", 1.0)).success()
        val old = fixture.state.bills.single()
        assertEquals(Instant.parse("2026-12-17T16:00:00Z").toEpochMilli(), old.time)
        fixture.manual()(ManualYieldInput(1, "2026-12-16", 1.0)).success()
        assertEquals(old, fixture.state.bills.first())
        assertEquals(Instant.parse("2026-12-16T16:00:00Z").toEpochMilli(), fixture.state.bills.last().time)
    }

    @Test
    fun `missing day stays retryable and later posted day is not credited twice`() = runTest {
        val binding = fixture.bind()(1, "000539", "fund").success()
        fixture.state = fixture.state.copy(bindings = mapOf(1L to binding.copy(lastSyncDate = "2026-11-30")))
        fixture.fetch = { r -> Result.Success(listOf(FundYield(r.code, "2026-12-02", 1.0, "test"))) }
        fixture.sync()(1, SyncTrigger.SCHEDULED).success()
        assertEquals("2026-11-30", fixture.state.bindings.getValue(1).lastSyncDate)
        val laterInterest = fixture.state.interest.single()
        fixture.clock = Clock.offset(fixture.clock, java.time.Duration.ofHours(1))
        fixture.fetch = { r -> Result.Success(listOf("2026-12-01", "2026-12-02").map {
            FundYield(r.code, it, 1.0, "test")
        }) }
        fixture.sync()(1, SyncTrigger.SCHEDULED).success()
        assertEquals("2026-12-02", fixture.state.bindings.getValue(1).lastSyncDate)
        assertEquals(2, fixture.state.interest.size)
        assertEquals(laterInterest, fixture.state.interest.single { it.date == "2026-12-02" })
        assertEquals(10_002.0, fixture.state.assets.getValue(1).balance)
        val completed = fixture.state
        fixture.sync()(1, SyncTrigger.MANUAL).success()
        assertEquals(completed, fixture.state)
    }

    @Test
    fun `first sync with no yields fixes initial window and retries the first missing date`() = runTest {
        fixture.bind()(1, "000539", "fund").success()
        fixture.sync()(1, SyncTrigger.SCHEDULED).success()
        assertEquals("2026-11-25", fixture.state.bindings.getValue(1).lastSyncDate)
        assertTrue(fixture.state.interest.isEmpty())
        fixture.clock = Clock.offset(fixture.clock, java.time.Duration.ofHours(1))
        fixture.fetch = { r -> Result.Success(listOf(FundYield(r.code, r.from, 1.0, "test"))) }
        fixture.sync()(1, SyncTrigger.SCHEDULED).success()
        assertEquals(listOf("2026-11-26", "2026-11-26"), fixture.requests.map { it.from })
        assertEquals("2026-11-26", fixture.state.bindings.getValue(1).lastSyncDate)
        assertEquals("2026-11-26", fixture.state.interest.single().date)
    }

    @Test
    fun `separate account refreshes append to a single unmodified new-rule bill`() = runTest {
        for (id in 1L..2L) {
            val binding = fixture.bind()(id, "000539", "fund").success()
            fixture.state = fixture.state.copy(bindings = fixture.state.bindings +
                (id to binding.copy(lastSyncDate = "2026-12-01")))
        }
        fixture.fetch = { r -> Result.Success(listOf(FundYield(r.code, r.to, 1.0, "test"))) }
        fixture.sync()(1, SyncTrigger.MANUAL).success()
        val firstId = fixture.state.bills.single().id
        fixture.sync()(2, SyncTrigger.MANUAL).success()
        assertEquals(1, fixture.state.bills.size)
        assertEquals(2.0, fixture.state.bills.single().amount)
        assertEquals(firstId, fixture.state.bills.single().id)
        assertEquals(setOf(firstId), fixture.state.interest.map { it.billId }.toSet())
        fixture.sync()(null, SyncTrigger.MANUAL).success()
        assertEquals(1, fixture.state.bills.size)
    }

    @Test
    fun `historical dates and user-edited aggregate bills are not rewritten`() = runTest {
        fixture.manual()(ManualYieldInput(1, "2026-12-02", 1.0)).success()
        val original = fixture.state.bills.single()
        val historical = original.copy(time = LocalDate.parse("2026-12-02").atStartOfDay(shanghai).toInstant().toEpochMilli())
        fixture.state = fixture.state.copy(bills = listOf(historical))
        fixture.manual()(ManualYieldInput(2, "2026-12-02", 1.0)).success()
        assertEquals(historical, fixture.state.bills.first())
        assertEquals(2, fixture.state.bills.size)
        val edited = fixture.state.bills.last().copy(remark = "用户备注")
        fixture.state = fixture.state.copy(bills = listOf(historical, edited))
        fixture.manual()(ManualYieldInput(3, "2026-12-02", 1.0)).success()
        assertEquals(3, fixture.state.bills.size)
        assertEquals(edited, fixture.state.bills[1])
        assertTrue(fixture.state.interest.all { it.billId != null })
    }

    @Test
    fun `legacy December 17 bill moves to December 18 midnight offline without changing earnings`() = runTest {
        fixture.clock = Clock.fixed(Instant.parse("2026-12-18T04:00:00Z"), shanghai)
        fixture.manual()(ManualYieldInput(1, "2026-12-17", 1.0)).success()
        val generated = fixture.state.bills.single()
        val legacy = generated.copy(time = LocalDate.parse("2026-12-17").atStartOfDay(shanghai).toInstant().toEpochMilli())
        fixture.state = fixture.state.copy(bills = listOf(legacy))
        val before = fixture.state
        fixture.settings = fixture.settings.copy(enableNetwork = false)
        fixture.sync()(null, SyncTrigger.SCHEDULED)
        assertEquals(generated.time, fixture.state.bills.single().time)
        assertEquals(before.assets, fixture.state.assets)
        assertEquals(before.interest, fixture.state.interest)
        assertEquals(legacy.id, fixture.state.bills.single().id)
        assertTrue(fixture.requests.isEmpty())
        val repaired = fixture.state
        fixture.sync()(null, SyncTrigger.MANUAL)
        assertEquals(repaired, fixture.state)
    }

    @Test
    fun `legacy repair leaves edited and unverifiable bills unchanged`() = runTest {
        fixture.manual()(ManualYieldInput(1, "2026-12-02", 1.0)).success()
        val generated = fixture.state.bills.single()
        val oldTime = LocalDate.parse("2026-12-02").atStartOfDay(fixture.clock.zone).toInstant().toEpochMilli()
        for (edited in listOf(
            generated.copy(time = oldTime, updateTime = generated.createTime + 1),
            generated.copy(time = oldTime, remark = "用户备注"),
            generated.copy(time = oldTime, amount = generated.amount + 1),
            generated.copy(time = oldTime + 1),
        )) {
            fixture.state = fixture.state.copy(bills = listOf(edited))
            fixture.inTransaction { repairLegacyFundIncomeBillDates(fixture.clock) }
            assertEquals(edited, fixture.state.bills.single())
        }
        fixture.state = fixture.state.copy(bills = listOf(generated.copy(time = oldTime)), interest = emptyList())
        val orphaned = fixture.state
        fixture.inTransaction { repairLegacyFundIncomeBillDates(fixture.clock) }
        assertEquals(orphaned, fixture.state)
    }
}
