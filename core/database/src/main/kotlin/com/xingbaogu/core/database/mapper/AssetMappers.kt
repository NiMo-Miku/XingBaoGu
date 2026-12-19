package com.xingbaogu.core.database.mapper

import com.xingbaogu.core.database.entity.AssetEntity
import com.xingbaogu.core.database.entity.AssetHistoryEntity
import com.xingbaogu.core.database.entity.AssetIncomeEntity
import com.xingbaogu.core.database.entity.AssetInterestEntity
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.asset.AssetHistory
import com.xingbaogu.core.model.asset.AssetIncome
import com.xingbaogu.core.model.asset.AssetInterest
import com.xingbaogu.core.model.enums.AssetType

internal fun AssetEntity.toModel(): Asset = Asset(
    id = id,
    bookId = bookId,
    name = name,
    type = AssetType.fromCode(type),
    balance = balance,
    currency = currency,
    iconUrl = iconUrl,
    iconUrlNight = iconUrlNight,
    groupName = groupName,
    positionWeight = positionWeight,
    hide = hide,
    intoTotalAsset = intoTotalAsset,
    remark = remark,
    creditLimit = creditLimit,
    billDay = billDay,
    repayDay = repayDay,
    fixedDepositStart = fixedDepositStart,
    fixedDepositEnd = fixedDepositEnd,
    fixedDepositRate = fixedDepositRate,
    isInterestBearing = isInterestBearing,
    createTime = createTime,
    updateTime = updateTime,
    shortName = shortName,
    cardNumber = cardNumber,
)

internal fun Asset.toEntity(): AssetEntity = AssetEntity(
    id = id,
    bookId = bookId,
    name = name,
    type = type.code,
    balance = balance,
    currency = currency,
    iconUrl = iconUrl,
    iconUrlNight = iconUrlNight,
    groupName = groupName,
    positionWeight = positionWeight,
    hide = hide,
    intoTotalAsset = intoTotalAsset,
    remark = remark,
    creditLimit = creditLimit,
    billDay = billDay,
    repayDay = repayDay,
    fixedDepositStart = fixedDepositStart,
    fixedDepositEnd = fixedDepositEnd,
    fixedDepositRate = fixedDepositRate,
    isInterestBearing = isInterestBearing,
    createTime = createTime,
    updateTime = updateTime,
    shortName = shortName,
    cardNumber = cardNumber,
)

internal fun AssetIncomeEntity.toModel(): AssetIncome = AssetIncome(
    id = id,
    assetId = assetId,
    fundCode = fundCode,
    fundName = fundName,
    lastSyncDate = lastSyncDate,
    lastSyncTime = lastSyncTime,
    autoSync = autoSync,
    lastYield = lastYield,
    updateTime = updateTime,
)

internal fun AssetIncome.toEntity(): AssetIncomeEntity = AssetIncomeEntity(
    id = id,
    assetId = assetId,
    fundCode = fundCode,
    fundName = fundName,
    lastSyncDate = lastSyncDate,
    lastSyncTime = lastSyncTime,
    autoSync = autoSync,
    lastYield = lastYield,
    updateTime = updateTime,
)

internal fun AssetInterestEntity.toModel(): AssetInterest = AssetInterest(
    id = id,
    assetId = assetId,
    date = date,
    balance = balance,
    tenThousandYield = tenThousandYield,
    interest = interest,
    billId = billId,
    updateTime = updateTime,
)

internal fun AssetInterest.toEntity(): AssetInterestEntity = AssetInterestEntity(
    id = id,
    assetId = assetId,
    date = date,
    balance = balance,
    tenThousandYield = tenThousandYield,
    interest = interest,
    billId = billId,
    updateTime = updateTime,
)

internal fun AssetHistoryEntity.toModel(): AssetHistory = AssetHistory(
    id = id,
    assetId = assetId,
    date = date,
    balance = balance,
    updateTime = updateTime,
)

internal fun AssetHistory.toEntity(): AssetHistoryEntity = AssetHistoryEntity(
    id = id,
    assetId = assetId,
    date = date,
    balance = balance,
    updateTime = updateTime,
)
