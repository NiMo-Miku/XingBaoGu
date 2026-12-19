package com.xingbaogu.core.database.repository

import androidx.room.withTransaction
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.entity.SubscriptionEntity
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.bill.TimeRange
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.prediction.SubscriptionCandidate
import com.xingbaogu.core.model.prediction.SubscriptionGuess
import com.xingbaogu.domain.repository.SubscriptionRepository

internal class RoomSubscriptionRepository(private val db: XingbaoguDatabase) : SubscriptionRepository {
    private val dao = db.subscriptionDao()

    override fun observeSubscriptions(includeIgnored: Boolean) = db.observeRows("subscription") {
        dao.list(includeIgnored).map { it.toModel() }
    }

    override suspend fun listCandidates() = referenceResult {
        dao.listCandidates(BillType.EXPENSE.code).map { row ->
            SubscriptionCandidate(
                type = LedgerDisplayType.EXPENSE, time = row.time, amount = row.amount,
                assetId = row.assetId, childCategoryId = row.childCategoryId,
                categoryName = row.categoryName, remark = row.remark,
            )
        }
    }

    override suspend fun listExpected(range: TimeRange) = referenceResult {
        require(range.startInclusive <= range.endExclusive)
        dao.listExpected(range.startInclusive, range.endExclusive).map { it.toModel() }
    }

    override suspend fun mergeScan(guesses: List<SubscriptionGuess>, scannedAt: Long) = referenceResult {
        db.withTransaction {
            val existing = dao.list(includeIgnored = true)
            val byKey = existing.groupBy { it.categoryId to it.amount }
            val retained = mutableSetOf<Long>()
            for (guess in guesses.distinctBy { it.categoryId to it.amount }) {
                val matches = byKey[guess.categoryId to guess.amount].orEmpty()
                val previous = matches.firstOrNull { it.ignored } ?: matches.firstOrNull()
                val row = guess.toRow(previous, scannedAt)
                if (previous == null) {
                    dao.insert(row)
                } else {
                    if (dao.update(row) != 1) throw ReferenceConflict()
                    retained += previous.id
                }
            }
            for (row in existing) {
                if (!row.ignored && row.id !in retained && dao.deleteById(row.id) != 1) {
                    throw ReferenceConflict()
                }
            }
        }
    }

    override suspend fun setIgnored(id: Long, ignored: Boolean, updatedAt: Long) = referenceResult {
        require(id > 0)
        if (dao.setIgnored(id, ignored, updatedAt) != 1) throw ReferenceConflict()
    }

    private fun SubscriptionGuess.toRow(previous: SubscriptionEntity?, scannedAt: Long) = SubscriptionEntity(
        id = previous?.id ?: 0L, name = name, amount = amount, cycleDays = cycleDays,
        assetId = assetId, categoryId = categoryId, lastBillTime = lastBillTime,
        nextExpectTime = nextExpectTime, confidence = confidence, ignored = previous?.ignored ?: false,
        updateTime = maxOf(previous?.updateTime ?: scannedAt, scannedAt),
    )
}
