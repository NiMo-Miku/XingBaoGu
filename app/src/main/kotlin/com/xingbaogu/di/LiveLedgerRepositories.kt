@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.xingbaogu.di

import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.core.model.bill.BillQuery
import com.xingbaogu.core.model.bill.LedgerCursor
import com.xingbaogu.core.model.bill.LedgerEntryId
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.core.database.repository.*
import com.xingbaogu.domain.repository.*
import javax.inject.Inject

internal class LiveBills @Inject constructor(room: LiveRoom) : BillRepository {
    private val live = LiveRepository<BillRepository>(room) { RoomBillRepository(it) }
    override suspend fun getPage(query: BillQuery, cursor: LedgerCursor?) = live.call { getPage(query, cursor) }
    override fun observeDetail(id: LedgerEntryId) = live.observe { observeDetail(id) }
}

internal class LiveLedger @Inject constructor(room: LiveRoom) : LedgerWriteRepository {
    private val live = LiveRepository<LedgerWriteRepository>(room) { RoomLedgerWriteRepository(it) }
    override suspend fun <T> inTransaction(block: suspend LedgerWriteScope.() -> T): T =
        live.call { inTransaction(block) }
}

internal class LiveBooks @Inject constructor(room: LiveRoom) : BookRepository {
    private val live = LiveRepository<BookRepository>(room) { RoomBookRepository(it) }
    override fun observeBooks(includeHidden: Boolean) = live.observe { observeBooks(includeHidden) }
    override suspend fun save(book: AccountBook) = live.call { save(book) }
    override suspend fun setHidden(id: Long, hidden: Boolean) = live.call { setHidden(id, hidden) }
    override suspend fun reorder(orderedIds: List<Long>) = live.call { reorder(orderedIds) }
    override suspend fun hasReferences(id: Long) = live.call { hasReferences(id) }
    override suspend fun delete(id: Long) = live.call { delete(id) }
}

internal class LiveCategories @Inject constructor(room: LiveRoom) : CategoryRepository {
    private val live = LiveRepository<CategoryRepository>(room) { RoomCategoryRepository(it) }
    override fun observeParents(type: CategoryType?, includeHidden: Boolean) =
        live.observe { observeParents(type, includeHidden) }
    override fun observeChildren(parentId: Long, includeHidden: Boolean) =
        live.observe { observeChildren(parentId, includeHidden) }
    override suspend fun saveParent(category: ParentCategory) = live.call { saveParent(category) }
    override suspend fun saveChild(category: ChildCategory) = live.call { saveChild(category) }
    override suspend fun setParentHidden(id: Long, hidden: Boolean) = live.call { setParentHidden(id, hidden) }
    override suspend fun setChildHidden(id: Long, hidden: Boolean) = live.call { setChildHidden(id, hidden) }
    override suspend fun reorderParents(type: CategoryType, orderedIds: List<Long>) =
        live.call { reorderParents(type, orderedIds) }
    override suspend fun reorderChildren(parentId: Long, orderedIds: List<Long>) =
        live.call { reorderChildren(parentId, orderedIds) }
    override suspend fun parentHasReferences(id: Long) = live.call { parentHasReferences(id) }
    override suspend fun childHasReferences(id: Long) = live.call { childHasReferences(id) }
    override suspend fun deleteParent(id: Long) = live.call { deleteParent(id) }
    override suspend fun deleteChild(id: Long) = live.call { deleteChild(id) }
}

internal class LiveTags @Inject constructor(room: LiveRoom) : TagRepository {
    private val live = LiveRepository<TagRepository>(room) { RoomTagRepository(it) }
    override fun observeTags() = live.observe { observeTags() }
    override suspend fun save(tag: Tag) = live.call { save(tag) }
    override suspend fun reorder(orderedIds: List<Long>) = live.call { reorder(orderedIds) }
    override suspend fun hasReferences(id: Long) = live.call { hasReferences(id) }
    override suspend fun delete(id: Long) = live.call { delete(id) }
}

internal class LiveAssets @Inject constructor(room: LiveRoom) : AssetRepository {
    private val live = LiveRepository<AssetRepository>(room) { RoomAssetRepository(it) }
    override fun observeAssets(bookId: Long, includeHidden: Boolean) = live.observe { observeAssets(bookId, includeHidden) }
    override fun observeAsset(id: Long) = live.observe { observeAsset(id) }
    override suspend fun getAsset(id: Long) = live.call { getAsset(id) }
    override suspend fun listAssets(bookId: Long, includeHidden: Boolean) = live.call { listAssets(bookId, includeHidden) }
    override suspend fun save(asset: Asset) = live.call { save(asset) }
    override suspend fun setBalance(id: Long, balance: Double, updatedAt: Long) =
        live.call { setBalance(id, balance, updatedAt) }
    override suspend fun setHidden(id: Long, hidden: Boolean) = live.call { setHidden(id, hidden) }
    override suspend fun reorder(bookId: Long, orderedIds: List<Long>) = live.call { reorder(bookId, orderedIds) }
    override suspend fun hasReferences(id: Long) = live.call { hasReferences(id) }
    override suspend fun delete(id: Long) = live.call { delete(id) }
}

internal class LiveHabits @Inject constructor(room: LiveRoom) : HabitRepository {
    private val live = LiveRepository<HabitRepository>(room) { RoomHabitRepository(it) }
    override suspend fun listCategoryHabits(childCategoryId: Long) = live.call { listCategoryHabits(childCategoryId) }
    override suspend fun listTransferHabits(fromAssetId: Long?) = live.call { listTransferHabits(fromAssetId) }
    override fun observeHabits() = live.observe { observeHabits() }
    override suspend fun deleteCategoryHabit(categoryId: Long, assetId: Long) =
        live.call { deleteCategoryHabit(categoryId, assetId) }
    override suspend fun deleteTransferHabit(fromAssetId: Long, toAssetId: Long) =
        live.call { deleteTransferHabit(fromAssetId, toAssetId) }
}
