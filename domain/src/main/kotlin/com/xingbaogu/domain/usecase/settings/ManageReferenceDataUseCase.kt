package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.domain.repository.AssetRepository
import com.xingbaogu.domain.repository.BookRepository
import com.xingbaogu.domain.repository.CategoryRepository
import com.xingbaogu.domain.repository.TagRepository
import com.xingbaogu.domain.usecase.ledgerCall
import com.xingbaogu.domain.usecase.ledgerFlow
import com.xingbaogu.domain.usecase.requireValue
import kotlinx.coroutines.flow.Flow

public class ManageReferenceDataUseCase(
    private val books: BookRepository,
    private val categories: CategoryRepository,
    private val tags: TagRepository,
    private val assets: AssetRepository,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    public fun observeBooks(includeHidden: Boolean = false): Flow<Result<List<AccountBook>>> =
        dispatchers.ledgerFlow { books.observeBooks(includeHidden) }

    public fun observeParents(type: CategoryType? = null, includeHidden: Boolean = false): Flow<Result<List<ParentCategory>>> =
        dispatchers.ledgerFlow { categories.observeParents(type, includeHidden) }

    public fun observeChildren(parentId: Long, includeHidden: Boolean = false): Flow<Result<List<ChildCategory>>> =
        dispatchers.ledgerFlow { require(parentId > 0); categories.observeChildren(parentId, includeHidden) }

    public fun observeTags(): Flow<Result<List<Tag>>> = dispatchers.ledgerFlow(tags::observeTags)

    public fun observeAssets(bookId: Long, includeHidden: Boolean = false): Flow<Result<List<Asset>>> =
        dispatchers.ledgerFlow { require(bookId > 0); assets.observeAssets(bookId, includeHidden) }

    public suspend fun saveBook(book: AccountBook): Result<Long> = named(book.id, book.name) { books.save(book) }
    public suspend fun saveParent(category: ParentCategory): Result<Long> =
        named(category.id, category.name) { categories.saveParent(category) }
    public suspend fun saveChild(category: ChildCategory): Result<Long> =
        named(category.id, category.name) { require(category.parentId > 0); categories.saveChild(category) }
    public suspend fun saveTag(tag: Tag): Result<Long> = named(tag.id, tag.name) { tags.save(tag) }
    public suspend fun saveAsset(asset: Asset): Result<Long> = named(asset.id, asset.name) {
        require(asset.bookId > 0 && asset.currency.isNotBlank())
        assets.save(asset)
    }

    public suspend fun setBookHidden(id: Long, hidden: Boolean): Result<Unit> = byId(id) { books.setHidden(id, hidden) }
    public suspend fun setParentHidden(id: Long, hidden: Boolean): Result<Unit> = byId(id) { categories.setParentHidden(id, hidden) }
    public suspend fun setChildHidden(id: Long, hidden: Boolean): Result<Unit> = byId(id) { categories.setChildHidden(id, hidden) }
    public suspend fun setAssetHidden(id: Long, hidden: Boolean): Result<Unit> = byId(id) { assets.setHidden(id, hidden) }
    public suspend fun setAssetBalance(id: Long, balance: Double, updatedAt: Long): Result<Unit> = byId(id) {
        require(balance.isFinite())
        assets.setBalance(id, balance, updatedAt)
    }

    public suspend fun reorderBooks(ids: List<Long>): Result<Unit> = ordered(ids) { books.reorder(it) }
    public suspend fun reorderParents(type: CategoryType, ids: List<Long>): Result<Unit> = ordered(ids) {
        categories.reorderParents(type, it)
    }
    public suspend fun reorderChildren(parentId: Long, ids: List<Long>): Result<Unit> = ordered(ids) {
        require(parentId > 0)
        categories.reorderChildren(parentId, it)
    }
    public suspend fun reorderTags(ids: List<Long>): Result<Unit> = ordered(ids) { tags.reorder(it) }
    public suspend fun reorderAssets(bookId: Long, ids: List<Long>): Result<Unit> = ordered(ids) {
        require(bookId > 0)
        assets.reorder(bookId, it)
    }

    public suspend fun bookHasReferences(id: Long): Result<Boolean> = byId(id) { books.hasReferences(id) }
    public suspend fun parentHasReferences(id: Long): Result<Boolean> = byId(id) { categories.parentHasReferences(id) }
    public suspend fun childHasReferences(id: Long): Result<Boolean> = byId(id) { categories.childHasReferences(id) }
    public suspend fun tagHasReferences(id: Long): Result<Boolean> = byId(id) { tags.hasReferences(id) }
    public suspend fun assetHasReferences(id: Long): Result<Boolean> = byId(id) { assets.hasReferences(id) }

    public suspend fun deleteBook(id: Long): Result<Unit> = byId(id) { books.delete(id) }
    public suspend fun deleteParent(id: Long): Result<Unit> = byId(id) { categories.deleteParent(id) }
    public suspend fun deleteChild(id: Long): Result<Unit> = byId(id) { categories.deleteChild(id) }
    public suspend fun deleteTag(id: Long): Result<Unit> = byId(id) { tags.delete(id) }
    public suspend fun deleteAsset(id: Long): Result<Unit> = byId(id) { assets.delete(id) }

    private suspend fun <T> named(id: Long, name: String, block: suspend () -> Result<T>): Result<T> = dispatchers.ledgerCall {
        require(id >= 0 && name.isNotBlank())
        block().requireValue()
    }

    private suspend fun <T> byId(id: Long, block: suspend () -> Result<T>): Result<T> = dispatchers.ledgerCall {
        require(id > 0)
        block().requireValue()
    }

    private suspend fun ordered(ids: List<Long>, block: suspend (List<Long>) -> Result<Unit>): Result<Unit> {
        val snapshot = ids.toList()
        return dispatchers.ledgerCall {
            require(snapshot.all { it > 0 } && snapshot.toSet().size == snapshot.size)
            block(snapshot).requireValue()
        }
    }
}
