package com.xingbaogu.core.database.backup

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.entity.BillEntity
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.core.model.enums.BillType
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class RoomBackupRestoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var root: File
    private lateinit var name: String
    private lateinit var images: File
    private lateinit var owner: DatabaseSnapshot
    private lateinit var repository: RoomBackupArchiveRepository
    private var stopped = 0

    @Before
    fun setUp() {
        root = Files.createTempDirectory(context.filesDir.toPath(), "backup-test-").toFile()
        name = "backup-${UUID.randomUUID()}.db"
        images = root.resolve("images").apply { mkdir() }
        owner = DatabaseSnapshot(context, name, images, root.resolve("journal"), ::stopSchedule)
        repository = RoomBackupArchiveRepository(owner, root.resolve("backups"), root.resolve("staging"), "1", "test")
    }

    @After
    fun tearDown() = runBlocking(Dispatchers.IO) {
        owner.close()
        context.deleteDatabase(name)
        root.removeTree()
    }

    @Test
    fun snapshotRestoresWalDataAndAttachmentsWithNetworkDisabled() = runBlocking(Dispatchers.IO) {
        val photo = images.resolve("receipt.jpg").apply { writeText("original photo") }
        val baseline = owner.withDatabase { db ->
            val bill = billTemplate(db).copy(imagePath = photo.absolutePath)
            val id = db.billDao().insert(bill)
            db.openHelper.writableDatabase.execSQL("""
                UPDATE config SET enableNetwork = 1, enableMarketSync = 1, webDavAutoBackup = 1,
                webDavPass = 'historical-password', webDavUrl = 'https://previous.example', webDavUser = 'previous'
            """.trimIndent())
            id
        }
        val entry = repository.create("roundtrip.zip", true).value()
        assertEquals(BackupLocation.LOCAL, entry.location)
        val extracted = root.resolve("inspection").apply { mkdir() }
        BackupZipCodec(1).decode(root.resolve("backups/roundtrip.zip"), extracted)
        val archiveDb = extracted.resolve(BackupZipCodec.DATABASE)
        archiveDb.openDetached(SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT webDavPass FROM config", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.isNull(0))
            }
        }
        assertFalse(archiveDb.readBytes().toString(Charsets.ISO_8859_1).contains("historical-password"))
        owner.withDatabase { db ->
            db.billDao().deleteById(baseline)
            db.openHelper.writableDatabase.execSQL("UPDATE config SET webDavUrl = 'https://local.example', webDavUser = 'local'")
        }
        photo.writeText("new photo")
        val preview = repository.preview(entry).value()
        assertEquals(1, preview.manifest.recordCount)
        assertEquals(0, stopped)
        repository.confirm(preview.token).value()
        assertEquals(1, stopped)
        assertEquals("original photo", photo.readText())
        owner.withDatabase { db ->
            assertEquals(photo.absolutePath, db.billDao().getById(baseline)?.imagePath)
            val config = checkNotNull(db.configDao().get())
            assertEquals("https://local.example", config.webDavUrl)
            assertEquals("local", config.webDavUser)
            assertFalse(config.enableNetwork)
            assertFalse(config.enableMarketSync)
            assertFalse(config.webDavAutoBackup)
            assertNull(config.webDavPass)
        }
        assertTrue(repository.listLocal().value().any { it.name.contains("恢复点") })
    }

    @Test
    fun pendingJournalOnStartupRestoresDatabaseAndAttachmentsBeforeOpeningRoom() = runBlocking(Dispatchers.IO) {
        val photo = images.resolve("receipt.jpg").apply { writeText("original attachment") }
        val bill = owner.withDatabase { db ->
            db.billDao().insert(billTemplate(db).copy(imagePath = photo.absolutePath))
        }
        val detached = root.resolve("copy.db")
        owner.capture(detached, root.resolve("copy-images"), true)
        owner.close()
        val liveFile = context.getDatabasePath(name)
        val journal = RestoreJournal(root.resolve("journal"), liveFile, images)
        journal.prepare { detached.copySynced(it) }
        detached.editDetached { it.execSQL("DELETE FROM bill") }
        journal.install(detached, root.resolve("missing-images"))
        assertFalse(photo.exists())
        val restarted = DatabaseSnapshot(context, name, images, root.resolve("journal"), ::stopSchedule)
        try {
            restarted.withDatabase { assertEquals(photo.absolutePath, it.billDao().getById(bill)?.imagePath) }
            assertEquals("original attachment", photo.readText())
            assertEquals(1, stopped)
            assertFalse(journal.needsRecovery)
        } finally {
            restarted.close()
        }
    }

    @Test
    fun csvAbortedWriteRollsBackAllRowsAndBalancesAndCanBeRetried() = runBlocking(Dispatchers.IO) {
        val template = owner.withDatabase { billTemplate(it) }
        val bytes = ByteArrayOutputStream().also { output ->
            CsvLedgerCodec.writer(output).use { writer ->
                for (index in 0..2) {
                    CsvLedgerCodec.write(writer, CsvRecord(3L + index, listOf("expense", "${template.bookId}", "${index + 1}",
                        "${template.assetId}", "5", null, null, null, "${template.parentCategoryId}",
                        if (index == 2) "999" else "${template.childCategoryId}",
                        if (index == 1) "fail" else "ok", null, null, null, null, "0", "0", null)))
                }
            }
        }.toByteArray()
        val preview = bytes.inputStream().use { repository.previewCsv("input.csv", it).value() }
        assertEquals(2, preview.importableCount)
        assertEquals(1, preview.skippedCount)
        owner.withDatabase { db ->
            db.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER fail_csv BEFORE INSERT ON bill WHEN NEW.remark = 'fail'
                BEGIN SELECT RAISE(ABORT, 'test'); END
            """.trimIndent())
        }
        assertEquals(Result.Failure(AppError.STORAGE), repository.importCsv(preview.token))
        owner.withDatabase { db ->
            assertEquals(0, db.billDao().listInRange(template.bookId, 0, 10).size)
            assertEquals(0.0, checkNotNull(db.assetDao().getById(template.assetId)).balance, 0.0)
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_csv")
        }
        val childId = checkNotNull(template.childCategoryId)
        assertEquals(2, repository.importCsv(preview.token).value().importedCount)
        assertEquals(Result.Failure(AppError.CONFLICT), repository.importCsv(preview.token))
        owner.withDatabase { db ->
            assertEquals(-10.0, checkNotNull(db.assetDao().getById(template.assetId)).balance, 0.0)
            assertNull(db.habitDao().getCategoryHabit(childId, template.assetId))
        }
        val exported = ByteArrayOutputStream()
        repository.exportCsv(template.bookId, exported).value()
        exported.toByteArray().inputStream().use { input ->
            val reader = CsvLedgerCodec.reader(input)
            assertEquals("fail", reader.read()?.fields?.get(10))
            assertEquals("ok", reader.read()?.fields?.get(10))
            assertNull(reader.read())
        }
    }

    @Test
    fun statementImportAndClearOnlyAffectLiveBooks() = runBlocking(Dispatchers.IO) {
        val template = owner.withDatabase { db -> billTemplate(db).also { db.billDao().insert(it) } }
        val archive = repository.create("before.zip", false).value()
        val digest = root.resolve("backups/before.zip").sha256()
        val bytes = ("日期,收支类型,金额,类别,账户,账本,退款,标签,报销账户,报销金额,报销明细\n" +
            "2026-12-01 17:00,支出,-12,午餐,储值卡,第二本,,工作,单位,8,2026/12/02现金到账8.0\n" +
            "2026-12-01 18:00,支出,0,午餐,,第二本,4,,,,\n" +
            "2026-12-01 19:00,收入,10,工资,,第二本,,,,,\n".repeat(2)).toByteArray()
        fun source() = bytes.inputStream()
        val preview = repository.previewCsv("sheet", source()).value()
        assertEquals(4, preview.importableCount)
        owner.withDatabase { assertEquals(1, it.bookDao().list().size) }
        assertEquals(4, repository.importCsv(preview.token).value().importedCount)
        owner.withDatabase { db ->
            val book = db.bookDao().list().single { it.name == "第二本" }
            val bills = db.billDao().listInRange(book.id, 0, Long.MAX_VALUE)
            assertEquals(5, bills.size)
            val claim = bills.single { it.reimbursed }
            assertEquals(8.0, bills.single { it.id == claim.reimbursementBillId }.amount, 0.0)
            assertEquals(-12.0, db.assetDao().list(book.id).single { it.name == "储值卡" }.balance, 0.0)
            assertEquals(2, bills.count { it.amount == 10.0 })
        }
        val again = repository.previewCsv("again", source()).value()
        assertEquals(0, again.importableCount)
        repository.clearLedger().value()
        assertEquals(listOf(archive.name), repository.listLocal().value().map { it.name })
        assertEquals(digest, root.resolve("backups/before.zip").sha256())
        assertEquals(Result.Failure(AppError.CONFLICT), repository.importCsv(again.token))
        owner.withDatabase { db ->
            assertNull(db.bookDao().getById(template.bookId))
            assertEquals("日常账本", db.bookDao().list(true).single().name)
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM bill").use {
                assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
            }
        }
        val after = repository.previewCsv("after", source()).value()
        assertEquals(4, repository.importCsv(after.token).value().importedCount)
    }

    private suspend fun billTemplate(db: XingbaoguDatabase): BillEntity {
        DefaultDataSeeder(db).seed(1L)
        val book = db.bookDao().list().first()
        val asset = db.assetDao().list(book.id).first()
        val parent = db.categoryDao().listParents(BillType.EXPENSE.code).first()
        val child = db.categoryDao().listChildren(parent.id).first()
        return BillEntity(bookId = book.id, type = BillType.EXPENSE.code, amount = 7.5, assetId = asset.id,
            parentCategoryId = parent.id, childCategoryId = child.id, time = 1L, createTime = 1L, updateTime = 1L)
    }

    private fun stopSchedule() {
        stopped++
    }
}
