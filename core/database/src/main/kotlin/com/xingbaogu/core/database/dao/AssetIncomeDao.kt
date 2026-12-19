package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.AssetIncomeEntity

@Dao
internal interface AssetIncomeDao {
    @Insert
    suspend fun insert(value: AssetIncomeEntity): Long

    @Update
    suspend fun update(value: AssetIncomeEntity): Int

    @Query("DELETE FROM asset_income WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM asset_income WHERE id = :id")
    suspend fun getById(id: Long): AssetIncomeEntity?

    @Query("SELECT * FROM asset_income WHERE assetId = :assetId")
    suspend fun getForAsset(assetId: Long): AssetIncomeEntity?

    @Query("SELECT * FROM asset_income WHERE autoSync = 1 ORDER BY assetId")
    suspend fun listAutoSync(): List<AssetIncomeEntity>
}
