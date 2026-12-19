package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.xingbaogu.core.database.entity.BillEntity
import com.xingbaogu.core.database.relation.BillWithRelations

@Dao
internal interface BillDao {
    @Insert
    suspend fun insert(bill: BillEntity): Long

    @Update
    suspend fun update(bill: BillEntity): Int

    @Query("DELETE FROM bill WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM bill WHERE id = :id")
    suspend fun getById(id: Long): BillEntity?

    /** Also matches combination payments where the account is only one of the parts. */
    @Query(
        """
        SELECT * FROM bill WHERE assetId = :assetId
            OR instr(paymentParts, '"' || CAST(:assetId AS TEXT) || '":') > 0
        ORDER BY time, id
        """,
    )
    suspend fun listByAsset(assetId: Long): List<BillEntity>

    @Query("SELECT * FROM bill WHERE reimbursementBillId = :incomeBillId")
    suspend fun findReimbursementExpenses(incomeBillId: Long): List<BillEntity>

    @Query("SELECT * FROM bill WHERE refundSourceBillId = :expenseBillId ORDER BY time, id")
    suspend fun listRefundIncomes(expenseBillId: Long): List<BillEntity>

    /** 未退满的支出账单所属的原账单 id，供账户迁移整体改挂。 */
    @Query("SELECT id FROM bill WHERE refundAmount > 0")
    suspend fun listRefundedIds(): List<Long>

    /** Net bill movement on the account at or after [startInclusive], used to rewind to the opening balance. */
    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN type = 2 THEN amount ELSE -amount END), 0.0)
        FROM bill WHERE assetId = :assetId AND time >= :startInclusive
            AND id NOT IN (SELECT billId FROM asset_interest WHERE billId IS NOT NULL)
        """,
    )
    suspend fun sumMovementFrom(assetId: Long, startInclusive: Long): Double

    @Query(
        BILL_DISPLAY + " WHERE entry.reimbursementBillId IN (:incomeBillIds) AND entry.reimbursed = 1",
    )
    suspend fun reimbursementSources(incomeBillIds: List<Long>): List<BillWithRelations>

    @Query("SELECT entry.* FROM bill AS entry WHERE " + LEDGER_RANGE + " ORDER BY time DESC, id DESC")
    suspend fun listInRange(bookId: Long, startInclusive: Long, endExclusive: Long): List<BillEntity>

    @Query(
        BILL_DISPLAY + " WHERE " + LEDGER_PAGE_RANGE + """
            AND (:assetId IS NULL OR entry.assetId = :assetId
                OR EXISTS(SELECT 1 FROM asset_interest AS ai WHERE ai.billId = entry.id AND ai.assetId = :assetId))
            AND (:type IS NULL OR entry.type = :type)
            AND (:parentCategoryId IS NULL OR entry.parentCategoryId = :parentCategoryId)
            AND (:childCategoryId IS NULL OR entry.childCategoryId = :childCategoryId)
            AND (:parentOnlyCategory = 0 OR entry.childCategoryId IS NULL)
            AND (:minAmount IS NULL OR entry.amount >= :minAmount)
            AND (:maxAmount IS NULL OR entry.amount <= :maxAmount)
            AND (:reimbursableOnly = 0 OR entry.reimbursable = 1)
            AND (:reimbursedOnly = 0 OR entry.reimbursed = 1)
        """ + LEDGER_PAGE_FILTERS + LEDGER_PAGE_ORDER,
    )
    suspend fun page(
        bookId: Long,
        startInclusive: Long,
        endExclusive: Long?,
        limit: Int,
        assetId: Long? = null,
        type: Int? = null,
        parentCategoryId: Long? = null,
        childCategoryId: Long? = null,
        parentOnlyCategory: Int = 0,
        tagId: Long? = null,
        minAmount: Double? = null,
        maxAmount: Double? = null,
        keyword: String? = null,
        reimbursableOnly: Int = 0,
        reimbursedOnly: Int = 0,
        beforeTime: Long? = null,
        beforeId: Long? = null,
        includeCursorTime: Boolean = false,
    ): List<BillWithRelations>
    @Query(BILL_DISPLAY + " WHERE entry.id = :id")
    suspend fun detail(id: Long): BillWithRelations?

}

private const val BILL_DISPLAY = """
    SELECT entry.*, a.name AS assetName, a.iconUrl AS assetIconUrl,
        p.name AS parentCategoryName, p.iconUrl AS parentCategoryIconUrl,
        COALESCE(c.name, '仅一级') AS childCategoryName, c.iconUrl AS childCategoryIconUrl
    FROM bill AS entry
    JOIN asset AS a ON a.id = entry.assetId
    LEFT JOIN child_category AS c ON c.id = entry.childCategoryId
    JOIN parent_category AS p ON p.id = entry.parentCategoryId
"""
