@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.xingbaogu.ui.vm

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.bill.LedgerPage
import com.xingbaogu.core.model.enums.AssetType
import com.xingbaogu.domain.repository.*
import com.xingbaogu.domain.usecase.asset.*
import com.xingbaogu.domain.usecase.bill.GetBillsUseCase
import com.xingbaogu.domain.usecase.bill.SaveBillUseCase
import com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase
import java.lang.reflect.Proxy
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class AccountDetailIncomeTest {
    @Test fun `binding refreshes a previously disabled account immediately despite sync failure and ignores duplicate taps`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fixture = Fixture(AppDispatchers(io = dispatcher, default = dispatcher))
            val vm = fixture.vm()
            vm.load(fixture.asset)
            runCurrent()
            var closes = 0
            vm.bindFund("000539", "", onDone = { closes++ })
            vm.bindFund("000198", "", onDone = { closes++ })
            assertTrue(vm.state.value.working)
            advanceUntilIdle()
            assertEquals("000539", vm.state.value.fundCode)
            assertEquals("中银活期宝货币A", vm.state.value.fundName)
            assertEquals(1, closes)
            assertEquals(1, fixture.bindingWrites)
            assertFalse(vm.state.value.working)
            assertTrue(vm.messages.value.orEmpty().contains("基金已绑定"))
            assertFalse(vm.state.value.asset!!.isInterestBearing)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun `loading a disabled saved account still observes its current binding`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fixture = Fixture(AppDispatchers(io = dispatcher, default = dispatcher))
            fixture.binding = AssetIncome(1, 1, "000198", "天弘余额宝货币", null, 0, updateTime = 1)
            val vm = fixture.vm()
            vm.load(fixture.asset)
            advanceUntilIdle()
            assertEquals("000198", vm.state.value.fundCode)
            assertEquals("天弘余额宝货币", vm.state.value.fundName)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun `newer same-account snapshot refreshes ledger while stale snapshots are ignored`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fixture = Fixture(AppDispatchers(io = dispatcher, default = dispatcher))
            val vm = fixture.vm()
            vm.load(fixture.asset)
            advanceUntilIdle()
            assertEquals(1, fixture.billReads)
            val updated = fixture.asset.copy(balance = 120.0, updateTime = 2)
            vm.load(updated)
            advanceUntilIdle()
            assertEquals(2, fixture.billReads)
            vm.load(fixture.asset)
            advanceUntilIdle()
            assertEquals(2, fixture.billReads)
            assertEquals(updated, vm.state.value.asset)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun `yesterday existing yield conflict is not reported as a future date`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fixture = Fixture(AppDispatchers(io = dispatcher, default = dispatcher))
            val yesterday = LocalDate.now().minusDays(1).toString()
            fixture.previousInterest = AssetInterest(assetId = 1, date = yesterday, balance = 100.0,
                tenThousandYield = 1.0, interest = 0.01, updateTime = 1)
            val vm = fixture.vm()
            vm.load(fixture.asset)
            advanceUntilIdle()
            vm.recordManual(yesterday, 2.0)
            advanceUntilIdle()
            assertTrue(vm.messages.value.orEmpty().contains("已有不同的收益记录"))
            assertFalse(vm.messages.value.orEmpty().contains("早于今天"))
            vm.recordManual(LocalDate.now().toString(), 2.0)
            assertTrue(vm.messages.value.orEmpty().contains("早于今天"))
            assertEquals(100.0, vm.state.value.asset!!.balance)
        } finally { Dispatchers.resetMain() }
    }

    /** Strict interface fakes keep this test independent of Android and runtime bytecode agents. */
    private class Fixture(private val dispatchers: AppDispatchers) {
        val asset = Asset(1, 1, "账户", AssetType.FUND_ACCOUNT, 100.0, createTime = 1, updateTime = 1)
        var binding: AssetIncome? = null
        var bindingWrites = 0
        var billReads = 0
        var previousInterest: AssetInterest? = null
        private val scope = fake<LedgerWriteScope> { method, args -> when (method) {
            "findAsset" -> asset
            "findIncomeBinding" -> binding
            "findInterest" -> previousInterest
            "saveIncomeBinding" -> { bindingWrites++; binding = (args[0] as AssetIncome).copy(id = 1); 1L }
            else -> error("Unexpected ledger operation: $method")
        } }
        private val ledger = object : LedgerWriteRepository {
            override suspend fun <T> inTransaction(block: suspend LedgerWriteScope.() -> T): T = block(scope)
        }
        private val income = fake<IncomeRepository> { method, _ -> when (method) {
            "observeBinding" -> flowOf(Result.Success(binding))
            "observeBalanceHistory", "observeInterest" -> flowOf(Result.Success(emptyList<Nothing>()))
            else -> error("Unexpected income operation: $method")
        } }
        private val config = fake<ConfigRepository> { method, _ -> when (method) {
            "get" -> Result.Success(Config(firstLaunchTime = 0, updateTime = 0))
            else -> error("Unexpected config operation: $method")
        } }
        fun vm(): AccountDetailViewModel {
            val reference = ManageReferenceDataUseCase(unused(), unused(), unused(), fake<AssetRepository> { method, _ ->
                check(method == "observeAssets"); flowOf(Result.Success(listOf(asset)))
            }, dispatchers)
            val bills = fake<BillRepository> { method, _ -> check(method == "getPage"); billReads++; Result.Success(LedgerPage(emptyList())) }
            return AccountDetailViewModel(reference, ObserveAssetIncomeUseCase(income, dispatchers),
                RecordManualYieldUseCase(ledger, dispatchers), ManageIncomeBindingUseCase(ledger, dispatchers),
                SyncFundIncomeUseCase(income, ledger, unused(), config, dispatchers),
                com.xingbaogu.domain.usecase.asset.MigrateAccountBillsUseCase(ledger),
                GetBillsUseCase(bills, dispatchers), SaveBillUseCase(ledger, config, dispatchers))
        }
    }

    private companion object {
        inline fun <reified T> unused(): T = fake { method, _ -> error("Unexpected ${T::class.java.simpleName}.$method") }
        inline fun <reified T> fake(crossinline call: (String, Array<out Any?>) -> Any?): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
                call(method.name, args ?: emptyArray())
            } as T
    }
}
