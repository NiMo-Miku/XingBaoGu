package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.flatMap
import com.xingbaogu.core.common.result.map
import com.xingbaogu.core.model.Theme
import com.xingbaogu.domain.repository.ConfigRepository
import com.xingbaogu.domain.repository.ThemeRepository
import com.xingbaogu.domain.usecase.ledgerFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

public class ObserveCurrentThemeUseCase(
    private val themes: ThemeRepository,
    private val config: ConfigRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    /** darkMode follows Config: 0 = system, 1 = light, 2 = dark. */
    public data class CurrentTheme(public val theme: Theme, public val darkMode: Int)

    public operator fun invoke(): Flow<Result<CurrentTheme>> = dispatchers.ledgerFlow {
        combine(themes.observeSelectedTheme(), config.observe()) { selected, settings ->
            selected.flatMap { theme -> settings.map { CurrentTheme(theme, it.darkMode) } }
        }.distinctUntilChanged()
    }
}
