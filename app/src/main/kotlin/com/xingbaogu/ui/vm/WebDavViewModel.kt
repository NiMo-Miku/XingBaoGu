package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.settings.WebDavSettings
import com.xingbaogu.domain.usecase.settings.ConfigureWebDavUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** WebDAV 配置：观察当前配置，保存凭据并测试连接。 */
@HiltViewModel
class WebDavViewModel @Inject constructor(
    private val configure: ConfigureWebDavUseCase,
) : ViewModel() {

    data class UiState(
        val settings: WebDavSettings = WebDavSettings(),
        val working: Boolean = false,
        val error: AppError? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    init {
        viewModelScope.launch {
            configure.observe()
                .catch { emit(Result.Failure(AppError.STORAGE)) }
                .collect { r ->
                    when (r) {
                        is Result.Success -> _state.value = _state.value.copy(settings = r.value, error = null)
                        is Result.Failure -> _state.value = _state.value.copy(error = r.error)
                    }
                }
        }
    }

    fun save(url: String, user: String, password: String) {
        if (_state.value.working) return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            when (val r = configure.saveCredentials(url.trim(), user.trim(), password)) {
                is Result.Success -> _messages.value = "已保存 WebDAV 配置"
                is Result.Failure -> _messages.value = "保存失败：请检查填写"
            }
            _state.value = _state.value.copy(working = false)
        }
    }

    fun test(url: String, user: String, password: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            when (val r = configure.testConnection(url.trim(), user.trim(), password)) {
                is Result.Success -> _messages.value = "连接成功"
                is Result.Failure -> _messages.value = "连接失败"
            }
            _state.value = _state.value.copy(working = false)
        }
    }

    fun clear() {
        viewModelScope.launch {
            when (configure.clearCredentials()) {
                is Result.Success -> _messages.value = "已清除凭据"
                else -> _messages.value = "清除失败"
            }
        }
    }

    fun consumeMessage() { _messages.value = null }
}
