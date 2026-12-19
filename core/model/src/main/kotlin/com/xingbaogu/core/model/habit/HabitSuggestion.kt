package com.xingbaogu.core.model.habit

public enum class HabitHintStrength {
    WEAK,
    STRONG,
}

public sealed interface HabitSuggestion {
    public val useCount: Int
    public val lastUsedAt: Long
    public val hintStrength: HabitHintStrength

    public data class CategoryAccount public constructor(
        public val assetId: Long,
        public override val useCount: Int,
        public override val lastUsedAt: Long,
        public override val hintStrength: HabitHintStrength,
    ) : HabitSuggestion

    public data class Transfer public constructor(
        public val fromAssetId: Long,
        public val toAssetId: Long,
        public override val useCount: Int,
        public override val lastUsedAt: Long,
        public override val hintStrength: HabitHintStrength,
    ) : HabitSuggestion
}

public sealed interface HabitEntry {
    public data class CategoryAccount public constructor(
        public val habit: CategoryAccountHabit,
        public val categoryName: String,
        public val assetName: String,
    ) : HabitEntry

    public data class Transfer public constructor(
        public val habit: TransferHabit,
        public val fromAssetName: String,
        public val toAssetName: String,
    ) : HabitEntry
}
