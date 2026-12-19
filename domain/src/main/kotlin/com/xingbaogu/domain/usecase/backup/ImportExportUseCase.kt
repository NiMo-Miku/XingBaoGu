package com.xingbaogu.domain.usecase.backup

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.core.model.backup.ImportReport
import com.xingbaogu.domain.repository.BackupArchiveRepository
import com.xingbaogu.domain.repository.DocumentGateway
import com.xingbaogu.domain.repository.LedgerWriteScope
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.bill.applyBalance
import com.xingbaogu.domain.usecase.bill.validateReferences
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue

public class ImportExportUseCase(
    private val archives: BackupArchiveRepository,
    private val documents: DocumentGateway,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public suspend fun preview(documentId: String): Result<ImportPreview> = dispatchers.ledgerCall {
        require(documentId.isNotBlank())
        documents.withInput(documentId) { archives.previewCsv(documentId, it) }.requireValue()
    }

    public suspend fun confirm(token: String): Result<ImportReport> = dispatchers.ledgerCall {
        require(token.isNotBlank())
        archives.importCsv(token).requireValue()
    }

    public suspend fun cancel(token: String): Result<Unit> = dispatchers.ledgerCall {
        require(token.isNotBlank())
        archives.cancelCsv(token).requireValue()
    }

    public suspend fun export(bookId: Long, documentId: String): Result<Unit> = dispatchers.ledgerCall {
        require(bookId > 0 && documentId.isNotBlank())
        documents.withOutput(documentId) { archives.exportCsv(bookId, it) }.requireValue()
    }
}

/** Shared ledger rules used by a CSV adapter inside its import transaction. */
public object ImportedLedgerRows {
    public suspend fun validate(scope: LedgerWriteScope, bill: Bill): Result<Unit> = validateRow {
        require(bill.amount > 0 && bill.currencyRate?.let { it > 0 } != false)
        scope.validateReferences(bill, restore = true)
    }

    public suspend fun validate(scope: LedgerWriteScope, transfer: Transfer): Result<Unit> = validateRow {
        require(transfer.fromAmount > 0 && transfer.toAmount > 0 && transfer.serviceCharge >= 0)
        require((transfer.fromAmount + transfer.serviceCharge).isFinite())
        scope.validateReferences(transfer, restore = true)
    }

    private inline fun validateRow(block: () -> Unit): Result<Unit> = try {
        block()
        Result.Success(Unit)
    } catch (failure: LedgerFailure) {
        Result.Failure(failure.error)
    } catch (_: IllegalArgumentException) {
        Result.Failure(AppError.VALIDATION)
    }

    public suspend fun insert(scope: LedgerWriteScope, bill: Bill, now: Long): Unit = with(scope) {
        insertBill(bill)
        applyBalance(bill, now)
    }

    public suspend fun insert(scope: LedgerWriteScope, transfer: Transfer, now: Long): Unit = with(scope) {
        insertTransfer(transfer)
        applyBalance(transfer, now)
    }
}
