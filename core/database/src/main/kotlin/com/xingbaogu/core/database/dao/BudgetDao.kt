package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.BudgetEntity

internal data class BudgetUsage(@Embedded val budget: BudgetEntity, val used: Double)

@Dao
internal interface BudgetDao {
    @Insert
    suspend fun insert(budget: BudgetEntity): Long

    @Update
    suspend fun update(budget: BudgetEntity): Int

    @Query("DELETE FROM budget WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM budget WHERE id = :id")
    suspend fun getById(id: Long): BudgetEntity?

    @Query("SELECT * FROM budget WHERE bookId = :bookId AND month = :month ORDER BY type, categoryId, id")
    suspend fun listForMonth(bookId: Long, month: String): List<BudgetEntity>

    @Query("""
        SELECT COALESCE(SUM(amount - COALESCE(refundAmount, 0.0)), 0.0) FROM bill
        WHERE bookId = :bookId AND time >= :startInclusive AND time < :endExclusive
            AND type = 1 AND excludeFromBudget = 0
            AND (:parentCategoryId IS NULL OR parentCategoryId = :parentCategoryId)
    """)
    suspend fun spending(bookId: Long, startInclusive: Long, endExclusive: Long, parentCategoryId: Long? = null): Double

    @Query("""
        WITH spendingByParent AS (
            SELECT parentCategoryId, SUM(amount - COALESCE(refundAmount, 0.0)) AS used FROM bill
            WHERE bookId = :bookId AND time >= :startInclusive AND time < :endExclusive
                AND type = 1 AND excludeFromBudget = 0
            GROUP BY parentCategoryId
        ), total AS (
            SELECT COALESCE(SUM(used), 0.0) AS used FROM spendingByParent
        )
        SELECT b.*, CASE WHEN b.type = 1 THEN t.used ELSE COALESCE(s.used, 0.0) END AS used
        FROM budget AS b CROSS JOIN total AS t
        LEFT JOIN spendingByParent AS s ON s.parentCategoryId = b.categoryId
        WHERE b.bookId = :bookId AND b.month = :month
        ORDER BY b.type, b.categoryId, b.id
    """)
    suspend fun monthUsage(bookId: Long, month: String, startInclusive: Long, endExclusive: Long): List<BudgetUsage>
}
