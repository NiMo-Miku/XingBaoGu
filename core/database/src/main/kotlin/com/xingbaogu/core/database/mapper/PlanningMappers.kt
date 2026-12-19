package com.xingbaogu.core.database.mapper

import com.xingbaogu.core.database.entity.BudgetEntity
import com.xingbaogu.core.database.entity.CycleEntity
import com.xingbaogu.core.database.entity.SubscriptionEntity
import com.xingbaogu.core.model.Budget
import com.xingbaogu.core.model.Cycle
import com.xingbaogu.core.model.Subscription
import com.xingbaogu.core.model.enums.BillType

internal fun BudgetEntity.toModel(): Budget = Budget(
    id = id,
    bookId = bookId,
    type = type,
    categoryId = categoryId,
    amount = amount,
    month = month,
    carryOver = carryOver,
    updateTime = updateTime,
)

internal fun Budget.toEntity(): BudgetEntity = BudgetEntity(
    id = id,
    bookId = bookId,
    type = type,
    categoryId = categoryId,
    amount = amount,
    month = month,
    carryOver = carryOver,
    updateTime = updateTime,
)

internal fun CycleEntity.toModel(): Cycle = Cycle(
    id = id,
    bookId = bookId,
    type = BillType.fromCode(type),
    amount = amount,
    assetId = assetId,
    parentCategoryId = parentCategoryId,
    childCategoryId = childCategoryId,
    remark = remark,
    rule = rule,
    nextTime = nextTime,
    enabled = enabled,
    autoCreate = autoCreate,
    updateTime = updateTime,
)

internal fun Cycle.toEntity(): CycleEntity = CycleEntity(
    id = id,
    bookId = bookId,
    type = type.code,
    amount = amount,
    assetId = assetId,
    parentCategoryId = parentCategoryId,
    childCategoryId = childCategoryId,
    remark = remark,
    rule = rule,
    nextTime = nextTime,
    enabled = enabled,
    autoCreate = autoCreate,
    updateTime = updateTime,
)

internal fun SubscriptionEntity.toModel(): Subscription = Subscription(
    id = id,
    name = name,
    amount = amount,
    cycleDays = cycleDays,
    assetId = assetId,
    categoryId = categoryId,
    lastBillTime = lastBillTime,
    nextExpectTime = nextExpectTime,
    confidence = confidence,
    ignored = ignored,
    updateTime = updateTime,
)

internal fun Subscription.toEntity(): SubscriptionEntity = SubscriptionEntity(
    id = id,
    name = name,
    amount = amount,
    cycleDays = cycleDays,
    assetId = assetId,
    categoryId = categoryId,
    lastBillTime = lastBillTime,
    nextExpectTime = nextExpectTime,
    confidence = confidence,
    ignored = ignored,
    updateTime = updateTime,
)
