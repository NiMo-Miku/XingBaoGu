package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.model.theme.ThemeConfig
import com.xingbaogu.domain.repository.ThemeRepository
import com.xingbaogu.domain.usecase.LedgerFailure
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerFlow
import com.xingbaogu.domain.usecase.requireValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

public class ManageThemesUseCase(
    private val themes: ThemeRepository,
    private val codec: ThemeDocumentCodec,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public fun observe(): Flow<Result<List<Theme>>> = dispatchers.ledgerFlow(themes::observeThemes)

    public suspend fun select(id: Long): Result<Unit> = dispatchers.ledgerCall {
        require(id > 0)
        themes.select(id).requireValue()
    }

    public suspend fun save(theme: Theme): Result<Long> = dispatchers.ledgerCall {
        require(theme.id >= 0 && theme.name.isNotBlank())
        themes.save(theme).requireValue()
    }

    public suspend fun delete(id: Long): Result<Unit> = dispatchers.ledgerCall {
        require(id > 0)
        themes.delete(id).requireValue()
    }

    public suspend fun importTheme(document: String): Result<Long> = dispatchers.ledgerCall {
        val config = withContext(dispatchers.default) { codec.decode(document).requireValue() }
        importConfig(config)
    }

    public suspend fun importTheme(config: ThemeConfig): Result<Long> = dispatchers.ledgerCall { importConfig(config) }

    public suspend fun exportTheme(id: Long): Result<String> = dispatchers.ledgerCall {
        require(id > 0)
        val config = themes.exportTheme(id).requireValue()
        withContext(dispatchers.default) { codec.encode(config).requireValue() }
    }

    private suspend fun importConfig(config: ThemeConfig): Long {
        if (!ThemeDocumentCodec.supports(config.format, config.version)) {
            throw LedgerFailure(AppError.UNSUPPORTED_FORMAT)
        }
        require(config.name.isNotBlank())
        return themes.importTheme(config).requireValue()
    }
}
