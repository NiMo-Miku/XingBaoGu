package com.xingbaogu.core.database.repository

import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.mapper.toEntity
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.Cycle
import com.xingbaogu.domain.repository.CycleRepository

internal class RoomCycleRepository(private val db: XingbaoguDatabase) : CycleRepository {
    private val dao = db.cycleDao()

    override fun observeCycles(bookId: Long) = db.observeRows("cycle") {
        dao.list(bookId).map { it.toModel() }
    }

    override suspend fun listDue(throughTime: Long) = referenceResult {
        dao.listDue(throughTime).map { it.toModel() }
    }

    override suspend fun save(cycle: Cycle) = referenceResult {
        require(cycle.id >= 0 && cycle.amount > 0.0 && cycle.rule.isNotBlank())
        val row = cycle.toEntity()
        if (row.id == 0L) dao.insert(row) else {
            if (dao.update(row) != 1) throw ReferenceConflict()
            row.id
        }
    }

    override suspend fun delete(id: Long) = referenceResult {
        require(id > 0)
        dao.deleteById(id)
        Unit
    }
}
