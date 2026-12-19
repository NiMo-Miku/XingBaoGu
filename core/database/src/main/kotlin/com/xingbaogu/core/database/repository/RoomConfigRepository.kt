package com.xingbaogu.core.database.repository

import androidx.room.withTransaction
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.mapper.toEntity
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.Config
import com.xingbaogu.domain.repository.ConfigRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class RoomConfigRepository(
    private val db: XingbaoguDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) : ConfigRepository {
    private val dao = db.configDao()

    override fun observe(): Flow<Result<Config>> = dao.observe().map {
        Result.Success(it?.toModel() ?: defaultConfig)
    }.distinctUntilChanged()

    override suspend fun get(): Result<Config> = Result.Success(dao.get()?.toModel() ?: defaultConfig)

    override suspend fun update(transform: (Config) -> Config): Result<Config> = Result.Success(db.withTransaction {
        val timestamp = now()
        val current = dao.get()?.toModel() ?: defaultConfig.copy(firstLaunchTime = timestamp)
        val updated = transform(current).copy(id = 1L, firstLaunchTime = current.firstLaunchTime, updateTime = timestamp)
        dao.save(updated.toEntity())
        updated
    })
}

private val defaultConfig = Config(firstLaunchTime = 0L, updateTime = 0L)
