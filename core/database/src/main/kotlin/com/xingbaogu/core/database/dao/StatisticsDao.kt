package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery

internal data class BillTotals(val expense: Double, val income: Double, val entryCount: Long)
internal data class CategoryTotal(val categoryId: Long?, val name: String, val total: Double, val count: Long)
internal data class AssetFlow(val assetId: Long, val inflow: Double, val outflow: Double)
internal data class BillSummaryRow(val billCount: Long, val firstBillTime: Long?)

/** 已退款部分不再算支出：净支出 = amount - refundAmount（退满即 0）。 */
private const val NET_EXPENSE = "(b.amount - COALESCE(b.refundAmount, 0.0))"
private const val EXPENSE_SUM = "COALESCE(SUM(CASE WHEN b.type = 1 AND b.excludeFromTotal = 0 THEN $NET_EXPENSE ELSE 0 END), 0.0)"
private const val INCOME_SUM = "COALESCE(SUM(CASE WHEN b.type = 2 AND b.excludeFromTotal = 0 THEN b.amount ELSE 0 END), 0.0)"

private const val BILL_TOTALS_FILTER = """
    b.bookId = :bookId AND b.time >= :startInclusive AND b.time < :endExclusive
    AND (:includeHiddenAssets OR a.hide = 0)
    AND (:parentCategoryId IS NULL OR b.parentCategoryId = :parentCategoryId)
"""

private const val MOVEMENTS = "WITH movements(assetId, inflow, outflow) AS ("
private const val START = " WHERE bookId = :bookId AND time >= :startInclusive "
private const val END = " AND time < :endExclusive "
private const val UNION = " UNION ALL "
private const val BILL_MOVEMENTS = """
    SELECT assetId, CASE WHEN type = 2 THEN amount ELSE 0 END, CASE WHEN type = 1 THEN amount ELSE 0 END
    FROM bill
""" + START
private const val TRANSFERS_OUT = "SELECT fromAssetId, 0, fromAmount + serviceCharge FROM transfer" + START
private const val TRANSFERS_IN = "SELECT toAssetId, toAmount, 0 FROM transfer" + START
private const val ASSET_TOTALS = """
    )
    SELECT a.id AS assetId, COALESCE(SUM(m.inflow), 0.0) AS inflow, COALESCE(SUM(m.outflow), 0.0) AS outflow
    FROM asset AS a LEFT JOIN movements AS m ON m.assetId = a.id
    WHERE a.bookId = :bookId AND (:includeHiddenAssets OR a.hide = 0)
    GROUP BY a.id ORDER BY a.id
"""

@Dao
internal interface StatisticsDao {
    @RawQuery
    suspend fun queryBuckets(query: SupportSQLiteQuery): List<BucketTotal>

    /** Pass epoch boundaries for a full range or for a local day/week/month bucket. */
    @Query("""
        SELECT $EXPENSE_SUM AS expense, $INCOME_SUM AS income,
               COUNT(*) AS entryCount
        FROM bill AS b JOIN asset AS a ON a.id = b.assetId WHERE
    """ + BILL_TOTALS_FILTER)
    suspend fun billTotals(
        bookId: Long,
        startInclusive: Long,
        endExclusive: Long,
        includeHiddenAssets: Boolean = true,
        parentCategoryId: Long? = null,
    ): BillTotals

    @Query("""
        SELECT c.id AS categoryId, c.name AS name, SUM(CASE WHEN b.type = 1 THEN $NET_EXPENSE ELSE b.amount END) AS total, COUNT(*) AS count
        FROM bill AS b JOIN asset AS a ON a.id = b.assetId
        JOIN parent_category AS c ON c.id = b.parentCategoryId
        WHERE b.type = :type AND b.excludeFromTotal = 0 AND
        """ + BILL_TOTALS_FILTER + " GROUP BY c.id, c.name ORDER BY total DESC, c.id")
    suspend fun parentCategoryTotals(
        bookId: Long,
        startInclusive: Long,
        endExclusive: Long,
        type: Int,
        includeHiddenAssets: Boolean = true,
        parentCategoryId: Long? = null,
    ): List<CategoryTotal>

