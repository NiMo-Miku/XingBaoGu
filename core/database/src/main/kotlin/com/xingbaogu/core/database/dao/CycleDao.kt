package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.CycleEntity

@Dao
internal interface CycleDao {
    @Insert
    suspend fun insert(value: CycleEntity): Long

    @Update
    suspend fun update(value: CycleEntity): Int

    @Query("DELETE FROM cycle WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM cycle WHERE id = :id")
    suspend fun getById(id: Long): CycleEntity?

    @Query("SELECT * FROM cycle WHERE bookId = :bookId ORDER BY nextTime, id")
    suspend fun list(bookId: Long): List<CycleEntity>

    @Query("SELECT * FROM cycle WHERE enabled = 1 AND nextTime <= :throughTime ORDER BY nextTime, id")
    suspend fun listDue(throughTime: Long): List<CycleEntity>

    /** Call in the same transaction as the ledger write and only commit when one row advances. */
    @Query("""
        UPDATE cycle SET nextTime = :nextTime, updateTime = :updatedAt
        WHERE id = :id AND enabled = 1 AND nextTime = :expectedTime AND :nextTime > :expectedTime
    """)
    suspend fun advance(id: Long, expectedTime: Long, nextTime: Long, updatedAt: Long): Int
}
