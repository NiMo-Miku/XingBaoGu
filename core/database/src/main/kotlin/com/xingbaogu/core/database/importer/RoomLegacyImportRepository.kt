package com.xingbaogu.core.database.importer

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.backup.BackupFailure
import com.xingbaogu.core.database.backup.DatabaseSnapshot
import com.xingbaogu.core.database.backup.backupResult
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.backup.ImportError
import com.xingbaogu.core.model.backup.ImportFormat
import com.xingbaogu.core.model.backup.ImportLocation
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.core.model.backup.ImportReport
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.domain.repository.LegacyImportRepository
import java.io.InputStream
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Use one importer per live database owner and cancel a preview when it is discarded. */
internal class RoomLegacyImportRepository(
    private val store: LegacyImportStore,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : LegacyImportRepository {
    constructor(database: DatabaseSnapshot) : this(RoomLegacyImportStore(database))

    private val lock = Mutex()
    private val stages = mutableMapOf<String, StagedImport>()

    override suspend fun preview(archiveId: String, source: InputStream): Result<ImportPreview> = operation {
        require(archiveId.isNotBlank())
        val context = currentCoroutineContext()
        val csv = LegacyBillCsvReader.read(source, context::ensureActive)
        val accepted = mutableListOf<StagedBill>()
        val issues = mutableListOf<ImportError>()
        var skipped = 0
        val timestamp = now()
        val generation = store.inTransaction {
            val mapper = LegacyBillMapper(references(), zone)
            val seen = mutableSetOf<LegacyBillFingerprint>()
            for (row in csv.rows) {
                context.ensureActive()
                val mapped = mapper.map(row, timestamp)
                val bill = mapped.bill
                if (bill == null) {
                    skipped++
                } else {
                    val fingerprint = LegacyBillFingerprint(bill)
                    if (!seen.add(fingerprint) || contains(fingerprint)) {
                        skipped++
                        issues += duplicate(row.line)
                        continue
                    }
                    accepted += StagedBill(row.line, bill, fingerprint)
                }
                mapped.messages.forEach { issues += ImportError(ImportLocation.FileRow(row.line), it) }
            }
            databaseGeneration
        }
        csv.malformedLine?.let {
            skipped++
            issues += ImportError(ImportLocation.FileRow(it), "InvalidCsv（CSV 结构无效，后续记录无法读取）")
        }
        val token = UUID.randomUUID().toString()
        val preview = ImportPreview(archiveId, token, ImportFormat.XINGBAOGU_CSV, accepted.size, skipped, issues)
        context.ensureActive()
        stages[token] = StagedImport(preview, accepted, generation)
        preview
    }

    override suspend fun confirm(token: String): Result<ImportReport> = operation {
        val stage = stages[token] ?: throw BackupFailure(AppError.CONFLICT, "Legacy import token is stale")
        val context = currentCoroutineContext()
        val duplicates = mutableListOf<ImportError>()
        val timestamp = now()
        store.inTransaction {
            if (stage.generation != databaseGeneration) {
                throw BackupFailure(AppError.CONFLICT, "The database was replaced after legacy import preview")
            }
            for (entry in stage.bills) {
                context.ensureActive()
                if (contains(entry.fingerprint)) {
                    duplicates += duplicate(entry.line)
                } else {
                    insert(entry.bill.copy(createTime = timestamp, updateTime = timestamp), timestamp)
                }
            }
            context.ensureActive()
        }
        stages.remove(token)
        ImportReport(
            stage.preview.format, stage.bills.size - duplicates.size, stage.preview.skippedCount + duplicates.size,
            (stage.preview.errors + duplicates).sortedBy { (it.location as ImportLocation.FileRow).lineNumber },
        )
    }

    override suspend fun cancel(token: String): Result<Unit> = operation {
        stages.remove(token)
        Unit
    }

    private fun duplicate(line: Long): ImportError =
        ImportError(ImportLocation.FileRow(line), "Duplicate（同一账单指纹已存在）")

    private suspend fun <T> operation(block: suspend () -> T): Result<T> = withContext(io) {
        backupResult { lock.withLock { block() } }
    }

    private data class StagedBill(val line: Long, val bill: Bill, val fingerprint: LegacyBillFingerprint)
    private data class StagedImport(val preview: ImportPreview, val bills: List<StagedBill>, val generation: Long)
}

/** A signed amount distinguishes income from expense with the same magnitude. */
internal data class LegacyBillFingerprint(
    val bookId: Long,
    val time: Long,
    val assetId: Long,
    val signedAmount: Double,
    val remark: String,
) {
    constructor(bill: Bill) : this(
        bill.bookId, bill.time, bill.assetId, if (bill.type == BillType.EXPENSE) -bill.amount else bill.amount,
        bill.remark.orEmpty(),
    )
}
