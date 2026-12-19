package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 分类管理：按支出/收入查看父+子分类，支持新增子分类、删除。 */
@HiltViewModel
class CategoryManageViewModel @Inject constructor(
    private val reference: ManageReferenceDataUseCase,
    private val migrate: com.xingbaogu.domain.usecase.settings.MigrateCategoryUseCase,
) : ViewModel() {

    data class UiState(
        val type: CategoryType = CategoryType.EXPENSE,
        val parents: List<ParentCategory> = emptyList(),
        val childrenByParent: Map<Long, List<ChildCategory>> = emptyMap(),
        val loading: Boolean = true,
        val error: AppError? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    fun bind() { load() }

    fun setType(t: CategoryType) { _state.value = _state.value.copy(type = t); load() }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = _state.value.parents.isEmpty(), error = null)
            when (val r = reference.observeParents(_state.value.type).first()) {
                is Result.Success -> {
                    val parents = r.value
                    val map = LinkedHashMap<Long, List<ChildCategory>>()
                    parents.forEach { p ->
                        map[p.id] = (reference.observeChildren(p.id).first() as? Result.Success)?.value ?: emptyList()
                    }
                    _state.value = _state.value.copy(parents = parents, childrenByParent = map, loading = false)
                }
                is Result.Failure -> _state.value = _state.value.copy(loading = false, error = r.error)
            }
        }
    }

    fun addChild(parentId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val parent = _state.value.parents.firstOrNull { it.id == parentId } ?: return@launch
            val child = ChildCategory(
                parentId = parentId, name = name.trim(), type = parent.type,
                positionWeight = (_state.value.childrenByParent[parentId]?.size ?: 0),
                updateTime = System.currentTimeMillis(),
            )
            when (val r = reference.saveChild(child)) {
                is Result.Success -> { _messages.tryEmit("已添加"); load() }
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }

    /** 把来源分类名下的记录批量迁移到目标分类。 */
    fun migrateCategory(fromParentId: Long, fromChildId: Long?, toParentId: Long, toChildId: Long?) {
        viewModelScope.launch {
            when (val r = migrate(fromParentId, fromChildId, toParentId, toChildId)) {
                is Result.Success -> _messages.tryEmit("已迁移")
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }

    fun deleteChild(id: Long) {
        viewModelScope.launch {
            when (val r = reference.deleteChild(id)) {
                is Result.Success -> { _messages.tryEmit("已删除"); load() }
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }

    fun addParent(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val parent = ParentCategory(
                name = trimmed, type = _state.value.type,
                positionWeight = _state.value.parents.size,
                updateTime = System.currentTimeMillis(),
            )
            when (val r = reference.saveParent(parent)) {
                is Result.Success -> { _messages.tryEmit("已添加一级分类"); load() }
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }

    fun deleteParent(id: Long) {
        viewModelScope.launch {
            when (val ref = reference.parentHasReferences(id)) {
                is Result.Success -> if (ref.value) { _messages.tryEmit("该分类已有账单引用，不能删除"); return@launch }
                is Result.Failure -> { _messages.tryEmit("检查引用失败"); return@launch }
            }
            when (val r = reference.deleteParent(id)) {
                is Result.Success -> { _messages.tryEmit("已删除一级分类"); load() }
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }
}
