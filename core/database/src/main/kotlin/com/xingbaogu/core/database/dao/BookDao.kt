package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.AccountBookEntity

@Dao
internal interface BookDao {
    @Insert
    suspend fun insert(book: AccountBookEntity): Long

    @Update
    suspend fun update(book: AccountBookEntity): Int

    @Query("DELETE FROM account_book WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM account_book WHERE id = :id")
    suspend fun getById(id: Long): AccountBookEntity?

    @Query("SELECT * FROM account_book WHERE :includeHidden OR hide = 0 ORDER BY positionWeight, id")
    suspend fun list(includeHidden: Boolean = false): List<AccountBookEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM account_book)")
    suspend fun hasAny(): Boolean
    @Query("""
        SELECT EXISTS(SELECT 1 FROM bill WHERE bookId = :id)
            OR EXISTS(SELECT 1 FROM transfer WHERE bookId = :id)
            OR EXISTS(SELECT 1 FROM asset WHERE bookId = :id)
            OR EXISTS(SELECT 1 FROM budget WHERE bookId = :id)
            OR EXISTS(SELECT 1 FROM cycle WHERE bookId = :id)
    """)
    suspend fun hasReferences(id: Long): Boolean

}
