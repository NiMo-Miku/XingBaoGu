package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.ui.theme.BuiltInThemes
import com.xingbaogu.domain.usecase.settings.ManageThemesUseCase
import com.xingbaogu.domain.usecase.settings.ObserveCurrentThemeUseCase
import com.xingbaogu.domain.usecase.settings.UpdateSettingsUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ThemeViewModel @Inject constructor(
    themes: ManageThemesUseCase,
    observeCurrentTheme: ObserveCurrentThemeUseCase,
    private val settings: UpdateSettingsUseCase,
) : ViewModel() {
    data class ThemeOption(val id: Long, val name: String, val darkMode: Int)

    data class UiState(
        val builtInThemes: List<ThemeOption> = emptyList(),
        val userThemes: List<ThemeOption> = emptyList(),
        val current: ObserveCurrentThemeUseCase.CurrentTheme? = null,
        val loading: Boolean = true,
        val writing: Boolean = false,
        val error: String? = null,
    )

    private val writing = MutableStateFlow(false)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val state = combine(themes.observe(), observeCurrentTheme(), writing) { available, current, saving ->
        val all = (available as? Result.Success)?.value.orEmpty()
        val builtIns = all.filter { it.isBuiltIn }
        val primary = BuiltInThemes.all.mapNotNull { builtIn ->
            builtIns.firstOrNull { it.name == builtIn.name }?.toOption(dark = builtIn.isDark)
        }
        val primaryIds = primary.map { it.id }.toSet()
        val error = (available as? Result.Failure)?.error ?: (current as? Result.Failure)?.error
        UiState(
            builtInThemes = primary + builtIns.filterNot { it.id in primaryIds }.map { it.toOption() },
            userThemes = all.filterNot { it.isBuiltIn }.map { it.toOption() },
            current = (current as? Result.Success)?.value,
            loading = false,
            writing = saving,
            error = error?.message(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    fun select(option: ThemeOption) {
        if (writing.value) return
        writing.value = true
        viewModelScope.launch {
            try {
                when (val result = settings.setTheme(option.id, option.darkMode)) {
                    is Result.Success -> _messages.send("已应用「${option.name}」")
                    is Result.Failure -> _messages.send("主题切换失败，${result.error.message()}")
                }
            } finally {
                writing.value = false
            }
        }
    }

    private fun Theme.toOption(dark: Boolean = isDark) = ThemeOption(id, name, if (dark) 2 else 1)
}
