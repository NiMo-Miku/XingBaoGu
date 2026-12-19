package com.xingbaogu.core.database.repository

import androidx.room.withTransaction
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.habit.HabitEntry
import com.xingbaogu.domain.repository.HabitRepository
import kotlinx.coroutines.flow.Flow

internal class RoomHabitRepository(private val db: XingbaoguDatabase) : HabitRepository {
    private val dao = db.habitDao()

    override suspend fun listCategoryHabits(childCategoryId: Long) =
        Result.Success(dao.categoryHistory(childCategoryId).map { it.toModel() })

    override suspend fun listTransferHabits(fromAssetId: Long?) =
        Result.Success(dao.transferHistory(fromAssetId).map { it.toModel() })

    override fun observeHabits(): Flow<Result<List<HabitEntry>>> =
        db.observeRows("category_account_habit", "transfer_habit", "child_category", "asset") {
            db.withTransaction {
                dao.allCategoryHabits().map { HabitEntry.CategoryAccount(it.habit.toModel(), it.categoryName, it.assetName) } +
                    dao.allTransferHabits().map { HabitEntry.Transfer(it.habit.toModel(), it.fromAssetName, it.toAssetName) }
            }
        }

    override suspend fun deleteCategoryHabit(categoryId: Long, assetId: Long): Result<Unit> {
        dao.deleteCategoryHabit(categoryId, assetId)
        return Result.Success(Unit)
    }

    override suspend fun deleteTransferHabit(fromAssetId: Long, toAssetId: Long): Result<Unit> {
        dao.deleteTransferHabit(fromAssetId, toAssetId)
        return Result.Success(Unit)
    }
}
