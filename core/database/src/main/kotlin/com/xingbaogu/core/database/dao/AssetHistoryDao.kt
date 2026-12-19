package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.AssetHistoryEntity

@Dao
internal interface AssetHistoryDao {
    @Insert
    suspend fun insert(value: AssetHistoryEntity): Long

    @Update
    suspend fun update(value: AssetHistoryEntity): Int

    @Query("DELETE FROM asset_history WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM asset_history WHERE id = :id")
    suspend fun getById(id: Long): AssetHistoryEntity?

    @Query("SELECT * FROM asset_history WHERE assetId = :assetId AND date = :date")
    suspend fun getForDate(assetId: Long, date: String): AssetHistoryEntity?

    @Query("""
        SELECT * FROM asset_history WHERE assetId = :assetId AND date >= :startInclusive AND date < :endExclusive
        ORDER BY date
    """)
    suspend fun listInRange(assetId: Long, startInclusive: String, endExclusive: String): List<AssetHistoryEntity>

    @Query("SELECT * FROM asset_history WHERE assetId = :assetId AND date <= :date ORDER BY date DESC LIMIT 1")
    suspend fun latestOnOrBefore(assetId: Long, date: String): AssetHistoryEntity?

}
