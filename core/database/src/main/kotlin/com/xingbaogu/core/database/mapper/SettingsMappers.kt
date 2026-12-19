package com.xingbaogu.core.database.mapper

import com.xingbaogu.core.database.entity.ConfigEntity
import com.xingbaogu.core.database.entity.StatisticsSettingEntity
import com.xingbaogu.core.database.entity.ThemeEntity
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.model.statistics.StatisticsSetting

internal fun ConfigEntity.toModel(): Config = Config(
    id = id,
    enableHabitMemory = enableHabitMemory,
    enableNetwork = enableNetwork,
    enableMarketSync = enableMarketSync,
    marketSyncInterval = marketSyncInterval,
    webDavUrl = webDavUrl,
    webDavUser = webDavUser,
    webDavAutoBackup = webDavAutoBackup,
    webDavBackupInterval = webDavBackupInterval,
    themeId = themeId,
    darkMode = darkMode,
    monthStartDay = monthStartDay,
    firstLaunchTime = firstLaunchTime,
    updateTime = updateTime,
)

internal fun Config.toEntity(): ConfigEntity = ConfigEntity(
    id = id,
    enableHabitMemory = enableHabitMemory,
    enableNetwork = enableNetwork,
    enableMarketSync = enableMarketSync,
    marketSyncInterval = marketSyncInterval,
    webDavUrl = webDavUrl,
    webDavUser = webDavUser,
    webDavPass = null,
    webDavAutoBackup = webDavAutoBackup,
    webDavBackupInterval = webDavBackupInterval,
    themeId = themeId,
    darkMode = darkMode,
    monthStartDay = monthStartDay,
    firstLaunchTime = firstLaunchTime,
    updateTime = updateTime,
)

internal fun StatisticsSettingEntity.toModel(): StatisticsSetting = StatisticsSetting(
    id = id,
    defaultRange = defaultRange,
    showCategoryChart = showCategoryChart,
    showTrendChart = showTrendChart,
    showAssetChart = showAssetChart,
    startDayOfMonth = startDayOfMonth,
    updateTime = updateTime,
)

internal fun StatisticsSetting.toEntity(): StatisticsSettingEntity = StatisticsSettingEntity(
    id = id,
    defaultRange = defaultRange,
    showCategoryChart = showCategoryChart,
    showTrendChart = showTrendChart,
    showAssetChart = showAssetChart,
    startDayOfMonth = startDayOfMonth,
    updateTime = updateTime,
)

internal fun ThemeEntity.toModel(): Theme = Theme(
    id = id,
    name = name,
    isBuiltIn = isBuiltIn,
    isDark = isDark,
    colorPrimary = colorPrimary,
    colorSecondary = colorSecondary,
    colorBackground = colorBackground,
    colorSurface = colorSurface,
    colorTextPrimary = colorTextPrimary,
    colorTextSecondary = colorTextSecondary,
    colorIncome = colorIncome,
    colorExpense = colorExpense,
    colorTransfer = colorTransfer,
    backgroundImage = backgroundImage,
    backgroundAlpha = backgroundAlpha,
    cornerRadius = cornerRadius,
    fontScale = fontScale,
    updateTime = updateTime,
)

internal fun Theme.toEntity(): ThemeEntity = ThemeEntity(
    id = id,
    name = name,
    isBuiltIn = isBuiltIn,
    isDark = isDark,
    colorPrimary = colorPrimary,
    colorSecondary = colorSecondary,
    colorBackground = colorBackground,
    colorSurface = colorSurface,
    colorTextPrimary = colorTextPrimary,
    colorTextSecondary = colorTextSecondary,
    colorIncome = colorIncome,
    colorExpense = colorExpense,
    colorTransfer = colorTransfer,
    backgroundImage = backgroundImage,
    backgroundAlpha = backgroundAlpha,
    cornerRadius = cornerRadius,
    fontScale = fontScale,
    updateTime = updateTime,
)
