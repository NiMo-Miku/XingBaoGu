package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.enums.CategoryType
import kotlinx.coroutines.flow.Flow

public interface CategoryRepository {
    public fun observeParents(
        type: CategoryType? = null,
        includeHidden: Boolean = false,
    ): Flow<Result<List<ParentCategory>>>

    public fun observeChildren(parentId: Long, includeHidden: Boolean = false): Flow<Result<List<ChildCategory>>>

    public suspend fun saveParent(category: ParentCategory): Result<Long>
    public suspend fun saveChild(category: ChildCategory): Result<Long>
    public suspend fun setParentHidden(id: Long, hidden: Boolean): Result<Unit>
    public suspend fun setChildHidden(id: Long, hidden: Boolean): Result<Unit>
    public suspend fun reorderParents(type: CategoryType, orderedIds: List<Long>): Result<Unit>
    public suspend fun reorderChildren(parentId: Long, orderedIds: List<Long>): Result<Unit>
    public suspend fun parentHasReferences(id: Long): Result<Boolean>
    public suspend fun childHasReferences(id: Long): Result<Boolean>

    /** Rechecks references to the parent and its children atomically. */
    public suspend fun deleteParent(id: Long): Result<Unit>

    /** Rechecks references atomically. */
    public suspend fun deleteChild(id: Long): Result<Unit>
}
