package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.AssetInterestEntity

@Dao
internal interface AssetInterestDao {
    @Insert
    suspend fun insert(value: AssetInterestEntity): Long

    @Update
    suspend fun update(value: AssetInterestEntity): Int

    @Query("DELETE FROM asset_interest WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM asset_interest WHERE id = :id")
    suspend fun getById(id: Long): AssetInterestEntity?

    @Query("SELECT * FROM asset_interest WHERE assetId = :assetId AND date = :date")
    suspend fun getForDate(assetId: Long, date: String): AssetInterestEntity?

    @Query("SELECT * FROM asset_interest WHERE billId IS NULL ORDER BY date, assetId")
    suspend fun listUnbilled(): List<AssetInterestEntity>

    @Query("SELECT * FROM asset_interest WHERE date = :date ORDER BY assetId")
    suspend fun listOnDate(date: String): List<AssetInterestEntity>

    @Query("SELECT * FROM asset_interest WHERE billId IS NOT NULL ORDER BY billId, assetId")
    suspend fun listPosted(): List<AssetInterestEntity>

    /** Interest already posted on or after [date]; used to recover the balance at 00:00 of that day. */
    @Query("SELECT COALESCE(SUM(interest), 0) FROM asset_interest WHERE assetId = :assetId AND date >= :date")
    suspend fun sumInterestFrom(assetId: Long, date: String): Double

    @Query("""
        SELECT * FROM asset_interest WHERE assetId = :assetId AND date >= :startInclusive AND date < :endExclusive
        ORDER BY date
    """)
    suspend fun listInRange(assetId: Long, startInclusive: String, endExclusive: String): List<AssetInterestEntity>
}
