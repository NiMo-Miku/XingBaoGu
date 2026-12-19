package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.xingbaogu.core.database.entity.StatisticsSettingEntity
import kotlinx.coroutines.flow.Flow

@Dao
internal abstract class StatisticsSettingDao {
    @Query("SELECT * FROM statistics_setting WHERE id = 1")
    abstract suspend fun get(): StatisticsSettingEntity?

    @Query("SELECT * FROM statistics_setting WHERE id = 1")
    abstract fun observe(): Flow<StatisticsSettingEntity?>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertRow(value: StatisticsSettingEntity): Long

    @Upsert
    protected abstract suspend fun upsertRow(value: StatisticsSettingEntity)

    suspend fun insertIfMissing(value: StatisticsSettingEntity): Long = insertRow(value.copy(id = 1L))

    suspend fun save(value: StatisticsSettingEntity) = upsertRow(value.copy(id = 1L))
}
