package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.flatMap
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class BookManageViewModel @Inject constructor(
    private val reference: ManageReferenceDataUseCase,
    private val device: DevicePreferencesRepository,
) : ViewModel() {
    data class Editor(val bookId: Long? = null, val name: String = "", val error: String? = null)

    data class UiState(
        val books: List<AccountBook> = emptyList(),
        val loading: Boolean = true,
        val error: AppError? = null,
        val writing: Boolean = false,
        val editor: Editor? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        viewModelScope.launch {
            reference.observeBooks(includeHidden = true).collect { result ->
                _state.update {
                    when (result) {
                        is Result.Success -> it.copy(books = result.value, loading = false, error = null)
                        is Result.Failure -> it.copy(loading = false, error = result.error)
                    }
                }
            }
        }
    }

    fun openEditor(book: AccountBook? = null) {
        if (!_state.value.writing) _state.update { it.copy(editor = Editor(book?.id, book?.name.orEmpty())) }
    }

    fun closeEditor() {
        if (!_state.value.writing) _state.update { it.copy(editor = null) }
    }

    fun editName(name: String) {
        if (!_state.value.writing) _state.update { it.copy(editor = it.editor?.copy(name = name, error = null)) }
    }

    fun save() {
        val current = _state.value
        val editor = current.editor ?: return
        val name = editor.name.trim()
        if (current.writing || name.isEmpty()) return
        val existing = current.books.firstOrNull { it.id == editor.bookId }
        if (editor.bookId != null && existing == null) {
            _state.update { it.copy(editor = editor.copy(error = "账本已不存在")) }
            return
        }
        val now = System.currentTimeMillis()
        val lastPosition = current.books.lastOrNull()?.positionWeight ?: -1
        val book = existing?.copy(name = name, updateTime = now) ?: AccountBook(
            name = name,
            positionWeight = lastPosition.coerceAtMost(Int.MAX_VALUE - 1) + 1,
            createTime = now,
            updateTime = now,
        )
        write {
            when (val result = reference.saveBook(book)) {
                is Result.Success -> {
                    _state.update { it.copy(editor = null) }
                    _messages.send(if (existing == null) "已新增账本" else "已重命名")
                }
                is Result.Failure -> _state.update { it.copy(editor = editor.copy(error = result.error.message())) }
            }
        }
    }

    fun selectBook(id: Long) = write {
        if (_state.value.books.none { it.id == id && !it.hide }) {
            _messages.send("该账本已无法切换")
            return@write
        }
        when (val result = device.update { it.copy(activeBookId = id) }) {
            is Result.Success -> _messages.send("已切换账本")
            is Result.Failure -> _messages.send("切换失败，${result.error.message()}")
        }
    }

    fun deleteBook(id: Long) = write {
        val result = reference.bookHasReferences(id).flatMap { referenced ->
            if (referenced) Result.Failure(AppError.CONFLICT) else reference.deleteBook(id)
        }
        _messages.send(
            when (result) {
                is Result.Success -> "已删除账本"
                is Result.Failure -> if (result.error == AppError.CONFLICT) {
                    "账本已有账单、账户或其他关联数据，无法删除"
                } else "删除失败，${result.error.message()}"
            },
        )
    }

    private fun write(action: suspend () -> Unit) {
        if (_state.value.writing) return
        _state.update { it.copy(writing = true) }
        viewModelScope.launch {
            try {
                action()
            } finally {
                _state.update { it.copy(writing = false) }
            }
        }
    }
}
