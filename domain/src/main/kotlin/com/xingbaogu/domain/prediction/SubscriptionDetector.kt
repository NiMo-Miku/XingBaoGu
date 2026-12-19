package com.xingbaogu.domain.prediction

import com.xingbaogu.core.model.bill.LedgerDisplayType
import com.xingbaogu.core.model.prediction.SubscriptionCandidate
import com.xingbaogu.core.model.prediction.SubscriptionGuess
import com.xingbaogu.domain.time.MILLIS_PER_DAY
import com.xingbaogu.domain.time.elapsedDays
import kotlin.math.abs

public object SubscriptionDetector {
    private val keywords = listOf(
        "会员", "订阅", "自动续费", "连续包月", "包月", "包年",
        "年费", "VIP", "会员费", "服务费", "月费",
    )

    public fun detect(candidates: List<SubscriptionCandidate>): List<SubscriptionGuess> = candidates
        .filter { candidate ->
            candidate.type == LedgerDisplayType.EXPENSE && candidate.amount > 0.0 &&
                (matchesKeyword(candidate.remark) || matchesKeyword(candidate.categoryName))
        }
        // Positive finite Double amounts are exact keys, with no rounding or tolerance grouping.
        .groupBy { it.amount to it.childCategoryId }
        .values.mapNotNull(::inferSubscription)

    private fun inferSubscription(bills: List<SubscriptionCandidate>): SubscriptionGuess? {
        if (bills.size < 2) return null
        val ordered = bills.sortedWith(compareBy({ it.time }, { it.assetId }, { it.remark }, { it.categoryName }))
        val gaps = ordered.zipWithNext { first, second -> elapsedDays(first.time, second.time) }
        val median = gaps.sorted()[gaps.size / 2]
        val deviation = gaps.map { abs(it - median) }.average()
        if (deviation > median * 0.3) return null

        val cycleDays = when {
            abs(median - 30) < 5 -> 30
            abs(median - 31) < 5 -> 31
            abs(median - 7) < 2 -> 7
            abs(median - 365) < 30 -> 365
            else -> return null
        }
        if (!hasStableAmounts(bills.map { it.amount })) return null

        val confidence = subscriptionConfidence(median, deviation, bills.size)
        if (!isDisplayableConfidence(confidence)) return null

        val last = ordered.last()
        val nextGap = cycleDays * MILLIS_PER_DAY
        if (last.time > Long.MAX_VALUE - nextGap) return null
        return SubscriptionGuess(
            name = last.remark?.takeIf(::matchesKeyword) ?: last.categoryName,
            amount = last.amount,
            cycleDays = cycleDays,
            assetId = last.assetId,
            categoryId = last.childCategoryId,
            lastBillTime = last.time,
            nextExpectTime = last.time + nextGap,
            confidence = confidence,
        )
    }

    private fun matchesKeyword(text: String?): Boolean =
        text != null && keywords.any { text.contains(it, ignoreCase = true) }
}

/** Exact decimal comparison of mean absolute deviation with 10% of the mean amount. */
internal fun hasStableAmounts(amounts: List<Double>): Boolean {
    val first = amounts.first()
    if (amounts.all { it == first }) return true

    val values = amounts.map { it.toBigDecimal() }
    val count = values.size.toBigDecimal()
    val sum = values.reduce { total, amount -> total + amount }
    // Scale the mean by count to compare without rounding a non-terminating decimal.
    val scaledDeviation = values.map { (it * count - sum).abs() }.reduce { total, difference -> total + difference }
    return scaledDeviation * 10.toBigDecimal() <= sum * count
}

private fun subscriptionConfidence(median: Double, deviation: Double, count: Int): Double {
    val intervalScore = 1.0 - (deviation / median).coerceIn(0.0, 1.0)
    val countScore = (count / 6.0).coerceIn(0.0, 1.0)
    return intervalScore * 0.6 + countScore * 0.4
}

internal fun isDisplayableConfidence(confidence: Double): Boolean = confidence > 0.6