    @Query("""
        SELECT c.id AS categoryId, COALESCE(c.name, '仅一级') AS name, SUM(CASE WHEN b.type = 1 THEN $NET_EXPENSE ELSE b.amount END) AS total, COUNT(*) AS count
        FROM bill AS b JOIN asset AS a ON a.id = b.assetId
        LEFT JOIN child_category AS c ON c.id = b.childCategoryId
        WHERE b.type = :type AND b.excludeFromTotal = 0 AND
    """ + BILL_TOTALS_FILTER + " GROUP BY c.id, c.name ORDER BY total DESC, COALESCE(c.id, -1)")
    suspend fun childCategoryTotals(
        bookId: Long,
        startInclusive: Long,
        endExclusive: Long,
        type: Int,
        includeHiddenAssets: Boolean = true,
        parentCategoryId: Long? = null,
    ): List<CategoryTotal>

    @Query("SELECT EXISTS(SELECT 1 FROM transfer WHERE bookId = :bookId AND time >= :startInclusive AND time < :endExclusive)")
    suspend fun hasTransfers(bookId: Long, startInclusive: Long, endExclusive: Long): Boolean

    /** 全账本累计：bill 无论是否计入统计都算「已记账」。 */
    @Query("SELECT COUNT(*) AS billCount, MIN(time) AS firstBillTime FROM bill WHERE bookId = :bookId")
    suspend fun billSummary(bookId: Long): BillSummaryRow

    @Query(MOVEMENTS + BILL_MOVEMENTS + END + UNION + TRANSFERS_OUT + END + UNION + TRANSFERS_IN + END + ASSET_TOTALS)
    suspend fun assetFlows(
        bookId: Long,
        startInclusive: Long,
        endExclusive: Long,
        includeHiddenAssets: Boolean = true,
    ): List<AssetFlow>

    @Query(MOVEMENTS + BILL_MOVEMENTS + UNION + TRANSFERS_OUT + UNION + TRANSFERS_IN + ASSET_TOTALS)
    suspend fun assetFlowsFrom(bookId: Long, startInclusive: Long, includeHiddenAssets: Boolean): List<AssetFlow>
}

internal data class StatisticsBucket(val date: String, val startInclusive: Long, val endExclusive: Long)
internal data class BucketTotal(val date: String, val expense: Double, val income: Double, val hasEntries: Boolean)

/** A VALUES CTE keeps local boundaries out of SQLite's process-local time zone. */
internal suspend fun StatisticsDao.bucketTotals(
    buckets: List<StatisticsBucket>,
    bookId: Long,
    includeHiddenAssets: Boolean,
    parentCategoryId: Long? = null,
    includeTransfers: Boolean = false,
): List<BucketTotal> = buckets.chunked(300).flatMap { batch ->
    // 300 * 3 bucket parameters + 4 filters stays below SQLite's 999-parameter limit on API 26.
    val values = batch.joinToString { "(?, ?, ?)" }
    val args = buildList<Any?> {
        batch.forEach { bucket ->
            add(bucket.date)
            add(bucket.startInclusive)
            add(bucket.endExclusive)
        }
        add(bookId)
        add(if (includeHiddenAssets) 1 else 0)
        add(parentCategoryId)
        add(if (includeTransfers) 1 else 0)
    }
    queryBuckets(SimpleSQLiteQuery("""
        WITH buckets(date, startTime, endTime) AS (VALUES $values),
            filters(bookId, includeHidden, parentId, includeTransfers) AS (VALUES (?, ?, ?, ?))
        SELECT d.date,
            $EXPENSE_SUM AS expense,
            $INCOME_SUM AS income,
            (COUNT(b.id) > 0 OR (f.includeTransfers AND EXISTS (
                SELECT 1 FROM transfer AS t
                WHERE t.bookId = f.bookId AND t.time >= d.startTime AND t.time < d.endTime
            ))) AS hasEntries
        FROM buckets AS d CROSS JOIN filters AS f
        LEFT JOIN bill AS b ON b.bookId = f.bookId AND b.time >= d.startTime AND b.time < d.endTime
            AND (f.parentId IS NULL OR b.parentCategoryId = f.parentId)
            AND (f.includeHidden OR EXISTS (SELECT 1 FROM asset AS a WHERE a.id = b.assetId AND a.hide = 0))
        GROUP BY d.date
        ORDER BY d.date
    """.trimIndent(), args.toTypedArray()))
}
