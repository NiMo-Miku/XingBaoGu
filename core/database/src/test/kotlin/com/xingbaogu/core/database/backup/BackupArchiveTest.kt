package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.backup.BackupManifest
import com.xingbaogu.core.model.bill.LedgerItem
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BackupArchiveTest {
    @TempDir lateinit var root: File
    private val codec = BackupZipCodec(1)
    private val metadata = BackupManifest(version = "1.0", dbVersion = 1, createdAt = 100, deviceName = "测试设备",
        recordCount = 2, checksum = "")

    @Test
    fun `archive round trips manifest database and nested photos`() {
        val database = root.resolve("source.db").apply { writeText("database payload") }
        val images = root.resolve("source-images").apply { mkdir() }
        images.resolve("相册").mkdir()
        images.resolve("相册/票据.jpg").writeText("image payload")
        val zip = root.resolve("backup.zip")
        codec.encode(zip, database, images, metadata)
        ZipFile(zip).use { archive ->
            assertEquals(setOf("manifest.json", "database/xingbaogu.db", "images/相册/票据.jpg"),
                archive.entries().toList().map { it.name }.toSet())
        }
        val stage = root.resolve("decoded").apply { mkdir() }
        val manifest = codec.decode(zip, stage)
        assertEquals(metadata.copy(checksum = database.sha256()), manifest)
        assertEquals("database payload", stage.resolve("database/xingbaogu.db").readText())
        assertEquals("image payload", stage.resolve("images/相册/票据.jpg").readText())
    }

    @Test
    fun `database and attachment payload replacements both fail checksum verification`() {
        val database = root.resolve("source.db").apply { writeText("database payload") }
        val images = root.resolve("source-images").apply { mkdir() }
        images.resolve("photo.jpg").writeText("image payload")
        codec.encode(root.resolve("backup.zip"), database, images, metadata)
        val manifest = ZipFile(root.resolve("backup.zip")).use { zip ->
            zip.getInputStream(zip.getEntry("manifest.json")).use { it.bufferedReader().readText() }
        }
        assertDecodeFailure(AppError.CORRUPT_DATA, "manifest.json" to manifest,
            "database/xingbaogu.db" to "other database", "images/photo.jpg" to "image payload")
        assertDecodeFailure(AppError.CORRUPT_DATA, "manifest.json" to manifest,
            "database/xingbaogu.db" to "database payload", "images/photo.jpg" to "other image")
    }

    @Test
    fun `rejects traversal path collisions future snapshots legacy and damaged zip`() {
        val database = root.resolve("source.db").apply { writeText("database payload") }
        val manifest = """{"app":"Xingbaogu","version":"1","dbVersion":1,"createdAt":0,"deviceName":"test","recordCount":0,"checksum":"${database.sha256()}"}"""
        val required = arrayOf("manifest.json" to manifest, "database/xingbaogu.db" to database.readText())
        assertDecodeFailure(AppError.CORRUPT_DATA, *required, "images/../../escape" to "bad")
        assertDecodeFailure(AppError.CORRUPT_DATA, *required, "images/a" to "a", "images/a/b" to "b")
        assertDecodeFailure(AppError.UNSUPPORTED_FORMAT, "manifest.json" to manifest.replace("\"dbVersion\":1", "\"dbVersion\":2"), required[1])
        assertDecodeFailure(AppError.UNSUPPORTED_FORMAT, "Custom.db" to "legacy")
        val zip = root.resolve("truncated.zip").apply { writeText("PK") }
        assertEquals(AppError.CORRUPT_DATA, assertThrows(BackupFailure::class.java) { codec.decode(zip, root) }.error)
        assertFalse(root.resolve("escape").exists())
    }

    @Test
    fun `documented v1 archives without image checksums still validate ZIP CRC`() {
        val database = root.resolve("source.db").apply { writeText("payload") }
        val manifest = """{"app":"Xingbaogu","version":"1","dbVersion":1,"createdAt":0,"deviceName":"test","recordCount":0,"checksum":"${database.sha256()}"}"""
        val zip = writeZip("manifest.json" to manifest, "database/xingbaogu.db" to "payload", "images/a.jpg" to "photo")
        val stage = Files.createTempDirectory(root.toPath(), "stage").toFile()
        codec.decode(zip, stage)
        assertEquals("photo", stage.resolve("images/a.jpg").readText())
    }

    @Test
    fun `journal can replay partial replacement repeatedly and retire after reopening`() {
        val liveDb = root.resolve("xingbaogu.db").apply { writeText("old db") }
        val liveImages = root.resolve("images").apply { mkdir() }
        liveImages.resolve("old.jpg").writeText("old attachment")
        val position = root.resolve("journal")
        val journal = RestoreJournal(position, liveDb, liveImages)
        journal.prepare { liveDb.copySynced(it) }
        val stagedDb = root.resolve("staged.db").apply { writeText("replacement") }
        val stagedImages = root.resolve("stage-images").apply { mkdir() }
        stagedImages.resolve("new.jpg").writeText("new attachment")
        journal.install(stagedDb, stagedImages)
        assertEquals("replacement", liveDb.readText())
        assertTrue(liveImages.resolve("new.jpg").isFile)
        liveImages.resolve("new.jpg").delete()
        val restarted = RestoreJournal(position, liveDb, liveImages)
        repeat(2) { restarted.rollback() }
        assertEquals("old db", liveDb.readText())
        assertEquals("old attachment", liveImages.resolve("old.jpg").readText())
        assertFalse(liveImages.resolve("new.jpg").exists())
        restarted.finish()
        assertFalse(restarted.needsRecovery)
    }

    @Test
    fun `unfinished journal preparation leaves the live data untouched`() {
        val db = root.resolve("db").apply { writeText("original") }
        val journal = RestoreJournal(root.resolve("journal"), db, root.resolve("images"))
        assertThrows(IllegalStateException::class.java) {
            journal.prepare { target ->
                target.writeText("partial")
                error("interrupted")
            }
        }
        assertFalse(journal.needsRecovery)
        journal.discardIncompletePreparation()
        assertEquals("original", db.readText())
    }

    @Test
    fun `CSV preserves Unicode quoted punctuation commas multiline values and empty strings`() {
        val output = ByteArrayOutputStream()
        CsvLedgerCodec.writer(output).use { writer ->
            CsvLedgerCodec.write(writer, CsvRecord(3, listOf("expense", "1", "-100", "2", "1.2e3", null, null, null,
                "3", "4", "超市,\"凭条\"\r\n第二行", "5|6", "", "2", "1.2", "1", "0", null)))
            CsvLedgerCodec.write(writer, CsvRecord(5, listOf("transfer", "1", "9", "2", "10", "3", "8", "0.1",
                null, null, null, null, null, null, null, null, null, null)))
        }
        val encoded = root.resolve("ledger.csv").apply { writeBytes(byteArrayOf(-17, -69, -65) + output.toByteArray()) }
        encoded.inputStream().use { input ->
            val reader = CsvLedgerCodec.reader(input)
            val first = checkNotNull(reader.read())
            val bill = (CsvLedgerCodec.decode(first, 1) as LedgerItem.Bill).bill
            assertEquals(3L, first.line)
            assertEquals("超市,\"凭条\"\r\n第二行", bill.remark)
            assertEquals("", bill.currencyInfo)
            assertEquals(1200.0, bill.amount)
            assertEquals(listOf(5L, 6L), bill.tagIds)
            assertTrue(bill.excludeFromBudget)
            assertNull(bill.poiAddress)
            val second = checkNotNull(reader.read())
            assertEquals(5L, second.line)
            val transfer = (CsvLedgerCodec.decode(second, 1) as LedgerItem.Transfer).transfer
            assertEquals(0.1, transfer.serviceCharge)
            assertEquals(3L, transfer.toAssetId)
            assertNull(reader.read())
        }
    }

    @Test
    fun `CSV reports unknown format and malformed UTF8 or quoted fields`() {
        val empty = ByteArrayOutputStream().also { CsvLedgerCodec.writer(it).flush() }.toByteArray()
        assertEquals(AppError.UNSUPPORTED_FORMAT, assertThrows(BackupFailure::class.java) {
            CsvLedgerCodec.reader("third-party CSV,1\n".byteInputStream())
        }.error)
        for (extra in listOf("\"unfinished".toByteArray(), byteArrayOf(-61, 40))) {
            assertEquals(AppError.CORRUPT_DATA, assertThrows(BackupFailure::class.java) {
                CsvLedgerCodec.reader((empty + extra).inputStream()).read()
            }.error)
        }
    }

    private fun assertDecodeFailure(error: AppError, vararg entries: Pair<String, String>) {
        val stage = Files.createTempDirectory(root.toPath(), "decode").toFile()
        assertEquals(error, assertThrows(BackupFailure::class.java) { codec.decode(writeZip(*entries), stage) }.error)
    }

    private fun writeZip(vararg entries: Pair<String, String>): File {
        val file = Files.createTempFile(root.toPath(), "archive", ".zip").toFile()
        ZipOutputStream(file.outputStream()).use { output ->
            for ((name, value) in entries) {
                output.putNextEntry(ZipEntry(name))
                output.write(value.toByteArray())
                output.closeEntry()
            }
        }
        return file
    }
}
