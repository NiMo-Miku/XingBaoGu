package com.xingbaogu.core.database.backup

import androidx.room.withTransaction
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.ImportError
import com.xingbaogu.core.model.backup.ImportFormat
import com.xingbaogu.core.model.backup.ImportLocation
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.core.model.backup.ImportReport
import com.xingbaogu.core.database.repository.RoomBillRepository
import com.xingbaogu.core.database.repository.RoomLedgerWriteRepository
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.backup.ImportedLedgerRows
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class RoomCsvLedger(private val database: DatabaseSnapshot, private val now: () -> Long) {
    suspend fun preview(archiveId: String, source: InputStream, accepted: File): ImportPreview {
        val context = currentCoroutineContext()
        return withTemporaryFile(accepted.resolveSibling("${accepted.name}.input")) { input ->
            input.outputStream().use { source.copyBounded(it, MAX_CSV, context::ensureActive) }
            val format = StatementTable.format(input)
            if (format == ImportFormat.XINGBAOGU_CSV) return@withTemporaryFile previewFile(archiveId, input, accepted, context::ensureActive)
            val zone = java.time.ZoneId.systemDefault()
            val batch = StatementMapper.parse(StatementTable.rows(input, format, context::ensureActive), zone, context::ensureActive)
            val fresh = database.withDatabase { db -> db.withTransaction {
                StatementWriter(db, now()).apply { load() }.unmatched(batch.entries, context::ensureActive)
            } }
            val duplicates = batch.entries.size - fresh.size
            input.copySynced(accepted)
            ImportPreview(archiveId, UUID.randomUUID().toString(), format, fresh.size, batch.skipped + duplicates,
                batch.issues, batch.copy(entries = fresh).summary() + if (duplicates > 0) "\n已跳过 $duplicates 笔已有记录。" else "",
                zone.id)
        }
    }

    private suspend fun previewFile(archiveId: String, input: File, accepted: File, verifyActive: () -> Unit): ImportPreview {
        val errors = mutableListOf<ImportError>()
        var count = 0
        var skipped = 0
        val timestamp = now()
        database.withDatabase { db ->
            RoomLedgerWriteRepository(db).inTransaction {
                input.inputStream().use { stream ->
                    accepted.outputStream().use { output ->
                        CsvLedgerCodec.writer(output).use { writer ->
                            val reader = CsvLedgerCodec.reader(stream)
                            while (true) {
                                verifyActive()
                                val row = reader.read() ?: break
                                corruptUnless(count + skipped < MAX_ROWS, "CSV row limit exceeded")
                                val entry = try {
                                    CsvLedgerCodec.decode(row, timestamp)
                                } catch (_: IllegalArgumentException) {
                                    null
                                }
                                val issue = if (entry == null) "账单字段无效" else when (val valid = validate(entry)) {
                                    is Result.Success -> null
                                    is Result.Failure -> when (valid.error) {
                                        AppError.CONFLICT -> "账本、账户、分类或标签不存在"
                                        else -> "金额、转账账户或分类关系无效"
                                    }
                                }
                                if (issue == null) {
                                    CsvLedgerCodec.write(writer, row)
                                    count++
                                } else {
                                    skipped++
                                    if (errors.size < MAX_ERRORS) errors += ImportError(ImportLocation.FileRow(row.line), issue)
                                }
                            }
                        }
                    }
                }
            }
        }
        return ImportPreview(archiveId, UUID.randomUUID().toString(), ImportFormat.XINGBAOGU_CSV, count, skipped, errors)
    }

    suspend fun import(preview: ImportPreview, accepted: File, verifyActive: () -> Unit): ImportReport =
        database.withDatabase { db ->
            val timestamp = now()
            if (preview.format in setOf(ImportFormat.TABLE_CSV, ImportFormat.EXCEL_XLS, ImportFormat.EXCEL_XLSX)) {
                val rows = StatementTable.rows(accepted, preview.format, verifyActive)
                val batch = StatementMapper.parse(rows, java.time.ZoneId.of(preview.zoneId), verifyActive)
                RoomLedgerWriteRepository(db).inTransaction {
                    val writer = StatementWriter(db, timestamp).apply { load() }
                    val fresh = writer.unmatched(batch.entries, verifyActive)
                    requireBackup(fresh.size == preview.importableCount, AppError.CONFLICT, "账本发生变化，请重新预览")
                    for (entry in fresh.asReversed()) {
                        verifyActive()
                        writer.insert(this, entry)
                    }
                    verifyActive()
                }
                return@withDatabase ImportReport(preview.format, preview.importableCount, preview.skippedCount, preview.errors)
            }
            var count = 0
            RoomLedgerWriteRepository(db).inTransaction {
                accepted.inputStream().use { stream ->
                    val reader = CsvLedgerCodec.reader(stream)
                    while (true) {
                        verifyActive()
                        val row = reader.read() ?: break
                        val entry = CsvLedgerCodec.decode(row, timestamp)
                        validate(entry).value()
                        when (entry) {
                            is LedgerItem.Bill -> ImportedLedgerRows.insert(this, entry.bill, timestamp)
                            is LedgerItem.Transfer -> ImportedLedgerRows.insert(this, entry.transfer, timestamp)
                        }
                        count++
                    }
                }
                corruptUnless(count == preview.importableCount, "Staged CSV row count changed")
                verifyActive()
            }
            ImportReport(ImportFormat.XINGBAOGU_CSV, count, preview.skippedCount, preview.errors)
        }

    suspend fun export(bookId: Long, destination: OutputStream) = database.withDatabase { db ->
        db.withTransaction {
            requireBackup(db.bookDao().getById(bookId) != null, AppError.CONFLICT, "Book does not exist")
            val repository = RoomBillRepository(db)
            val writer = CsvLedgerCodec.writer(destination)
            val query = BillQuery(bookId = bookId, pageSize = 200)
            var cursor: LedgerCursor? = null
            do {
                currentCoroutineContext().ensureActive()
                val page = repository.getPage(query, cursor).value()
                page.items.forEach { CsvLedgerCodec.write(writer, it) }
                cursor = page.nextCursor
            } while (cursor != null)
            writer.flush()
        }
    }

    private suspend fun LedgerWriteScope.validate(item: LedgerItem): Result<Unit> = when (item) {
        is LedgerItem.Bill -> ImportedLedgerRows.validate(this, item.bill)
        is LedgerItem.Transfer -> ImportedLedgerRows.validate(this, item.transfer)
    }

    private companion object {
        const val MAX_CSV = 256L * 1024 * 1024
        const val MAX_ROWS = 250_000
        const val MAX_ERRORS = 100
    }
}
