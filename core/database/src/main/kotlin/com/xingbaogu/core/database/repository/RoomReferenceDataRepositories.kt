package com.xingbaogu.core.database.repository

import androidx.room.withTransaction
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.mapper.toEntity
import com.xingbaogu.core.database.mapper.toModel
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
import java.time.Instant
import java.time.ZoneId

internal class RoomBookRepository(private val db: XingbaoguDatabase) : BookRepository {
    private val dao = db.bookDao()

    override fun observeBooks(includeHidden: Boolean) = db.observeRows("account_book") {
        dao.list(includeHidden).map { it.toModel() }
    }

    override suspend fun save(book: AccountBook) = db.referenceWrite {
        val row = book.toEntity().copy(legacyUserId = 0)
        saveRow(book.id, { dao.insert(row) }) { dao.update(row.copy(createTime = dao.getById(book.id).existing().createTime)) }
    }

    override suspend fun setHidden(id: Long, hidden: Boolean) = db.referenceWrite {
        changed(dao.update(dao.getById(id).existing().copy(hide = hidden)))
    }

    override suspend fun reorder(orderedIds: List<Long>) = db.referenceWrite {
        reorderRows(orderedIds, dao.list(includeHidden = true), { it.id }, { it.positionWeight }) { row, position ->
            changed(dao.update(row.copy(positionWeight = position)))
        }
    }

    override suspend fun hasReferences(id: Long) = referenceResult { dao.hasReferences(id) }
    override suspend fun delete(id: Long) = db.referenceWrite { deleteUnused(dao.hasReferences(id)) { dao.deleteById(id) } }
}

internal class RoomCategoryRepository(private val db: XingbaoguDatabase) : CategoryRepository {
    private val dao = db.categoryDao()

    override fun observeParents(type: CategoryType?, includeHidden: Boolean) = db.observeRows("parent_category") {
        dao.listParents(type?.code, includeHidden).map { it.toModel() }
    }

    override fun observeChildren(parentId: Long, includeHidden: Boolean) = db.observeRows("child_category", "parent_category") {
        dao.listChildren(parentId = parentId, includeHidden = includeHidden).map { it.toModel() }
    }

    override suspend fun saveParent(category: ParentCategory) = db.referenceWrite {
        val row = category.toEntity()
        saveRow(category.id, { dao.insertParent(row) }) {
            val previous = dao.getParent(row.id).existing()
            if (previous.type != row.type && dao.parentHasReferences(row.id)) throw ReferenceConflict()
            dao.updateParent(row)
        }
    }

    override suspend fun saveChild(category: ChildCategory) = db.referenceWrite {
        val row = category.toEntity()
        saveRow(category.id, { dao.insertChild(row) }) {
            val previous = dao.getChild(row.id).existing()
            if ((previous.parentId != row.parentId || previous.type != row.type) && dao.childHasReferences(row.id)) {
                throw ReferenceConflict()
            }
            dao.updateChild(row)
        }
    }

    override suspend fun setParentHidden(id: Long, hidden: Boolean) = db.referenceWrite {
        changed(dao.updateParent(dao.getParent(id).existing().copy(hide = hidden)))
    }

    override suspend fun setChildHidden(id: Long, hidden: Boolean) = db.referenceWrite {
        changed(dao.updateChild(dao.getChild(id).existing().copy(hide = hidden)))
    }

    override suspend fun reorderParents(type: CategoryType, orderedIds: List<Long>) = db.referenceWrite {
        reorderRows(orderedIds, dao.listParents(type.code, includeHidden = true), { it.id }, { it.positionWeight }) { row, position ->
            changed(dao.updateParent(row.copy(positionWeight = position)))
        }
    }

    override suspend fun reorderChildren(parentId: Long, orderedIds: List<Long>) = db.referenceWrite {
        reorderRows(orderedIds, dao.listChildren(parentId, includeHidden = true), { it.id }, { it.positionWeight }) { row, position ->
            changed(dao.updateChild(row.copy(positionWeight = position)))
        }
    }

    override suspend fun parentHasReferences(id: Long) = referenceResult { dao.parentHasReferences(id) }
    override suspend fun childHasReferences(id: Long) = referenceResult { dao.childHasReferences(id) }
    override suspend fun deleteParent(id: Long) = db.referenceWrite { deleteUnused(dao.parentHasReferences(id)) { dao.deleteParent(id) } }
    override suspend fun deleteChild(id: Long) = db.referenceWrite { deleteUnused(dao.childHasReferences(id)) { dao.deleteChild(id) } }
}

internal class RoomTagRepository(private val db: XingbaoguDatabase) : TagRepository {
    private val dao = db.tagDao()

