package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.FundInfo
import com.xingbaogu.core.model.asset.FundYield
import com.xingbaogu.core.model.asset.Quote
import com.xingbaogu.domain.repository.MarketRepository
import com.xingbaogu.domain.usecase.bill.success
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class ManageIncomeBindingSearchTest {
    private val fixture = AssetIncomeFixture()
    private var requests = 0
    private var searchResults = emptyList<FundInfo>()
    private var fund = FundInfo("654321", "中银混合", false, "ONLINE")
    private val market = object : MarketRepository {
        override suspend fun searchFunds(query: String): Result<List<FundInfo>> { requests++; return Result.Success(searchResults) }
        override suspend fun getFundInfo(code: String): Result<FundInfo> { requests++; return Result.Success(fund) }
        override suspend fun getFundYields(code: String, from: String?, to: String): Result<List<FundYield>> = error("Unexpected yield request")
        override suspend fun getQuote(symbol: String): Result<Quote> = error("Unexpected quote")
        override suspend fun getCachedQuote(symbol: String): Result<Quote?> = error("Unexpected quote")
    }
    private fun useCase() = ManageIncomeBindingUseCase(fixture, clock = fixture.clock, market = market, config = fixture.config)

    @Test fun `offline search does not call network and typed binding stays usable`() = runTest {
        fixture.settings = fixture.settings.copy(enableNetwork = false)
        assertEquals(Result.Failure(AppError.NETWORK_DISABLED), useCase().searchFunds("余额宝"))
        assertEquals("000198", useCase().resolveFund("000198", "").success().fundCode)
        assertEquals("自选基金", useCase().resolveFund("123456", "自选基金").success().fundName)
        assertEquals(0, requests)
    }

    @Test fun `online name search merges common funds and excludes unsupported types`() = runTest {
        searchResults = listOf(
            FundInfo("000539", "中银活期宝货币A", true, "ONLINE"),
            FundInfo("123456", "中银货币B", true, "ONLINE"),
            FundInfo("654321", "中银混合", false, "ONLINE"),
        )
        assertEquals(listOf("000539", "123456"), useCase().searchFunds("中银").success().map { it.fundCode })
        assertEquals(Result.Failure(AppError.UNSUPPORTED_FORMAT), useCase().resolveFund("654321", ""))
    }

    @Test fun `switch changes only latest account flag and keeps binding schedule consistent`() = runTest {
        val binding = fixture.bind()(1, "000539", "基金").success()
        val original = fixture.state.assets.getValue(1).copy(name = "最近保存的名字", balance = 123.45, remark = "保留备注")
        fixture.state = fixture.state.copy(assets = fixture.state.assets + (1L to original))
        val disabled = useCase().setEnabled(1, false).success()
        assertEquals(original.copy(isInterestBearing = false, updateTime = disabled.updateTime), disabled)
        assertFalse(fixture.state.bindings.getValue(1).autoSync)
        assertEquals(binding.fundCode, fixture.state.bindings.getValue(1).fundCode)
        assertTrue(useCase().setEnabled(1, true).success().isInterestBearing)
        assertTrue(fixture.state.bindings.getValue(1).autoSync)
        assertEquals(Result.Failure(AppError.CONFLICT), useCase().setEnabled(999, true))
    }
}
