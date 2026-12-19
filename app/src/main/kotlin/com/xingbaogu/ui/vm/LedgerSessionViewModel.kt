package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import com.xingbaogu.domain.usecase.settings.ManageReferenceDataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 会话级共享状态：当前账本 + 参考数据（分类 / 账户 / 标签）+ 一次性事件。
 * 各页面从这里取字典，避免每页重复订阅。
 */
@HiltViewModel
class LedgerSessionViewModel @Inject constructor(
    private val reference: ManageReferenceDataUseCase,
    private val device: DevicePreferencesRepository,
) : ViewModel() {

    data class Session(
        val books: List<AccountBook> = emptyList(),
        val parents: List<ParentCategory> = emptyList(),
        val children: List<ChildCategory> = emptyList(),
        val assets: List<Asset> = emptyList(),
        val tags: List<Tag> = emptyList(),
        val activeBookId: Long? = null,
        val loading: Boolean = true,
        val error: AppError? = null,
    ) {
        val activeBook: AccountBook? get() = books.firstOrNull { it.id == activeBookId } ?: books.firstOrNull()
        fun childrenOf(parentId: Long): List<ChildCategory> = children.filter { it.parentId == parentId }
        fun asset(id: Long): Asset? = assets.firstOrNull { it.id == id }
        fun parent(id: Long): ParentCategory? = parents.firstOrNull { it.id == id }
        fun child(id: Long): ChildCategory? = children.firstOrNull { it.id == id }
        fun assetName(id: Long): String = asset(id)?.name ?: "未知账户"
    }

    private val _state = MutableStateFlow(Session())
    val state: StateFlow<Session> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    init {
        reload()
    }

    fun notify(message: String) {
        _events.tryEmit(message)
    }

    fun reload() {
        viewModelScope.launch {
            val booksFlow = reference.observeBooks()
            val parentsFlow = reference.observeParents()
            val tagsFlow = reference.observeTags()
            val deviceFlow = device.observe().catch { emit(Result.Failure(AppError.STORAGE)) }
            combine(booksFlow, parentsFlow, tagsFlow, deviceFlow) { b, p, t, d ->
                val books = (b as? Result.Success)?.value ?: emptyList()
                val parents = (p as? Result.Success)?.value ?: emptyList()
                val tags = (t as? Result.Success)?.value ?: emptyList()
                val savedBookId = (d as? Result.Success)?.value?.activeBookId
                val active = books.firstOrNull { it.id == savedBookId }?.id ?: books.firstOrNull()?.id
                val bookId = active ?: 0L
                val assets = if (bookId > 0) {
                    val a = reference.observeAssets(bookId).first()
                    (a as? Result.Success)?.value ?: emptyList()
                } else emptyList()
                Session(books, parents, _state.value.children, assets, tags, active, loading = false,
                    error = (b as? Result.Failure)?.error)
            }.catch { emit(Session(loading = false, error = AppError.STORAGE)) }
                .collect { session ->
                    _state.value = session
                    refreshChildren(session)
                }
        }
    }

    /** 重新拉取所有父分类下的子分类（参考数据变更后调用）。 */
    fun refreshChildren(session: Session = _state.value) {
        viewModelScope.launch {
            val all = mutableListOf<ChildCategory>()
            session.parents.forEach { parent ->
                val r = reference.observeChildren(parent.id, includeHidden = true).first()
                if (r is Result.Success) all.addAll(r.value)
            }
            _state.value = _state.value.copy(children = all)
        }
    }

    fun selectBook(id: Long) {
        viewModelScope.launch {
            device.update { it.copy(activeBookId = id) }
            val assets = (reference.observeAssets(id).first() as? Result.Success)?.value ?: emptyList()
            _state.value = _state.value.copy(activeBookId = id, assets = assets)
        }
    }

    fun afterReferenceChange() {
        reload()
    }
}
