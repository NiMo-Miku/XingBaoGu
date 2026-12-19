package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.AssetEntity

@Dao
internal interface AssetDao {
    @Insert
    suspend fun insert(asset: AssetEntity): Long

    @Update
    suspend fun update(asset: AssetEntity): Int

    @Query("DELETE FROM asset WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM asset WHERE id = :id")
    suspend fun getById(id: Long): AssetEntity?

    @Query("SELECT * FROM asset WHERE bookId = :bookId AND (:includeHidden OR hide = 0) ORDER BY positionWeight, id")
    suspend fun list(bookId: Long, includeHidden: Boolean = false): List<AssetEntity>

    @Query("UPDATE asset SET balance = balance + :delta, updateTime = :updatedAt WHERE id = :id")
    suspend fun adjustBalance(id: Long, delta: Double, updatedAt: Long): Int
    @Query("UPDATE asset SET isInterestBearing = :enabled, updateTime = :updatedAt WHERE id = :id")
    suspend fun setInterestBearing(id: Long, enabled: Boolean, updatedAt: Long): Int
    @Query("""
        SELECT EXISTS(SELECT 1 FROM bill WHERE assetId = :id)
            OR EXISTS(SELECT 1 FROM transfer WHERE fromAssetId = :id)
            OR EXISTS(SELECT 1 FROM transfer WHERE toAssetId = :id)
            OR EXISTS(SELECT 1 FROM cycle WHERE assetId = :id)
            OR EXISTS(SELECT 1 FROM asset_income WHERE assetId = :id)
            OR EXISTS(SELECT 1 FROM asset_interest WHERE assetId = :id)
            OR EXISTS(SELECT 1 FROM asset_history WHERE assetId = :id)
            OR EXISTS(SELECT 1 FROM subscription WHERE assetId = :id)
    """)
    suspend fun hasReferences(id: Long): Boolean

    @Query("DELETE FROM asset_interest WHERE assetId = :assetId")
    suspend fun clearInterestRows(assetId: Long)

    @Query("DELETE FROM asset_history WHERE assetId = :assetId")
    suspend fun clearHistoryRows(assetId: Long)

}
