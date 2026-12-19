package com.xingbaogu.core.database.mapper

import com.xingbaogu.core.database.entity.AccountBookEntity
import com.xingbaogu.core.database.entity.ChildCategoryEntity
import com.xingbaogu.core.database.entity.ParentCategoryEntity
import com.xingbaogu.core.database.entity.TagEntity
import com.xingbaogu.core.model.AccountBook
import com.xingbaogu.core.model.ChildCategory
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.Tag
import com.xingbaogu.core.model.enums.CategoryType

internal fun AccountBookEntity.toModel(): AccountBook = AccountBook(
    id = id,
    name = name,
    iconUrl = iconUrl,
    type = type,
    positionWeight = positionWeight,
    hide = hide,
    createTime = createTime,
    updateTime = updateTime,
    legacyUserId = legacyUserId,
)

internal fun AccountBook.toEntity(): AccountBookEntity = AccountBookEntity(
    id = id,
    name = name,
    iconUrl = iconUrl,
    type = type,
    positionWeight = positionWeight,
    hide = hide,
    createTime = createTime,
    updateTime = updateTime,
    legacyUserId = legacyUserId,
)

internal fun ParentCategoryEntity.toModel(): ParentCategory = ParentCategory(
    id = id,
    name = name,
    type = CategoryType.fromCode(type),
    iconUrl = iconUrl,
    iconUrlNight = iconUrlNight,
    positionWeight = positionWeight,
    hide = hide,
    updateTime = updateTime,
)

internal fun ParentCategory.toEntity(): ParentCategoryEntity = ParentCategoryEntity(
    id = id,
    name = name,
    type = type.code,
    iconUrl = iconUrl,
    iconUrlNight = iconUrlNight,
    positionWeight = positionWeight,
    hide = hide,
    updateTime = updateTime,
)

internal fun ChildCategoryEntity.toModel(): ChildCategory = ChildCategory(
    id = id,
    parentId = parentId,
    name = name,
    type = CategoryType.fromCode(type),
    iconUrl = iconUrl,
    iconUrlNight = iconUrlNight,
    positionWeight = positionWeight,
    hide = hide,
    updateTime = updateTime,
)

internal fun ChildCategory.toEntity(): ChildCategoryEntity = ChildCategoryEntity(
    id = id,
    parentId = parentId,
    name = name,
    type = type.code,
    iconUrl = iconUrl,
    iconUrlNight = iconUrlNight,
    positionWeight = positionWeight,
    hide = hide,
    updateTime = updateTime,
)

internal fun TagEntity.toModel(): Tag = Tag(
    id = id,
    name = name,
    color = color,
    positionWeight = positionWeight,
    updateTime = updateTime,
)

internal fun Tag.toEntity(): TagEntity = TagEntity(
    id = id,
    name = name,
    color = color,
    positionWeight = positionWeight,
    updateTime = updateTime,
)
