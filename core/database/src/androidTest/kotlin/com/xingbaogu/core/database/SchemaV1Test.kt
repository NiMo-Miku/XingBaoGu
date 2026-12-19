package com.xingbaogu.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.database.entity.AccountBookEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class SchemaV1Test {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, XingbaoguDatabase::class.java)

    @Test
    fun exportedSchemaOpensInRoomAndRetainsRows() = runBlocking {
        val name = "schema-v1-test.db"
        val context = instrumentation.targetContext
        context.deleteDatabase(name)
        try {
            helper.createDatabase(name, 1).use { sqlite ->
                assertSchema(sqlite)
                sqlite.execSQL("INSERT INTO account_book (id, name, type, positionWeight, hide, createTime, updateTime, legacyUserId) VALUES (7, 'fixture', 0, 0, 0, 21, 22, 0)")
            }
            val initial = XingbaoguDatabase.open(context, name)
            try {
                val original = AccountBookEntity(id = 7, name = "fixture", createTime = 21, updateTime = 22)
                assertEquals(original, initial.bookDao().getById(7))
                initial.bookDao().update(original.copy(name = "renamed"))
            } finally {
                initial.close()
            }
            val reopened = XingbaoguDatabase.open(context, name)
            try {
                assertEquals("renamed", reopened.bookDao().getById(7)?.name)
                val sqlite = reopened.openHelper.writableDatabase
                sqlite.query("PRAGMA foreign_keys").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(1, cursor.getInt(0))
                }
                assertSchema(sqlite)
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun v5ToV6MigrationPreservesBillRowsAndMakesOnlyChildNullable() {
        val name = "schema-v5-parent-only-test.db"
        val context = instrumentation.targetContext
        context.deleteDatabase(name)
        try {
            helper.createDatabase(name, 5).use { sqlite ->
                sqlite.execSQL("INSERT INTO account_book (id, name, type, positionWeight, hide, createTime, updateTime, legacyUserId) VALUES (7, 'fixture', 0, 0, 0, 1, 1, 0)")
                sqlite.execSQL("INSERT INTO parent_category (id, name, type, positionWeight, hide, updateTime) VALUES (11, 'food', 1, 0, 0, 1)")
                sqlite.execSQL("INSERT INTO child_category (id, parentId, name, type, positionWeight, hide, updateTime) VALUES (12, 11, 'lunch', 1, 0, 0, 1)")
                sqlite.execSQL("INSERT INTO asset (id, bookId, name, type, balance, currency, positionWeight, hide, intoTotalAsset, isInterestBearing, createTime, updateTime) VALUES (13, 7, 'cash', 1, 100, 'CNY', 0, 0, 1, 0, 1, 1)")
                sqlite.execSQL("INSERT INTO bill (id, bookId, type, amount, assetId, paymentParts, parentCategoryId, childCategoryId, time, tagIds, excludeFromBudget, excludeFromTotal, reimbursable, reimbursed, createTime, updateTime) VALUES (14, 7, 1, 5, 13, '{}', 11, 12, 1, '[]', 0, 0, 0, 0, 1, 1)")
            }
            val db = XingbaoguDatabase.open(context, name)
            try {
                val migrated = db.openHelper.writableDatabase
                migrated.query("SELECT id, parentCategoryId, childCategoryId FROM bill WHERE id = 14").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(11, cursor.getLong(1))
                    assertEquals(12, cursor.getLong(2))
                }
                migrated.execSQL("INSERT INTO bill (bookId, type, amount, assetId, paymentParts, parentCategoryId, childCategoryId, time, tagIds, excludeFromBudget, excludeFromTotal, reimbursable, reimbursed, createTime, updateTime) VALUES (7, 1, 3, 13, '{}', 11, NULL, 2, '[]', 0, 0, 0, 0, 2, 2)")
                assertEquals(2, migrated.query("SELECT COUNT(*) FROM bill").use { it.moveToFirst(); it.getInt(0) })
            } finally { db.close() }
        } finally { context.deleteDatabase(name) }
    }

    private fun assertSchema(sqlite: SupportSQLiteDatabase) {
        val tables = buildSet {
            sqlite.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        } - setOf("android_metadata", "room_master_table", "sqlite_sequence")
        assertEquals(
            setOf("account_book", "parent_category", "child_category", "asset", "bill", "transfer", "tag",
                "category_account_habit", "transfer_habit", "budget", "asset_income", "asset_interest",
                "asset_history", "cycle", "subscription", "statistics_setting", "theme", "config"), tables,
        )
        assertIndex(sqlite, "bill", listOf("bookId", "time"))
        assertIndex(sqlite, "bill", listOf("assetId", "time"))
        assertIndex(sqlite, "transfer", listOf("bookId", "time"))
        assertIndex(sqlite, "transfer", listOf("fromAssetId", "time"))
        assertIndex(sqlite, "transfer", listOf("toAssetId", "time"))
        assertIndex(sqlite, "asset_income", listOf("assetId"), unique = true)
        assertIndex(sqlite, "asset_interest", listOf("assetId", "date"), unique = true)
        assertIndex(sqlite, "asset_history", listOf("assetId", "date"), unique = true)

        assertEquals(setOf("bookId:account_book:CASCADE", "assetId:asset:RESTRICT", "childCategoryId:child_category:RESTRICT"),
            foreignKeys(sqlite, "bill"))
        assertEquals(setOf("parentId:parent_category:CASCADE"), foreignKeys(sqlite, "child_category"))
        assertEquals(setOf("categoryId:child_category:CASCADE", "assetId:asset:CASCADE"),
            foreignKeys(sqlite, "category_account_habit"))
        assertEquals(setOf("fromAssetId:asset:CASCADE", "toAssetId:asset:CASCADE"), foreignKeys(sqlite, "transfer_habit"))

        val queryPlan = buildList {
            sqlite.query("EXPLAIN QUERY PLAN SELECT * FROM bill WHERE bookId = 1 AND time >= 0 AND time < 9 ORDER BY time DESC").use {
                while (it.moveToNext()) add(it.getString(3))
            }
        }
        assertTrue(queryPlan.toString(), queryPlan.any { "index_bill_bookId_time" in it })
    }

    private fun assertIndex(sqlite: SupportSQLiteDatabase, table: String, columns: List<String>, unique: Boolean = false) {
        val name = "index_${table}_${columns.joinToString("_")}"
        val matches = sqlite.query("PRAGMA index_list('$table')").use { cursor ->
            val nameColumn = cursor.getColumnIndexOrThrow("name")
            val uniqueColumn = cursor.getColumnIndexOrThrow("unique")
            generateSequence { if (cursor.moveToNext()) cursor.getString(nameColumn) to cursor.getInt(uniqueColumn) else null }
                .any { it == (name to if (unique) 1 else 0) }
        }
        assertTrue("Missing index $name (unique=$unique)", matches)
        val actualColumns = buildList {
            sqlite.query("PRAGMA index_info('$name')").use { cursor ->
                val column = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) add(cursor.getString(column))
            }
        }
        assertEquals(columns, actualColumns)
    }

    private fun foreignKeys(sqlite: SupportSQLiteDatabase, table: String): Set<String> = buildSet {
        sqlite.query("PRAGMA foreign_key_list('$table')").use { cursor ->
            val from = cursor.getColumnIndexOrThrow("from")
            val target = cursor.getColumnIndexOrThrow("table")
            val delete = cursor.getColumnIndexOrThrow("on_delete")
            while (cursor.moveToNext()) add("${cursor.getString(from)}:${cursor.getString(target)}:${cursor.getString(delete)}")
        }
    }
}
