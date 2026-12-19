package com.xingbaogu.core.model.enums

public enum class BillType private constructor(public val code: Int) {
    EXPENSE(1),
    INCOME(2);

    public companion object {
        public fun fromCode(code: Int): BillType = when (code) {
            1 -> EXPENSE
            2 -> INCOME
            else -> throw IllegalArgumentException("Unknown BillType code: $code")
        }
    }
}
