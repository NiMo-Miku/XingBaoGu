package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.backup.ImportPreview
import com.xingbaogu.domain.usecase.backup.ImportExportUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 导入导出：CSV 导出 + 导入预览/确认。 */
@HiltViewModel
class ImportExportViewModel @Inject constructor(
    private val importExport: ImportExportUseCase,
) : ViewModel() {

    data class UiState(
        val preview: ImportPreview? = null,
        val working: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    fun exportCsv(bookId: Long, documentId: String) {
        if (bookId <= 0) { _messages.value = "请先选择账本"; return }
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            when (importExport.export(bookId, documentId)) {
                is Result.Success -> _messages.value = "已导出 CSV"
                is Result.Failure -> _messages.value = "导出失败"
            }
            _state.value = _state.value.copy(working = false)
        }
    }

    fun previewImport(documentId: String) {
        if (_state.value.working || _state.value.preview != null) return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            when (val r = importExport.preview(documentId)) {
                is Result.Success -> {
                    _state.value = _state.value.copy(preview = r.value, working = false)
                    _messages.value = "可导入 ${r.value.importableCount} 条，跳过 ${r.value.skippedCount} 条"
                }
                is Result.Failure -> {
                    _state.value = _state.value.copy(working = false)
                    _messages.value = when (r.error) {
                        AppError.UNSUPPORTED_FORMAT -> "无法识别表头或文件过大，请选择含日期和金额的 CSV、XLS 或 XLSX"
                        AppError.CONFLICT -> "存在同名账户或分类，请先区分名称后重试"
                        else -> "无法读取账单，请检查文件是否完整、未加密"
                    }
                }
            }
        }
    }

    fun confirmImport() {
        if (_state.value.working || _state.value.preview?.importableCount == 0) return
        val token = _state.value.preview?.token ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            when (val r = importExport.confirm(token)) {
                is Result.Success -> {
                    _state.value = UiState()
                    _messages.value = "已导入 ${r.value.importedCount} 条"
                }
                is Result.Failure -> _messages.value = "导入失败"
            }
            _state.value = _state.value.copy(working = false)
        }
    }

    fun cancelImport() {
        val token = _state.value.preview?.token ?: return
        viewModelScope.launch {
            importExport.cancel(token)
            _state.value = UiState()
        }
    }

    fun consumeMessage() { _messages.value = null }
}
