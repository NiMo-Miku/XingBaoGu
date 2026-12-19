package com.xingbaogu.core.database.repository

import androidx.room.invalidationTrackerFlow
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.dao.TagDao
import com.xingbaogu.core.database.entity.TagEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal fun <T> XingbaoguDatabase.observeRows(vararg tables: String, read: suspend () -> T): Flow<Result<T>> =
    invalidationTrackerFlow(*tables).map { Result.Success(read()) }.distinctUntilChanged()

// Keep IN clauses below SQLite's bind limit on API 26. A page may contain many different tags.
internal suspend fun TagDao.resolveIds(ids: List<Long>): List<TagEntity> =
    ids.distinct().chunked(900).flatMap { getByIds(it) }

internal class ReferenceConflict : Exception()

internal suspend fun <T> referenceResult(block: suspend () -> T): Result<T> = resultOf({ failure ->
    when (failure) {
        is ReferenceConflict -> AppError.CONFLICT
        is IllegalArgumentException -> AppError.VALIDATION
        else -> AppError.STORAGE
    }
}) { block() }
