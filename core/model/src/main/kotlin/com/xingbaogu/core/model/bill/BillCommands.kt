package com.xingbaogu.core.model.bill

import com.xingbaogu.core.model.SnapshotList
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.requireFinite

/** User-editable bill values. An ID of zero creates a new entry. */
@ConsistentCopyVisibility
public data class BillDraft private constructor(
    public val id: Long,
    public val bookId: Long,
    public val type: BillType,
    public val amount: Double,
    public val assetId: Long,
    public val paymentParts: Map<Long, Double>,
    public val parentCategoryId: Long,
    public val childCategoryId: Long?,
    public val time: Long,
    public val remark: String?,
    private val tagIdsSnapshot: SnapshotList<Long>,
    public val imagePath: String?,
    public val currencyInfo: String?,
    public val currencyAmount: Double?,
    public val currencyRate: Double?,
    public val excludeFromBudget: Boolean,
    public val excludeFromTotal: Boolean,
    public val reimbursable: Boolean,
    public val poiAddress: String?,
) {
    public constructor(
        id: Long = 0L,
        bookId: Long,
        type: BillType,
        amount: Double,
        assetId: Long,
        parentCategoryId: Long,
        childCategoryId: Long?,
        time: Long,
        remark: String? = null,
        tagIds: List<Long> = emptyList(),
        imagePath: String? = null,
        currencyInfo: String? = null,
        currencyAmount: Double? = null,
        currencyRate: Double? = null,
        excludeFromBudget: Boolean = false,
        excludeFromTotal: Boolean = false,
        reimbursable: Boolean = false,
        poiAddress: String? = null,
        paymentParts: Map<Long, Double> = emptyMap(),
    ) : this(
        id = id,
        bookId = bookId,
        type = type,
        amount = amount,
        assetId = assetId,
        paymentParts = java.util.Collections.unmodifiableMap(java.util.LinkedHashMap(paymentParts)),
        parentCategoryId = parentCategoryId,
        childCategoryId = childCategoryId,
        time = time,
        remark = remark,
        tagIdsSnapshot = SnapshotList(tagIds),
        imagePath = imagePath,
        currencyInfo = currencyInfo,
        currencyAmount = currencyAmount,
        currencyRate = currencyRate,
        excludeFromBudget = excludeFromBudget,
        excludeFromTotal = excludeFromTotal,
        reimbursable = reimbursable,
        poiAddress = poiAddress,
    )

    public val tagIds: List<Long> get() = tagIdsSnapshot

    init {
        requireFinite("amount", amount)
        requireFinite("currencyAmount", currencyAmount)
        requireFinite("currencyRate", currencyRate)
    }

    public fun copy(
        id: Long = this.id,
        bookId: Long = this.bookId,
        type: BillType = this.type,
        amount: Double = this.amount,
        assetId: Long = this.assetId,
        parentCategoryId: Long = this.parentCategoryId,
        childCategoryId: Long? = this.childCategoryId,
        time: Long = this.time,
        remark: String? = this.remark,
        tagIds: List<Long> = this.tagIds,
        imagePath: String? = this.imagePath,
        currencyInfo: String? = this.currencyInfo,
        currencyAmount: Double? = this.currencyAmount,
        currencyRate: Double? = this.currencyRate,
        excludeFromBudget: Boolean = this.excludeFromBudget,
        excludeFromTotal: Boolean = this.excludeFromTotal,
        reimbursable: Boolean = this.reimbursable,
        poiAddress: String? = this.poiAddress,
        paymentParts: Map<Long, Double> = this.paymentParts,
    ): BillDraft = BillDraft(
        id = id,
        bookId = bookId,
        type = type,
        amount = amount,
        assetId = assetId,
        paymentParts = paymentParts,
        parentCategoryId = parentCategoryId,
        childCategoryId = childCategoryId,
        time = time,
        remark = remark,
        tagIds = tagIds,
        imagePath = imagePath,
        currencyInfo = currencyInfo,
        currencyAmount = currencyAmount,
        currencyRate = currencyRate,
        excludeFromBudget = excludeFromBudget,
        excludeFromTotal = excludeFromTotal,
        reimbursable = reimbursable,
        poiAddress = poiAddress,
    )
}

/** User-editable transfer values. An ID of zero creates a new entry. */
@ConsistentCopyVisibility
public data class TransferDraft private constructor(
    public val id: Long,
    public val bookId: Long,
    public val fromAssetId: Long,
    public val toAssetId: Long,
    public val fromAmount: Double,
    public val toAmount: Double,
    public val serviceCharge: Double,
    public val time: Long,
    public val remark: String?,
    private val tagIdsSnapshot: SnapshotList<Long>,
) {
    public constructor(
        id: Long = 0L,
        bookId: Long,
        fromAssetId: Long,
        toAssetId: Long,
        fromAmount: Double,
        toAmount: Double,
        serviceCharge: Double = 0.0,
        time: Long,
        remark: String? = null,
        tagIds: List<Long> = emptyList(),
    ) : this(
        id = id,
        bookId = bookId,
        fromAssetId = fromAssetId,
        toAssetId = toAssetId,
        fromAmount = fromAmount,
        toAmount = toAmount,
        serviceCharge = serviceCharge,
        time = time,
        remark = remark,
        tagIdsSnapshot = SnapshotList(tagIds),
    )

    public val tagIds: List<Long> get() = tagIdsSnapshot

    init {
        requireFinite("fromAmount", fromAmount)
        requireFinite("toAmount", toAmount)
        requireFinite("serviceCharge", serviceCharge)
    }

    public fun copy(
        id: Long = this.id,
        bookId: Long = this.bookId,
        fromAssetId: Long = this.fromAssetId,
        toAssetId: Long = this.toAssetId,
        fromAmount: Double = this.fromAmount,
        toAmount: Double = this.toAmount,
        serviceCharge: Double = this.serviceCharge,
        time: Long = this.time,
        remark: String? = this.remark,
        tagIds: List<Long> = this.tagIds,
    ): TransferDraft = TransferDraft(
        id = id,
        bookId = bookId,
        fromAssetId = fromAssetId,
        toAssetId = toAssetId,
        fromAmount = fromAmount,
        toAmount = toAmount,
        serviceCharge = serviceCharge,
        time = time,
        remark = remark,
        tagIds = tagIds,
    )
}

public data class UndoToken public constructor(
    public val id: String,
    public val expiresAt: Long,
)
