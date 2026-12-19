package com.xingbaogu.core.model

/** 借贷方向：借出（别人欠我，应收）或借入（我欠别人，应付）。 */
public enum class DebtKind(public val code: Int) {
    LEND(1),
    BORROW(2),
    ;

    public companion object {
        public fun fromCode(code: Int): DebtKind = entries.first { it.code == code }
    }
}

/** 一笔借贷记录。本金的收付通过关联的不计收支账单联动账户余额。 */
public data class Debt(
    public val id: Long = 0L,
    public val bookId: Long,
    public val kind: DebtKind,
    public val counterparty: String,
    public val amount: Double,
    public val time: Long,
    public val dueTime: Long?,
    public val assetId: Long,
    public val repaid: Double = 0.0,
    public val note: String? = null,
    public val billId: Long = 0L,
    public val updateTime: Long,
) {
    /** 剩余未还金额，按分取整。 */
    public val remaining: Double
        get() = (kotlin.math.floor((amount - repaid) * 100.0 + 0.5) / 100.0).coerceAtLeast(0.0)

    public val settled: Boolean get() = remaining <= 0.0
}

/** 一笔还款：借出的收回、借入的归还。 */
public data class DebtRepayment(
    public val id: Long = 0L,
    public val debtId: Long,
    public val amount: Double,
    public val time: Long,
    public val assetId: Long,
    public val billId: Long = 0L,
    public val note: String? = null,
) {
    init {
        require(amount.isFinite() && amount > 0.0) { "还款金额必须大于 0" }
    }
}

/** 借贷及其全部还款，供列表与详情展示。 */
public data class DebtDetail(
    public val debt: Debt,
    public val repayments: List<DebtRepayment>,
    public val assetName: String = "",
)
