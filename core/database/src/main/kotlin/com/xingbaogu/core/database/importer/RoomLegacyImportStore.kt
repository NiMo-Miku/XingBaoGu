package com.xingbaogu.core.database.importer

import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.backup.DatabaseSnapshot
import com.xingbaogu.core.database.backup.value
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.database.repository.RoomLedgerWriteRepository
import com.xingbaogu.core.model.Bill
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.backup.ImportedLedgerRows

internal interface LegacyImportStore {
    suspend fun <T> inTransaction(block: suspend LegacyImportTransaction.() -> T): T
}

internal interface LegacyImportTransaction {
    val databaseGeneration: Long
    suspend fun references(): LegacyBillReferences
    suspend fun contains(fingerprint: LegacyBillFingerprint): Boolean
    suspend fun insert(bill: Bill, timestamp: Long)
}

internal class RoomLegacyImportStore(private val database: DatabaseSnapshot) : LegacyImportStore {
    override suspend fun <T> inTransaction(block: suspend LegacyImportTransaction.() -> T): T =
        database.withDatabase { db ->
            RoomLedgerWriteRepository(db).inTransaction {
                RoomLegacyImportTransaction(db, this, database.generation.value).block()
            }
        }
}

private class RoomLegacyImportTransaction(
    private val db: XingbaoguDatabase,
    private val ledger: LedgerWriteScope,
    override val databaseGeneration: Long,
) : LegacyImportTransaction {
    override suspend fun references(): LegacyBillReferences {
        val books = db.bookDao().list(includeHidden = true).map { it.toModel() }
        val assets = books.flatMap { book -> db.assetDao().list(book.id, includeHidden = true).map { it.toModel() } }
        val categories = db.categoryDao()
        return LegacyBillReferences(
            books, assets, categories.listParents(includeHidden = true).map { it.toModel() },
            categories.listChildren(includeHidden = true).map { it.toModel() }, db.tagDao().list().map { it.toModel() },
        )
    }

    override suspend fun contains(fingerprint: LegacyBillFingerprint): Boolean =
        db.billDao().listInRange(fingerprint.bookId, fingerprint.time, fingerprint.time + 1).any {
            LegacyBillFingerprint(it.toModel()) == fingerprint
        }

    override suspend fun insert(bill: Bill, timestamp: Long) {
        ImportedLedgerRows.validate(ledger, bill).value()
        ImportedLedgerRows.insert(ledger, bill, timestamp)
    }
}
