package com.xingbaogu.domain.usecase.asset

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.asset.AssetHistory
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.asset.ManualYieldInput
import com.xingbaogu.domain.repository.LedgerWriteRepository
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerConflict
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeParseException

public class RecordManualYieldUseCase public constructor(
    private val ledger: LedgerWriteRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    public suspend operator fun invoke(input: ManualYieldInput): Result<AssetInterest> = dispatchers.ledgerCall {
        require(input.assetId > 0 && parseIncomeDate(input.date) < LocalDate.now(clock))
        require(InterestCalculator.validateYield(input.tenThousandYield))
        ledger.inTransaction {
            val asset = findAsset(input.assetId) ?: ledgerConflict()
            val previous = findInterest(asset.id, input.date)
            if (previous != null) {
                if (previous.tenThousandYield != input.tenThousandYield) ledgerConflict()
                return@inTransaction previous
            }
            val entry = postYield(asset.id, input.date, asset.balance, input.tenThousandYield, clock.millis())
            createFundIncomeBillsForUnbilled(clock)
            entry
        }
    }
}

internal fun parseIncomeDate(date: String): LocalDate {
    val parsed = try {
        LocalDate.parse(date)
    } catch (invalid: DateTimeParseException) {
        throw IllegalArgumentException("Invalid income date", invalid)
    }
    require(parsed.year in 1..9999 && parsed.toString() == date)
    return parsed
}

internal suspend fun LedgerWriteScope.postYield(
    assetId: Long,
    date: String,
    balance: Double,
    yield: Double,
    updatedAt: Long,
): AssetInterest {
    val interest = InterestCalculator.dailyInterest(balance, yield)
    val entry = AssetInterest(assetId = assetId, date = date, balance = balance, tenThousandYield = yield,
        interest = interest, updateTime = updatedAt)
    val id = insertInterest(entry)
    adjustBalance(assetId, interest, updatedAt)
    upsertBalanceSnapshot(AssetHistory(assetId = assetId, date = date, balance = balance + interest, updateTime = updatedAt))
    return entry.copy(id = id)
}
