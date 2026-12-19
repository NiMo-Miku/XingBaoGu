package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.backup.BackupLocation
import com.xingbaogu.domain.usecase.backup.BackupUseCase
import com.xingbaogu.domain.usecase.backup.ListBackupsUseCase
import com.xingbaogu.domain.usecase.backup.RestoreUseCase
import com.xingbaogu.core.model.backup.RestorePreview
import com.xingbaogu.core.model.backup.RestoreToken
import com.xingbaogu.domain.repository.DocumentGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 备份与恢复：创建本地备份、列出、删除。 */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backup: BackupUseCase,
    private val listBackups: ListBackupsUseCase,
    private val restore: RestoreUseCase,
    private val documents: DocumentGateway,
) : ViewModel() {

    data class UiState(
        val entries: List<BackupEntry> = emptyList(),
        val loading: Boolean = true,
        val working: Boolean = false,
        val location: BackupLocation = BackupLocation.LOCAL,
        val restorePreview: RestorePreview? = null,
        val restoreCompleted: Boolean = false,
        val cleared: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            val current = _state.value
            _state.value = current.copy(loading = true)
            when (val r = listBackups(current.location)) {
                is Result.Success -> _state.value = _state.value.copy(entries = r.value, loading = false)
                is Result.Failure -> { _state.value = _state.value.copy(loading = false); _messages.value = "读取备份列表失败" }
            }
        }
    }

    fun create() {
        if (_state.value.working) return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            when (val r = backup(_state.value.location)) {
                is Result.Success -> { _messages.value = "备份完成：${r.value.name}"; refresh() }
                is Result.Failure -> _messages.value = "备份失败"
            }
            _state.value = _state.value.copy(working = false)
        }
    }

    fun previewRestore(documentId: String, name: String) {
        if (_state.value.working) return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true, restorePreview = null)
            val safeName = name.substringAfterLast('/').substringAfterLast('\\').takeIf(String::isNotBlank) ?: "backup.zip"
            when (val result = restore.previewDocument(documentId, safeName, documents)) {
                is Result.Success -> _state.value = _state.value.copy(working = false, restorePreview = result.value)
                is Result.Failure -> {
                    _state.value = _state.value.copy(working = false)
                    _messages.value = "备份文件无效或无法读取"
                }
            }
        }
    }

    fun confirmRestore() {
        val token: RestoreToken = _state.value.restorePreview?.token ?: return
        if (_state.value.working) return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            when (restore.confirm(token)) {
                is Result.Success -> {
                    _state.value = _state.value.copy(working = false, restorePreview = null, restoreCompleted = true)
                    _messages.value = "恢复完成，请重新载入账本"
                }
                is Result.Failure -> {
                    _state.value = _state.value.copy(working = false)
                    _messages.value = "恢复失败，当前数据未更改"
                }
            }
        }
    }

    fun cancelRestore() {
        val token = _state.value.restorePreview?.token ?: return
        viewModelScope.launch {
            restore.cancel(token)
            _state.value = _state.value.copy(restorePreview = null)
        }
    }

    fun clearLedger() {
        val state = _state.value
        if (state.working || state.loading || state.restorePreview != null) return
        _state.value = state.copy(working = true)
        viewModelScope.launch {
            val success = restore.clearLedger() is Result.Success
            _state.value = _state.value.copy(working = false, cleared = success)
            _messages.value = if (success) "已清空本机记账数据" else "删除失败，请重试"
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(restoreCompleted = false, cleared = false)
        _messages.value = null
    }
}
