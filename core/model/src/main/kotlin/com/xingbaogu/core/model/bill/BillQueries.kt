package com.xingbaogu.core.model.bill

import com.xingbaogu.core.model.Bill as BillRecord
import com.xingbaogu.core.model.SnapshotList
import com.xingbaogu.core.model.Transfer as TransferRecord
import com.xingbaogu.core.model.enums.BillType
import com.xingbaogu.core.model.requireFinite

/** Half-open interval of epoch milliseconds. */
public data class TimeRange public constructor(
    public val startInclusive: Long,
    public val endExclusive: Long,
)

public data class BillQuery public constructor(
    public val bookId: Long,
    public val range: TimeRange? = null,
    public val assetId: Long? = null,
    public val parentCategoryId: Long? = null,
    public val childCategoryId: Long? = null,
    /** When true, select parent-only bills; distinct from an unset child filter. */
    public val parentOnlyCategory: Boolean = false,
    public val tagId: Long? = null,
    public val type: LedgerDisplayType? = null,
    public val minAmount: Double? = null,
    public val maxAmount: Double? = null,
    public val keyword: String? = null,
    public val reimbursableOnly: Boolean = false,
    public val reimbursedOnly: Boolean = false,
    public val pageSize: Int = 50,
) {
    init {
        requireFinite("minAmount", minAmount)
        requireFinite("maxAmount", maxAmount)
    }
}

public enum class LedgerEntryKind {
    BILL,
    TRANSFER,
}

/** Classifies entries for filters, charts and amount colors. */
public enum class LedgerDisplayType {
    EXPENSE,
    INCOME,
    TRANSFER,
}

public data class LedgerEntryId public constructor(
    public val kind: LedgerEntryKind,
    public val id: Long,
)

/** All sort keys for resuming after an entry, including ties in [time]. */
public data class LedgerCursor public constructor(
    public val time: Long,
    public val kind: LedgerEntryKind,
    public val id: Long,
)

public data class LedgerTag public constructor(
    public val id: Long,
    public val name: String,
)

public data class ReimbursementSource public constructor(
    public val billId: Long,
    public val title: String,
    public val amount: Double,
)

public sealed interface LedgerItem {
    public val entryId: LedgerEntryId
    public val time: Long
    public val displayType: LedgerDisplayType
    public val tags: List<LedgerTag>

    @ConsistentCopyVisibility
    public data class Bill private constructor(
        public val bill: BillRecord,
        public val assetName: String,
        public val parentCategoryName: String,
        public val childCategoryName: String,
        public val reimbursementSource: ReimbursementSource?,
        private val tagsSnapshot: SnapshotList<LedgerTag>,
        public val assetIconUrl: String?,
        public val parentCategoryIconUrl: String?,
        public val childCategoryIconUrl: String?,
    ) : LedgerItem {
        public constructor(
            bill: BillRecord,
            assetName: String,
            parentCategoryName: String,
            childCategoryName: String,
            tags: List<LedgerTag> = emptyList(),
            assetIconUrl: String? = null,
            parentCategoryIconUrl: String? = null,
            childCategoryIconUrl: String? = null,
            reimbursementSource: ReimbursementSource? = null,
        ) : this(
            bill = bill,
            assetName = assetName,
            parentCategoryName = parentCategoryName,
            childCategoryName = childCategoryName,
            reimbursementSource = reimbursementSource,
            tagsSnapshot = SnapshotList(tags),
            assetIconUrl = assetIconUrl,
            parentCategoryIconUrl = parentCategoryIconUrl,
            childCategoryIconUrl = childCategoryIconUrl,
        )

        public override val tags: List<LedgerTag> get() = tagsSnapshot

        public override val entryId: LedgerEntryId get() = LedgerEntryId(LedgerEntryKind.BILL, bill.id)
        public override val time: Long get() = bill.time
        public override val displayType: LedgerDisplayType
            get() = when (bill.type) {
                BillType.EXPENSE -> LedgerDisplayType.EXPENSE
                BillType.INCOME -> LedgerDisplayType.INCOME
            }

        public fun copy(
            bill: BillRecord = this.bill,
            assetName: String = this.assetName,
            parentCategoryName: String = this.parentCategoryName,
            childCategoryName: String = this.childCategoryName,
            tags: List<LedgerTag> = this.tags,
            assetIconUrl: String? = this.assetIconUrl,
            parentCategoryIconUrl: String? = this.parentCategoryIconUrl,
            childCategoryIconUrl: String? = this.childCategoryIconUrl,
            reimbursementSource: ReimbursementSource? = this.reimbursementSource,
        ): Bill = Bill(
            bill = bill,
            assetName = assetName,
            parentCategoryName = parentCategoryName,
            childCategoryName = childCategoryName,
            reimbursementSource = reimbursementSource,
            tags = tags,
            assetIconUrl = assetIconUrl,
            parentCategoryIconUrl = parentCategoryIconUrl,
            childCategoryIconUrl = childCategoryIconUrl,
        )
    }

    @ConsistentCopyVisibility
    public data class Transfer private constructor(
        public val transfer: TransferRecord,
        public val fromAssetName: String,
        public val toAssetName: String,
        private val tagsSnapshot: SnapshotList<LedgerTag>,
        public val fromAssetIconUrl: String?,
        public val toAssetIconUrl: String?,
    ) : LedgerItem {
        public constructor(
            transfer: TransferRecord,
            fromAssetName: String,
            toAssetName: String,
            tags: List<LedgerTag> = emptyList(),
            fromAssetIconUrl: String? = null,
            toAssetIconUrl: String? = null,
        ) : this(
            transfer = transfer,
            fromAssetName = fromAssetName,
            toAssetName = toAssetName,
            tagsSnapshot = SnapshotList(tags),
            fromAssetIconUrl = fromAssetIconUrl,
            toAssetIconUrl = toAssetIconUrl,
        )

        public override val tags: List<LedgerTag> get() = tagsSnapshot

        public override val entryId: LedgerEntryId get() = LedgerEntryId(LedgerEntryKind.TRANSFER, transfer.id)
        public override val time: Long get() = transfer.time
        public override val displayType: LedgerDisplayType get() = LedgerDisplayType.TRANSFER

        public fun copy(
            transfer: TransferRecord = this.transfer,
            fromAssetName: String = this.fromAssetName,
            toAssetName: String = this.toAssetName,
            tags: List<LedgerTag> = this.tags,
            fromAssetIconUrl: String? = this.fromAssetIconUrl,
            toAssetIconUrl: String? = this.toAssetIconUrl,
        ): Transfer = Transfer(
            transfer = transfer,
            fromAssetName = fromAssetName,
            toAssetName = toAssetName,
            tags = tags,
            fromAssetIconUrl = fromAssetIconUrl,
            toAssetIconUrl = toAssetIconUrl,
        )
    }
}

@ConsistentCopyVisibility
public data class LedgerPage private constructor(
    private val itemsSnapshot: SnapshotList<LedgerItem>,
    public val nextCursor: LedgerCursor?,
) {
    public constructor(
        items: List<LedgerItem>,
        nextCursor: LedgerCursor? = null,
    ) : this(
        itemsSnapshot = SnapshotList(items),
        nextCursor = nextCursor,
    )

    public val items: List<LedgerItem> get() = itemsSnapshot

    public fun copy(
        items: List<LedgerItem> = this.items,
        nextCursor: LedgerCursor? = this.nextCursor,
    ): LedgerPage = LedgerPage(
        items = items,
        nextCursor = nextCursor,
    )
}
