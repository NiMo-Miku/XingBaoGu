package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.DebtEntity
import com.xingbaogu.core.database.entity.DebtRepaymentEntity

@Dao
internal interface DebtDao {
    @Insert
    suspend fun insertDebt(debt: DebtEntity): Long

    @Update
    suspend fun updateDebt(debt: DebtEntity): Int

    @Query("DELETE FROM debt WHERE id = :id")
    suspend fun deleteDebt(id: Long): Int

    @Query("SELECT * FROM debt WHERE id = :id")
    suspend fun getDebt(id: Long): DebtEntity?

    @Query("SELECT * FROM debt WHERE bookId = :bookId ORDER BY time DESC, id DESC")
    suspend fun listDebts(bookId: Long): List<DebtEntity>

    @Query("""
        SELECT EXISTS(SELECT 1 FROM debt WHERE billId IN (:billIds))
            OR EXISTS(SELECT 1 FROM debt_repayment WHERE billId IN (:billIds))
    """)
    suspend fun isBillLinked(billIds: List<Long>): Boolean

    @Insert
    suspend fun insertRepayment(repayment: DebtRepaymentEntity): Long

    @Query("DELETE FROM debt_repayment WHERE debtId = :debtId")
    suspend fun deleteRepayments(debtId: Long): Int

    @Query("SELECT * FROM debt_repayment WHERE debtId = :debtId ORDER BY time, id")
    suspend fun listRepayments(debtId: Long): List<DebtRepaymentEntity>

    @Query("SELECT * FROM debt_repayment")
    suspend fun listAllRepayments(): List<DebtRepaymentEntity>

}
