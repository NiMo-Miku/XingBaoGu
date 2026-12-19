package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Tag
import kotlinx.coroutines.flow.Flow

public interface TagRepository {
    public fun observeTags(): Flow<Result<List<Tag>>>
    public suspend fun save(tag: Tag): Result<Long>
    public suspend fun reorder(orderedIds: List<Long>): Result<Unit>
    public suspend fun hasReferences(id: Long): Result<Boolean>

    /** Rechecks bill and transfer references atomically before deletion. */
    public suspend fun delete(id: Long): Result<Unit>
}
