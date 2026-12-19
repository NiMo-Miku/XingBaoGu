package com.xingbaogu.core.model.asset

import com.xingbaogu.core.model.SnapshotList
import com.xingbaogu.core.model.requireFinite

public enum class SyncTrigger {
    MANUAL,
    SCHEDULED,
    PAGE,
}

public data class ManualYieldInput public constructor(
    public val assetId: Long,
    public val date: String,
    public val tenThousandYield: Double,
) {
    init {
        requireFinite("tenThousandYield", tenThousandYield)
    }
}

public data class YieldWarning public constructor(
    public val assetId: Long,
    public val date: String,
    public val reason: String,
)

public data class AssetIncomeSyncResult public constructor(
    public val assetId: Long,
    public val scannedThroughDate: String?,
    public val syncedDays: Int,
    public val totalInterest: Double,
    public val balance: Double,
) {
    init {
        requireFinite("totalInterest", totalInterest)
        requireFinite("balance", balance)
    }
}

@ConsistentCopyVisibility
public data class IncomeSyncReport private constructor(
    public val trigger: SyncTrigger,
    private val resultsSnapshot: SnapshotList<AssetIncomeSyncResult>,
    private val warningsSnapshot: SnapshotList<YieldWarning>,
) {
    public constructor(
        trigger: SyncTrigger,
        results: List<AssetIncomeSyncResult> = emptyList(),
        warnings: List<YieldWarning> = emptyList(),
    ) : this(
        trigger = trigger,
        resultsSnapshot = SnapshotList(results),
        warningsSnapshot = SnapshotList(warnings),
    )

    public val results: List<AssetIncomeSyncResult> get() = resultsSnapshot
    public val warnings: List<YieldWarning> get() = warningsSnapshot

    public fun copy(
        trigger: SyncTrigger = this.trigger,
        results: List<AssetIncomeSyncResult> = this.results,
        warnings: List<YieldWarning> = this.warnings,
    ): IncomeSyncReport = IncomeSyncReport(
        trigger = trigger,
        results = results,
        warnings = warnings,
    )
}
