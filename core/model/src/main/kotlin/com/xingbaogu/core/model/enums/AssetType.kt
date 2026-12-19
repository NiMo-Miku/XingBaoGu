package com.xingbaogu.core.model.enums

public enum class AssetType private constructor(public val code: Int) {
    CASH_ACCOUNT(1),
    FUND_ACCOUNT(2),
    CREDIT_ACCOUNT(3),
    INVESTMENT_ACCOUNT(4),
    RECHARGE_ACCOUNT(5);

    public companion object {
        public fun fromCode(code: Int): AssetType = when (code) {
            1 -> CASH_ACCOUNT
            2 -> FUND_ACCOUNT
            3 -> CREDIT_ACCOUNT
            4 -> INVESTMENT_ACCOUNT
            5 -> RECHARGE_ACCOUNT
            else -> throw IllegalArgumentException("Unknown AssetType code: $code")
        }
    }
}
