package com.xingbaogu.core.common.extension

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * Formats a finite amount using [locale] and exactly [fractionDigits] decimal places (0..340).
 * [currency] optionally adds localized currency notation. HALF_UP rounding only affects display.
 */
public fun Double.formatAmount(
    locale: Locale,
    fractionDigits: Int = 2,
    currency: Currency? = null,
): String {
    require(isFinite()) { "An amount must be finite" }
    require(fractionDigits in 0..340) { "The number of fraction digits must be in 0..340" }

    val rounded = BigDecimal.valueOf(this).setScale(fractionDigits, RoundingMode.HALF_UP)
    val formatter = if (currency == null) {
        NumberFormat.getNumberInstance(locale)
    } else {
        NumberFormat.getCurrencyInstance(locale).apply { this.currency = currency }
    }
    formatter.minimumFractionDigits = fractionDigits
    formatter.maximumFractionDigits = fractionDigits
    return formatter.format(rounded)
}
