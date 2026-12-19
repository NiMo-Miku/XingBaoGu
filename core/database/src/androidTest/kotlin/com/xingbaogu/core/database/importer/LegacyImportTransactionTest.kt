package com.xingbaogu.core.database.importer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.backup.DatabaseSnapshot
import com.xingbaogu.core.database.backup.removeTree
import com.xingbaogu.core.database.backup.value
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.enums.BillType
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LegacyImportTransactionTest {
    @Test
    fun failedSecondInsertRollsBackBillsAndBalanceThenRetryDetectsDuplicates() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(context.filesDir.toPath(), "legacy-import-test-").toFile()
        val dbName = "legacy-import-${UUID.randomUUID()}.db"
        val owner = DatabaseSnapshot(context, dbName, root.resolve("images"), root.resolve("journal")) {}
        val importer = RoomLegacyImportRepository(owner)
        try {
            val (bookId, assetId, childId) = owner.withDatabase { db ->
                DefaultDataSeeder(db).seed(1L)
                val book = db.bookDao().list().single()
                val asset = db.assetDao().list(book.id).single()
                val child = db.categoryDao().listChildren(type = BillType.EXPENSE.code).single()
                db.openHelper.writableDatabase.execSQL("""
                    CREATE TRIGGER fail_legacy_import BEFORE INSERT ON bill WHEN NEW.remark = '测试失败'
                    BEGIN SELECT RAISE(ABORT, 'fixture write failure'); END
                """.trimIndent())
                Triple(book.id, asset.id, child.id)
            }
            val header = LegacyBillColumn.entries.joinToString(",") { it.header }
            val csv = listOf(header, csvRow("-4.5", "测试成功"), csvRow("-8", "测试失败")).joinToString("\r\n")
            val preview = csv.byteInputStream().use { importer.preview("fixture.csv", it).value() }
            assertEquals(2, preview.importableCount)
            assertEquals(Result.Failure(AppError.STORAGE), importer.confirm(preview.token))
            owner.withDatabase { db ->
                assertEquals(0, db.billDao().listInRange(bookId, Long.MIN_VALUE, Long.MAX_VALUE).size)
                assertEquals(0.0, checkNotNull(db.assetDao().getById(assetId)).balance, 0.0)
                db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_legacy_import")
            }

            assertEquals(2, importer.confirm(preview.token).value().importedCount)
            val repeated = csv.byteInputStream().use { RoomLegacyImportRepository(owner).preview("fixture.csv", it).value() }
            assertEquals(0, repeated.importableCount)
            assertEquals(2, repeated.skippedCount)
            owner.withDatabase { db ->
                assertEquals(2, db.billDao().listInRange(bookId, Long.MIN_VALUE, Long.MAX_VALUE).size)
                assertEquals(-12.5, checkNotNull(db.assetDao().getById(assetId)).balance, 0.0)
                assertNull(db.habitDao().getCategoryHabit(childId, assetId))
            }
        } finally {
            owner.close()
            context.deleteDatabase(dbName)
            root.removeTree()
        }
    }

    private fun csvRow(amount: String, remark: String) = MutableList(LegacyBillColumn.entries.size) { "" }.apply {
        this[0] = "2025-03-04 09:10"
        this[1] = "支出"
        this[2] = amount
        this[3] = "生活支出"
        this[4] = "餐饮"
        this[5] = "现金"
        this[6] = "日常账本"
        this[10] = remark
    }.joinToString(",")
}
