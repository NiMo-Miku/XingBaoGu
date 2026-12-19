package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.FundInfo
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.MarketRepository
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.requireValue
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict
import java.time.Clock
import java.time.LocalDate

public class ManageIncomeBindingUseCase public constructor(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val clock: Clock = Clock.systemDefaultZone(),
    private val market: MarketRepository? = null,
    private val config: ConfigRepository? = null,
) {
    public suspend operator fun invoke(
        assetId: Long,
        fundCode: String,
        fundName: String,
        autoSync: Boolean = true,
    ): Result<AssetIncome> = dispatchers.ledgerCall {
        val code = fundCode.trim()
        val name = fundName.trim().ifEmpty { code }
        require(assetId > 0 && FUND_CODE.matches(code))
        ledger.inTransaction {
            if (findAsset(assetId) == null) ledgerConflict()
            val previous = findIncomeBinding(assetId)
            if (previous != null && previous.fundCode == code &&
                previous.fundName == name && previous.autoSync == autoSync
            ) return@inTransaction previous

            val updatedAt = previous?.let { maxOf(clock.millis(), Math.incrementExact(it.updateTime)) } ?: clock.millis()
            val updated = if (previous?.fundCode == code) {
                previous.copy(fundName = name, autoSync = autoSync, updateTime = updatedAt)
            } else {
                val baseline = previous?.let {
                    clearIncomeHistory(assetId)
                    // Posted earnings remain in the account. The new fund begins earning today.
                    LocalDate.now(clock).minusDays(1).toString()
                }
                AssetIncome(previous?.id ?: 0L, assetId, code, name, baseline, 0L, autoSync, updateTime = updatedAt)
            }
            updated.copy(id = saveIncomeBinding(updated))
        }
    }

    public fun searchCommonFunds(query: String = ""): List<FundInfo> {
        val term = query.trim()
        return COMMON_FUNDS.filter { it.fundCode.contains(term) || it.fundName.contains(term, ignoreCase = true) }
    }

    public suspend fun searchFunds(query: String): Result<List<FundInfo>> = dispatchers.ledgerCall {
        val term = query.trim()
        require(term.length <= 80)
        if (term.isEmpty()) return@ledgerCall searchCommonFunds()
        val settings = config?.get()?.requireValue()
        if (market == null || settings?.marketAllowed != true) throw LedgerFailure(AppError.NETWORK_DISABLED)
        (searchCommonFunds(term) + market.searchFunds(term).requireValue().filter { it.isMoneyMarket })
            .distinctBy { it.fundCode }.take(30)
    }

    /** Typed codes remain usable offline; an online lookup must reject non-money funds. */
    public suspend fun resolveFund(code: String, name: String): Result<FundInfo> = dispatchers.ledgerCall {
        val key = code.trim()
        require(FUND_CODE.matches(key))
        val settings = config?.get()?.requireValue()
        val info = if (market != null && settings?.marketAllowed == true) market.getFundInfo(key).requireValue()
        else searchCommonFunds(key).firstOrNull { it.fundCode == key }
            ?: FundInfo(key, name.trim().ifEmpty { key }, true, "MANUAL")
        if (!info.isMoneyMarket) throw LedgerFailure(AppError.UNSUPPORTED_FORMAT)
        info
    }

    /** Update only the persisted switch and binding flag in the same transaction. */
    public suspend fun setEnabled(assetId: Long, enabled: Boolean): Result<Asset> = dispatchers.ledgerCall {
        require(assetId > 0)
        ledger.inTransaction {
            val asset = findAsset(assetId) ?: ledgerConflict()
            val updatedAt = maxOf(clock.millis(), Math.incrementExact(asset.updateTime))
            setAssetInterestBearing(assetId, enabled, updatedAt)
            findIncomeBinding(assetId)?.let { binding ->
                if (binding.autoSync != enabled) saveIncomeBinding(binding.copy(
                    autoSync = enabled, updateTime = maxOf(updatedAt, Math.incrementExact(binding.updateTime)),
                ))
            }
            asset.copy(isInterestBearing = enabled, updateTime = updatedAt)
        }
    }

    private companion object {
        val FUND_CODE = Regex("[0-9]{6}")
        val COMMON_FUNDS = listOf(
            "000198" to "天弘余额宝货币",
            "000539" to "中银活期宝货币A",
            "000359" to "易方达易理财",
            "000719" to "南方现金通E",
            "000397" to "汇添富全额宝",
            "000343" to "华夏财富宝",
        ).map { (code, name) -> FundInfo(code, name, isMoneyMarket = true, source = "BUILT_IN") }
    }
}
