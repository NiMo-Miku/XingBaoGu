package com.xingbaogu.core.database.repository

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.entity.DebtEntity
import com.xingbaogu.core.database.entity.DebtRepaymentEntity
import com.xingbaogu.core.model.Debt
import com.xingbaogu.core.model.DebtDetail
import com.xingbaogu.core.model.DebtKind
import com.xingbaogu.core.model.DebtRepayment
import com.xingbaogu.domain.repository.DebtRepository
import kotlinx.coroutines.flow.Flow

internal class RoomDebtRepository(private val db: XingbaoguDatabase) : DebtRepository {
    override fun observeDebts(bookId: Long): Flow<Result<List<DebtDetail>>> =
        db.observeRows("debt", "debt_repayment", "asset") {
            val assets = db.assetDao().list(bookId).associate { it.id to it.name }
            val repayments = db.debtDao().listAllRepayments().groupBy { it.debtId }
            db.debtDao().listDebts(bookId).map { row ->
                DebtDetail(
                    debt = row.toModel(),
                    repayments = repayments[row.id].orEmpty().map { it.toModel() },
                    assetName = assets[row.assetId] ?: "",
                )
            }
        }
}

internal fun DebtEntity.toModel() = Debt(
    id = id, bookId = bookId, kind = DebtKind.fromCode(kind), counterparty = counterparty, amount = amount,
    time = time, dueTime = dueTime, assetId = assetId, repaid = repaid, note = note, billId = billId, updateTime = updateTime,
)

internal fun Debt.toEntity(createTime: Long) = DebtEntity(
    id = id, bookId = bookId, kind = kind.code, counterparty = counterparty, amount = amount, time = time,
    dueTime = dueTime, assetId = assetId, repaid = repaid, note = note, billId = billId, createTime = createTime, updateTime = updateTime,
)

internal fun DebtRepaymentEntity.toModel() = DebtRepayment(
    id = id, debtId = debtId, amount = amount, time = time, assetId = assetId, billId = billId, note = note,
)

internal fun DebtRepayment.toEntity() = DebtRepaymentEntity(
    id = id, debtId = debtId, amount = amount, time = time, assetId = assetId, billId = billId, note = note,
)

