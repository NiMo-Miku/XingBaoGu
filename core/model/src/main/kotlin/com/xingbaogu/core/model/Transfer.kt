package com.xingbaogu.core.model

@ConsistentCopyVisibility
public data class Transfer private constructor(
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
    public val createTime: Long,
    public val updateTime: Long,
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
        createTime: Long,
        updateTime: Long,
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
        createTime = createTime,
        updateTime = updateTime,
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
        createTime: Long = this.createTime,
        updateTime: Long = this.updateTime,
    ): Transfer = Transfer(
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
        createTime = createTime,
        updateTime = updateTime,
    )
}
