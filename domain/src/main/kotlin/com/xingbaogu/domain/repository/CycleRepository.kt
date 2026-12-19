package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Cycle
import kotlinx.coroutines.flow.Flow

public interface CycleRepository {
    public fun observeCycles(bookId: Long): Flow<Result<List<Cycle>>>

    /** Lists enabled cycles due at or before [throughTime]. Recheck before generating a bill. */
    public suspend fun listDue(throughTime: Long): Result<List<Cycle>>

    public suspend fun save(cycle: Cycle): Result<Long>
    public suspend fun delete(id: Long): Result<Unit>
}
