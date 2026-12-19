package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.ThemeEntity

@Dao
internal interface ThemeDao {
    @Insert
    suspend fun insert(value: ThemeEntity): Long

    @Update
    suspend fun update(value: ThemeEntity): Int

    @Query("DELETE FROM theme WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM theme WHERE id = :id")
    suspend fun getById(id: Long): ThemeEntity?

    @Query("SELECT * FROM theme ORDER BY isBuiltIn DESC, id")
    suspend fun list(): List<ThemeEntity>

    @Query("SELECT name FROM theme WHERE isBuiltIn = 1")
    suspend fun listBuiltInNames(): List<String>

    @Query("SELECT * FROM theme WHERE isBuiltIn = 1 ORDER BY id LIMIT 1")
    suspend fun getDefault(): ThemeEntity?

    @Query(
        """
        SELECT * FROM theme
        WHERE id = (SELECT themeId FROM config WHERE id = 1) OR isBuiltIn = 1
        ORDER BY (id = (SELECT themeId FROM config WHERE id = 1)) DESC, id
        LIMIT 1
        """,
    )
    suspend fun getSelectedOrDefault(): ThemeEntity?
}
