package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.xingbaogu.core.database.entity.CategoryAccountHabitEntity
import com.xingbaogu.core.database.entity.TransferHabitEntity

internal data class CategoryHabitRow(
    @Embedded val habit: CategoryAccountHabitEntity,
    val categoryName: String,
    val assetName: String,
)

internal data class TransferHabitRow(
    @Embedded val habit: TransferHabitEntity,
    val fromAssetName: String,
    val toAssetName: String,
)

@Dao
internal abstract class HabitDao {
    // Score ordering and the cold-start threshold are applied by the domain at recommendation time.
    @Query("""
        SELECT h.* FROM category_account_habit AS h
        JOIN asset AS a ON a.id = h.assetId
        JOIN child_category AS c ON c.id = h.categoryId
        JOIN parent_category AS p ON p.id = c.parentId
        WHERE h.categoryId = :categoryId AND a.bookId = :bookId
            AND a.hide = 0 AND c.hide = 0 AND p.hide = 0
    """)
    abstract suspend fun categoryCandidates(bookId: Long, categoryId: Long): List<CategoryAccountHabitEntity>

    @Query("""
        SELECT h.* FROM transfer_habit AS h
        JOIN asset AS f ON f.id = h.fromAssetId JOIN asset AS t ON t.id = h.toAssetId
        WHERE f.bookId = :bookId AND t.bookId = :bookId AND f.hide = 0 AND t.hide = 0
            AND (:fromAssetId IS NULL OR h.fromAssetId = :fromAssetId)
    """)
    abstract suspend fun transferCandidates(bookId: Long, fromAssetId: Long? = null): List<TransferHabitEntity>

    @Query("""
        SELECT h.*, c.name AS categoryName, a.name AS assetName FROM category_account_habit AS h
        JOIN asset AS a ON a.id = h.assetId JOIN child_category AS c ON c.id = h.categoryId
        WHERE a.bookId = :bookId ORDER BY h.decayedScore DESC, h.categoryId, h.assetId
    """)
    abstract suspend fun listCategoryHabits(bookId: Long): List<CategoryHabitRow>

    @Query("""
        SELECT h.*, f.name AS fromAssetName, t.name AS toAssetName FROM transfer_habit AS h
        JOIN asset AS f ON f.id = h.fromAssetId JOIN asset AS t ON t.id = h.toAssetId
        WHERE f.bookId = :bookId AND t.bookId = :bookId
        ORDER BY h.decayedScore DESC, h.fromAssetId, h.toAssetId
    """)
    abstract suspend fun listTransferHabits(bookId: Long): List<TransferHabitRow>

    @Query("SELECT * FROM category_account_habit WHERE categoryId = :categoryId AND assetId = :assetId")
    abstract suspend fun getCategoryHabit(categoryId: Long, assetId: Long): CategoryAccountHabitEntity?

    @Query("SELECT * FROM transfer_habit WHERE fromAssetId = :fromAssetId AND toAssetId = :toAssetId")
    abstract suspend fun getTransferHabit(fromAssetId: Long, toAssetId: Long): TransferHabitEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertCategory(habit: CategoryAccountHabitEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertTransfer(habit: TransferHabitEntity): Long

    @Query("""
        UPDATE category_account_habit SET useCount = useCount + 1, lastUsedAt = :usedAt,
            decayedScore = :score, updatedAt = :updatedAt
        WHERE categoryId = :categoryId AND assetId = :assetId
    """)
    protected abstract suspend fun bumpCategory(categoryId: Long, assetId: Long, usedAt: Long, score: Double, updatedAt: Long)

    @Query("""
        UPDATE transfer_habit SET useCount = useCount + 1, lastUsedAt = :usedAt,
            decayedScore = :score, updatedAt = :updatedAt
        WHERE fromAssetId = :fromAssetId AND toAssetId = :toAssetId
    """)
    protected abstract suspend fun bumpTransfer(fromAssetId: Long, toAssetId: Long, usedAt: Long, score: Double, updatedAt: Long)

    /** If [score] depends on the previous count, read and increment inside the ledger transaction. */
    @Transaction
    open suspend fun incrementCategory(categoryId: Long, assetId: Long, usedAt: Long, score: Double, updatedAt: Long) {
        val inserted = insertCategory(CategoryAccountHabitEntity(categoryId, assetId, 1, usedAt, score, updatedAt))
        if (inserted == -1L) bumpCategory(categoryId, assetId, usedAt, score, updatedAt)
    }

    /** If [score] depends on the previous count, read and increment inside the ledger transaction. */
    @Transaction
    open suspend fun incrementTransfer(fromAssetId: Long, toAssetId: Long, usedAt: Long, score: Double, updatedAt: Long) {
        val inserted = insertTransfer(TransferHabitEntity(fromAssetId, toAssetId, 1, usedAt, score, updatedAt))
        if (inserted == -1L) bumpTransfer(fromAssetId, toAssetId, usedAt, score, updatedAt)
    }

    @Query("DELETE FROM category_account_habit WHERE categoryId = :categoryId AND assetId = :assetId")
    abstract suspend fun deleteCategoryHabit(categoryId: Long, assetId: Long): Int

    @Query("DELETE FROM transfer_habit WHERE fromAssetId = :fromAssetId AND toAssetId = :toAssetId")
    abstract suspend fun deleteTransferHabit(fromAssetId: Long, toAssetId: Long): Int
    @Query("""
        SELECT h.* FROM category_account_habit AS h
        JOIN child_category AS c ON c.id = h.categoryId
        JOIN parent_category AS p ON p.id = c.parentId
        WHERE h.categoryId = :categoryId AND c.hide = 0 AND p.hide = 0
    """)
    abstract suspend fun categoryHistory(categoryId: Long): List<CategoryAccountHabitEntity>

    @Query("SELECT * FROM transfer_habit WHERE :fromAssetId IS NULL OR fromAssetId = :fromAssetId")
    abstract suspend fun transferHistory(fromAssetId: Long?): List<TransferHabitEntity>

    @Query("""
        SELECT h.*, c.name AS categoryName, a.name AS assetName FROM category_account_habit AS h
        JOIN asset AS a ON a.id = h.assetId JOIN child_category AS c ON c.id = h.categoryId
        ORDER BY h.decayedScore DESC, h.categoryId, h.assetId
    """)
    abstract suspend fun allCategoryHabits(): List<CategoryHabitRow>

    @Query("""
        SELECT h.*, f.name AS fromAssetName, t.name AS toAssetName FROM transfer_habit AS h
        JOIN asset AS f ON f.id = h.fromAssetId JOIN asset AS t ON t.id = h.toAssetId
        ORDER BY h.decayedScore DESC, h.fromAssetId, h.toAssetId
    """)
    abstract suspend fun allTransferHabits(): List<TransferHabitRow>

    @androidx.room.Upsert
    abstract suspend fun upsertCategoryHabit(habit: CategoryAccountHabitEntity)

    @androidx.room.Upsert
    abstract suspend fun upsertTransferHabit(habit: TransferHabitEntity)

}
