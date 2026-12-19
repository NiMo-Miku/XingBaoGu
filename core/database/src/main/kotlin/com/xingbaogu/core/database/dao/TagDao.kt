package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.TagEntity

@Dao
internal interface TagDao {
    @Insert
    suspend fun insert(tag: TagEntity): Long

    @Update
    suspend fun update(tag: TagEntity): Int

    @Query("DELETE FROM tag WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM tag ORDER BY positionWeight, id")
    suspend fun list(): List<TagEntity>

    @Query("SELECT * FROM tag WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<TagEntity>
    @Query("""
        SELECT EXISTS(SELECT 1 FROM bill AS entry WHERE
    """ + LEDGER_TAG_MATCH + ") OR EXISTS(SELECT 1 FROM transfer AS entry WHERE " + LEDGER_TAG_MATCH + ")")
    suspend fun hasReferences(tagId: Long): Boolean

}
