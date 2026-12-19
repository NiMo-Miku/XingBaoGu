package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.habit.HabitEntry
import com.xingbaogu.domain.usecase.habit.ManageHabitsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** 我的习惯：观察惯性记忆条目并支持删除。 */
@HiltViewModel
class HabitViewModel @Inject constructor(
    private val manageHabits: ManageHabitsUseCase,
) : ViewModel() {

    data class UiState(
        val items: List<HabitEntry> = emptyList(),
        val loading: Boolean = true,
        val error: AppError? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    init {
        viewModelScope.launch {
            manageHabits.observe()
                .catch { emit(Result.Failure(AppError.STORAGE)) }
                .collect { r ->
                    when (r) {
                        is Result.Success -> _state.value = _state.value.copy(items = r.value, loading = false, error = null)
                        is Result.Failure -> _state.value = _state.value.copy(loading = false, error = r.error)
                    }
                }
        }
    }

    fun delete(entry: HabitEntry) {
        viewModelScope.launch {
            when (val r = manageHabits.delete(entry)) {
                is Result.Success -> _messages.value = "已删除该习惯"
                is Result.Failure -> _messages.value = "删除失败"
            }
        }
    }

    fun consumeMessage() { _messages.value = null }
}
