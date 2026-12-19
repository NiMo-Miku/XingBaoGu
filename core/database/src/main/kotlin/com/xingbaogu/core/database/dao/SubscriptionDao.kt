package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.SubscriptionEntity

@Dao
internal interface SubscriptionDao {
    @Query("""
        SELECT b.time, b.amount, b.assetId, b.childCategoryId, c.name AS categoryName, b.remark
        FROM bill AS b JOIN child_category AS c ON c.id = b.childCategoryId
        WHERE b.type = :expenseType AND b.amount > 0
        ORDER BY b.id
    """)
    suspend fun listCandidates(expenseType: Int): List<SubscriptionCandidateRow>

    @Insert
    suspend fun insert(value: SubscriptionEntity): Long

    @Update
    suspend fun update(value: SubscriptionEntity): Int

    @Query("DELETE FROM subscription WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM subscription WHERE id = :id")
    suspend fun getById(id: Long): SubscriptionEntity?

    @Query("SELECT * FROM subscription WHERE (:includeIgnored OR ignored = 0) ORDER BY nextExpectTime, id")
    suspend fun list(includeIgnored: Boolean = false): List<SubscriptionEntity>

    @Query("SELECT * FROM subscription WHERE ignored = 0 AND nextExpectTime >= :startInclusive AND nextExpectTime < :endExclusive ORDER BY nextExpectTime, id")
    suspend fun listExpected(startInclusive: Long, endExclusive: Long): List<SubscriptionEntity>

    @Query("UPDATE subscription SET ignored = :ignored, updateTime = :updatedAt WHERE id = :id")
    suspend fun setIgnored(id: Long, ignored: Boolean, updatedAt: Long): Int
}

internal data class SubscriptionCandidateRow(
    val time: Long,
    val amount: Double,
    val assetId: Long,
    val childCategoryId: Long,
    val categoryName: String,
    val remark: String?,
)
