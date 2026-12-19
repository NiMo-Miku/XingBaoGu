package com.xingbaogu.domain.usecase.backup

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.core.model.backup.ImportReport
import com.xingbaogu.domain.repository.DocumentGateway
import com.xingbaogu.domain.repository.LegacyImportRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.requireValue

public class ImportLegacyUseCase(
    private val imports: LegacyImportRepository,
    private val documents: DocumentGateway,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    /** Present [UNSUPPORTED_FORMAT_MESSAGE] when preview returns UNSUPPORTED_FORMAT. */
    public suspend fun preview(documentId: String): Result<ImportPreview> = dispatchers.ledgerCall {
        require(documentId.isNotBlank())
        documents.withInput(documentId) { imports.preview(documentId, it) }.requireValue()
    }

    public suspend fun confirm(token: String): Result<ImportReport> = dispatchers.ledgerCall {
        require(token.isNotBlank())
        imports.confirm(token).requireValue()
    }

    public suspend fun cancel(token: String): Result<Unit> = dispatchers.ledgerCall {
        require(token.isNotBlank())
        imports.cancel(token).requireValue()
    }

    public companion object {
        public const val UNSUPPORTED_FORMAT_MESSAGE: String = "请在 Excel 中另存为 CSV UTF-8 后导入"
    }
}