    override fun observeTags() = db.observeRows("tag") { dao.list().map { it.toModel() } }
    override suspend fun save(tag: Tag) = db.referenceWrite {
        val row = tag.toEntity()
        saveRow(row.id, { dao.insert(row) }) { dao.update(row) }
    }

    override suspend fun reorder(orderedIds: List<Long>) = db.referenceWrite {
        reorderRows(orderedIds, dao.list(), { it.id }, { it.positionWeight }) { row, position ->
            changed(dao.update(row.copy(positionWeight = position)))
        }
    }

    override suspend fun hasReferences(id: Long) = referenceResult { dao.hasReferences(id) }
    override suspend fun delete(id: Long) = db.referenceWrite { deleteUnused(dao.hasReferences(id)) { dao.deleteById(id) } }
}

internal class RoomAssetRepository(
    private val db: XingbaoguDatabase,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) : AssetRepository {
    private val dao = db.assetDao()

    override fun observeAssets(bookId: Long, includeHidden: Boolean) = db.observeRows("asset") { assets(bookId, includeHidden) }
    override fun observeAsset(id: Long) = db.observeRows("asset") { dao.getById(id)?.toModel() }
    override suspend fun getAsset(id: Long) = referenceResult { dao.getById(id)?.toModel() }
    override suspend fun listAssets(bookId: Long, includeHidden: Boolean) = referenceResult { assets(bookId, includeHidden) }

    private suspend fun assets(bookId: Long, includeHidden: Boolean) = dao.list(bookId, includeHidden).map { it.toModel() }

    override suspend fun save(asset: Asset) = db.referenceWrite {
        val row = asset.toEntity()
        db.bookDao().getById(row.bookId).existing()
        saveRow(row.id, { dao.insert(row) }) {
            val previous = dao.getById(row.id).existing()
            if (row.bookId != previous.bookId && dao.hasReferences(row.id)) throw ReferenceConflict()
            dao.update(row.copy(balance = previous.balance, createTime = previous.createTime))
        }
    }

    override suspend fun setBalance(id: Long, balance: Double, updatedAt: Long): Result<Unit> = db.referenceWrite {
        require(balance.isFinite())
        changed(dao.update(dao.getById(id).existing().copy(balance = balance, updateTime = updatedAt)))
        val income = db.assetIncomeDao()
        income.getForAsset(id)?.let { binding ->
            // Sync starts the day after lastSyncDate. Preserve posted history and skip days before this new balance.
            val previousDay = Instant.ofEpochMilli(updatedAt).atZone(zoneId).toLocalDate().minusDays(1).toString()
            changed(income.update(binding.copy(
                lastSyncDate = maxOf(previousDay, binding.lastSyncDate ?: previousDay),
                lastSyncTime = updatedAt, updateTime = updatedAt,
            )))
        }
        Unit
    }

    override suspend fun setHidden(id: Long, hidden: Boolean) = db.referenceWrite {
        changed(dao.update(dao.getById(id).existing().copy(hide = hidden)))
    }

    override suspend fun reorder(bookId: Long, orderedIds: List<Long>) = db.referenceWrite {
        reorderRows(orderedIds, dao.list(bookId, includeHidden = true), { it.id }, { it.positionWeight }) { row, position ->
            changed(dao.update(row.copy(positionWeight = position)))
        }
    }

    override suspend fun hasReferences(id: Long) = referenceResult { dao.hasReferences(id) }
    override suspend fun delete(id: Long) = db.referenceWrite { deleteUnused(dao.hasReferences(id)) { dao.deleteById(id) } }
}

private suspend fun <T> XingbaoguDatabase.referenceWrite(block: suspend () -> T) = referenceResult { withTransaction { block() } }

private fun <T : Any> T?.existing(): T = this ?: throw ReferenceConflict()

private fun changed(count: Int) {
    if (count != 1) throw ReferenceConflict()
}

private suspend fun saveRow(id: Long, insert: suspend () -> Long, update: suspend () -> Int): Long {
    require(id >= 0)
    if (id == 0L) return insert()
    changed(update())
    return id
}

private suspend fun deleteUnused(hasReferences: Boolean, delete: suspend () -> Int) {
    if (hasReferences) throw ReferenceConflict()
    changed(delete())
}

private suspend fun <T> reorderRows(
    ids: List<Long>, rows: List<T>, idOf: (T) -> Long, weightOf: (T) -> Int, update: suspend (T, Int) -> Unit,
) {
    val selected = ids.toSet()
    require(selected.size == ids.size && ids.all { it > 0 })
    if (ids.isEmpty()) return
    val byId = rows.associateBy(idOf)
    val requested = ids.map { byId[it].existing() }.iterator()
    // Reorder the supplied subset in place so callers can leave hidden rows out.
    rows.forEachIndexed { index, original ->
        val row = if (idOf(original) in selected) requested.next() else original
        if (weightOf(row) != index) update(row, index)
    }
}
