package com.xingbaogu.core.database.relation

import androidx.room.Embedded
import com.xingbaogu.core.database.entity.BillEntity

/** Display columns read in the same query as the bill. Tags are fetched in batches by ID. */
internal data class BillWithRelations(
    @Embedded val bill: BillEntity,
    val assetName: String,
    val assetIconUrl: String?,
    val parentCategoryName: String,
    val parentCategoryIconUrl: String?,
    val childCategoryName: String?,
    val childCategoryIconUrl: String?,
)
