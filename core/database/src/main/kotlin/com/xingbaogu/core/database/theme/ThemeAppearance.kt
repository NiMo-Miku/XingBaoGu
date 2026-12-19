package com.xingbaogu.core.database.theme

import com.xingbaogu.core.model.theme.ThemeVariant

/** Supplies the appearance absent from a flat row or a single-variant document. */
internal fun ThemeVariant.oppositeAppearance(dark: Boolean): ThemeVariant {
    val target = if (dark) 255 else 0
    val primary = colors.primary.tintToward(target)
    val secondary = colors.secondary.tintToward(target)
    val text = if (dark) 0xFFE0E0E0 else 0xFF202124
    return copy(colors = colors.copy(
        primary = primary, onPrimary = primary.toInt().contrastingText(),
        secondary = secondary, onSecondary = secondary.toInt().contrastingText(),
        background = if (dark) 0xFF121212 else 0xFFF7F8FA,
        surface = if (dark) 0xFF1E1E1E else 0xFFFFFFFF,
        onBackground = text, onSurface = text, textPrimary = text,
        textSecondary = if (dark) 0xFFB0B0B0 else 0xFF555A64,
        income = colors.income.tintToward(target), expense = colors.expense.tintToward(target),
        transfer = colors.transfer.tintToward(target), warning = colors.warning.tintToward(target),
        success = colors.success.tintToward(target),
    ))
}

internal fun Int.contrastingText(): Long {
    val red = (this ushr 16) and 0xFF
    val green = (this ushr 8) and 0xFF
    val blue = this and 0xFF
    val brightness = 299 * red + 587 * green + 114 * blue
    return if (brightness >= 128_000) 0xFF171717 else 0xFFFFFFFF
}

private fun Long.tintToward(target: Int): Long {
    val alpha = this and 0xFF000000L
    val red = channelToward(16, target) shl 16
    val green = channelToward(8, target) shl 8
    val blue = channelToward(0, target)
    return alpha or red or green or blue
}

private fun Long.channelToward(shift: Int, target: Int): Long {
    val channel = (this ushr shift) and 0xFF
    return (channel * 2 + target) / 3
}
