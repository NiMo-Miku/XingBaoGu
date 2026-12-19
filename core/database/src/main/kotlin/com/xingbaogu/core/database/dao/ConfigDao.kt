package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.xingbaogu.core.database.entity.ConfigEntity
import kotlinx.coroutines.flow.Flow

@Dao
internal abstract class ConfigDao {
    @Query("SELECT * FROM config WHERE id = 1")
    abstract suspend fun get(): ConfigEntity?

    @Query("SELECT * FROM config WHERE id = 1")
    abstract fun observe(): Flow<ConfigEntity?>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertRow(value: ConfigEntity): Long

    @Upsert
    protected abstract suspend fun upsertRow(value: ConfigEntity)

    suspend fun insertIfMissing(value: ConfigEntity): Long = insertRow(value.copy(id = 1L, webDavPass = null))

    suspend fun save(value: ConfigEntity) = upsertRow(value.copy(id = 1L, webDavPass = null))
}
