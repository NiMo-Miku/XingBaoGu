package com.xingbaogu.core.database.mapper

import com.xingbaogu.core.database.entity.CategoryAccountHabitEntity
import com.xingbaogu.core.database.entity.TransferHabitEntity
import com.xingbaogu.core.model.habit.CategoryAccountHabit
import com.xingbaogu.core.model.habit.TransferHabit

internal fun CategoryAccountHabitEntity.toModel(): CategoryAccountHabit = CategoryAccountHabit(
    categoryId = categoryId,
    assetId = assetId,
    useCount = useCount,
    lastUsedAt = lastUsedAt,
    decayedScore = decayedScore,
    updatedAt = updatedAt,
)

internal fun CategoryAccountHabit.toEntity(): CategoryAccountHabitEntity = CategoryAccountHabitEntity(
    categoryId = categoryId,
    assetId = assetId,
    useCount = useCount,
    lastUsedAt = lastUsedAt,
    decayedScore = decayedScore,
    updatedAt = updatedAt,
)

internal fun TransferHabitEntity.toModel(): TransferHabit = TransferHabit(
    fromAssetId = fromAssetId,
    toAssetId = toAssetId,
    useCount = useCount,
    lastUsedAt = lastUsedAt,
    decayedScore = decayedScore,
    updatedAt = updatedAt,
)

internal fun TransferHabit.toEntity(): TransferHabitEntity = TransferHabitEntity(
    fromAssetId = fromAssetId,
    toAssetId = toAssetId,
    useCount = useCount,
    lastUsedAt = lastUsedAt,
    decayedScore = decayedScore,
    updatedAt = updatedAt,
)
