package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Tag
import com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** 标签管理：列出、新增、改名和删除（有引用时拒绝删除）。 */
@HiltViewModel
class TagManageViewModel @Inject constructor(
    private val manageReference: ManageReferenceDataUseCase,
) : ViewModel() {

    data class UiState(
        val tags: List<Tag> = emptyList(),
        val loading: Boolean = true,
        val error: AppError? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    init { observe() }

    private fun observe() {
        viewModelScope.launch {
            manageReference.observeTags()
                .catch { emit(Result.Failure(AppError.STORAGE)) }
                .collect { r ->
                    when (r) {
                        is Result.Success -> _state.value = _state.value.copy(tags = r.value, loading = false, error = null)
                        is Result.Failure -> _state.value = _state.value.copy(loading = false, error = r.error)
                    }
                }
        }
    }

    fun add(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) { _messages.value = "标签名不能为空"; return }
        viewModelScope.launch {
            val tag = Tag(
                id = 0L,
                name = trimmed,
                color = 0,
                positionWeight = _state.value.tags.size,
                updateTime = System.currentTimeMillis(),
            )
            when (val r = manageReference.saveTag(tag)) {
                is Result.Success -> _messages.value = "已添加"
                is Result.Failure -> _messages.value = "添加失败"
            }
        }
    }

    fun rename(tag: Tag, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) { _messages.value = "标签名不能为空"; return }
        viewModelScope.launch {
            when (manageReference.saveTag(tag.copy(name = trimmed, updateTime = System.currentTimeMillis()))) {
                is Result.Success -> _messages.value = "已修改"
                is Result.Failure -> _messages.value = "修改失败"
            }
        }
    }

    fun delete(tag: Tag) {
        viewModelScope.launch {
            when (val ref = manageReference.tagHasReferences(tag.id)) {
                is Result.Success -> if (ref.value) { _messages.value = "该标签已被账单引用，不能删除"; return@launch }
                is Result.Failure -> { _messages.value = "检查引用失败"; return@launch }
            }
            when (val r = manageReference.deleteTag(tag.id)) {
                is Result.Success -> _messages.value = "已删除"
                is Result.Failure -> _messages.value = "删除失败"
            }
        }
    }

    fun consumeMessage() { _messages.value = null }
}
