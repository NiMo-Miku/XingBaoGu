package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.TransferEntity

internal data class TransferWithRelations(
    @Embedded val transfer: TransferEntity,
    val fromAssetName: String?,
    val fromAssetIconUrl: String?,
    val toAssetName: String?,
    val toAssetIconUrl: String?,
)

@Dao
internal interface TransferDao {
    @Insert
    suspend fun insert(transfer: TransferEntity): Long

    @Update
    suspend fun update(transfer: TransferEntity): Int

    @Query("DELETE FROM transfer WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM transfer WHERE id = :id")
    suspend fun getById(id: Long): TransferEntity?

    @Query("SELECT * FROM transfer WHERE fromAssetId = :assetId OR toAssetId = :assetId ORDER BY time, id")
    suspend fun listByAsset(assetId: Long): List<TransferEntity>

    /** Net transfer movement on the account at or after [startInclusive]. */
    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN toAssetId = :assetId THEN toAmount ELSE 0.0 END), 0.0)
             - COALESCE(SUM(CASE WHEN fromAssetId = :assetId THEN fromAmount + serviceCharge ELSE 0.0 END), 0.0)
        FROM transfer WHERE (fromAssetId = :assetId OR toAssetId = :assetId) AND time >= :startInclusive
        """,
    )
    suspend fun sumMovementFrom(assetId: Long, startInclusive: Long): Double

    @Query("SELECT entry.* FROM transfer AS entry WHERE " + LEDGER_RANGE + " ORDER BY time DESC, id DESC")
    suspend fun listInRange(bookId: Long, startInclusive: Long, endExclusive: Long): List<TransferEntity>

    @Query(
        TRANSFER_DISPLAY + " WHERE " + LEDGER_PAGE_RANGE + """
            AND (:assetId IS NULL OR entry.fromAssetId = :assetId OR entry.toAssetId = :assetId)
            AND (:minAmount IS NULL OR entry.fromAmount >= :minAmount)
            AND (:maxAmount IS NULL OR entry.fromAmount <= :maxAmount)
        """ + LEDGER_PAGE_FILTERS + LEDGER_PAGE_ORDER,
    )
    suspend fun page(
        bookId: Long,
        startInclusive: Long,
        endExclusive: Long?,
        limit: Int,
        assetId: Long? = null,
        tagId: Long? = null,
        minAmount: Double? = null,
        maxAmount: Double? = null,
        keyword: String? = null,
        beforeTime: Long? = null,
        beforeId: Long? = null,
        includeCursorTime: Boolean = false,
    ): List<TransferWithRelations>
    @Query(TRANSFER_DISPLAY + " WHERE entry.id = :id")
    suspend fun detail(id: Long): TransferWithRelations?

}

private const val TRANSFER_DISPLAY = """
    SELECT entry.*, f.name AS fromAssetName, f.iconUrl AS fromAssetIconUrl,
        t.name AS toAssetName, t.iconUrl AS toAssetIconUrl
    FROM transfer AS entry
    LEFT JOIN asset AS f ON f.id = entry.fromAssetId
    LEFT JOIN asset AS t ON t.id = entry.toAssetId
"""
