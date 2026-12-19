package com.xingbaogu.ui.uimaterial3

import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.ui.uimaterial3.DisplayPrefs
import java.util.Locale
import kotlin.math.abs

internal fun money(value: Double, signed: Boolean = false, explicitPositive: Boolean = false): String {
    val sign = when {
        signed && value < 0 -> "−"
        explicitPositive && value > 0 -> "+"
        else -> ""
    }
    return sign + "¥" + String.format(Locale.CHINA, "%,.2f", abs(value))
}

internal fun LedgerItem.Bill.m3CategoryPath(separator: String = " · "): String {
    val parent = parentCategoryName.trim()
    val child = childCategoryName.trim().takeIf { bill.childCategoryId != null }.orEmpty()
    return when {
        DisplayPrefs.onlyChildCategory && child.isNotEmpty() -> child
        parent.isNotEmpty() && child.isNotEmpty() && parent != child -> "$parent$separator$child"
        parent.isNotEmpty() -> parent
        child.isNotEmpty() -> child
        else -> "未分类"
    }
}
