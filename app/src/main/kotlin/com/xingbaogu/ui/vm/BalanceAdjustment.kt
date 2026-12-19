package com.xingbaogu.ui.vm

import java.math.BigDecimal
import java.math.RoundingMode

/** 手工对账按界面显示的分计算，基金收益等其他业务保留原始精度。 */
internal fun balanceCents(value: Double): BigDecimal =
    BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)

internal fun adjustmentDelta(current: Double, target: Double): BigDecimal =
    balanceCents(target).subtract(balanceCents(current))
