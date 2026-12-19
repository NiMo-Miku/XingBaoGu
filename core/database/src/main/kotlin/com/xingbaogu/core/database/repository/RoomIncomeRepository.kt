package com.xingbaogu.core.database.repository

import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.domain.repository.IncomeRepository

internal class RoomIncomeRepository(private val db: XingbaoguDatabase) : IncomeRepository {
    private val bindings = db.assetIncomeDao()
    private val interest = db.assetInterestDao()
    private val history = db.assetHistoryDao()

    override suspend fun getBinding(assetId: Long) = referenceResult { bindings.getForAsset(assetId)?.toModel() }

    override suspend fun listAutoSyncBindings() = referenceResult { bindings.listAutoSync().map { it.toModel() } }

    override fun observeBinding(assetId: Long) = db.observeRows("asset_income") {
        bindings.getForAsset(assetId)?.toModel()
    }

    override fun observeInterest(assetId: Long, startInclusive: String, endExclusive: String) =
        db.observeRows("asset_interest") { interest.listInRange(assetId, startInclusive, endExclusive).map { it.toModel() } }

    override fun observeBalanceHistory(assetId: Long, startInclusive: String, endExclusive: String) =
        db.observeRows("asset_history") { history.listInRange(assetId, startInclusive, endExclusive).map { it.toModel() } }
}
