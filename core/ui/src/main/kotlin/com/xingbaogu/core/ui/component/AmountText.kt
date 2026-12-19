package com.xingbaogu.core.ui.component

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.xingbaogu.core.common.extension.formatAmount
import com.xingbaogu.core.ui.theme.XingbaoguTheme
import java.util.Locale
import kotlin.math.abs

/** 金额语义：决定颜色与正负号。 */
enum class AmountKind { EXPENSE, INCOME, TRANSFER, NEUTRAL }

/** 符号显示策略。账单列表用 [SIGNED]，汇总卡片用 [NONE]。 */
enum class SignMode { SIGNED, NONE }

/**
 * 统一金额文本。
 * - 颜色取收支语义色，等宽数字（tnum）保证列表纵向对齐
 * - 小数部分缩小并降低不透明度，整数一眼可读
 * - 无障碍：读屏朗读「支出 18.00 元」，而非「减 18 点 00」
 */
@Composable
fun AmountText(
    amount: Double,
    kind: AmountKind,
    modifier: Modifier = Modifier,
    style: TextStyle = XingbaoguTheme.typography.amountMedium,
    sign: SignMode = SignMode.SIGNED,
    currencySymbol: String = "¥",
    color: Color = Color.Unspecified,
) {
    val colors = XingbaoguTheme.colors
    val tint = when {
        color != Color.Unspecified -> color
        kind == AmountKind.EXPENSE -> colors.expense
        kind == AmountKind.INCOME -> colors.income
        kind == AmountKind.TRANSFER -> colors.transfer
        else -> LocalContentColor.current
    }
    val parts = remember(amount) { splitAmount(amount) }
    val prefix = when {
        sign == SignMode.NONE -> ""
        kind == AmountKind.EXPENSE -> "−"
        kind == AmountKind.INCOME -> "+"
        else -> ""
    }
    val text = buildAnnotatedString {
        append(prefix)
        withStyle(SpanStyle(fontSize = style.fontSize * 0.62f)) { append(currencySymbol) }
        append(parts.first)
        withStyle(SpanStyle(fontSize = style.fontSize * 0.72f, color = tint.copy(alpha = tint.alpha * 0.72f))) {
            append(parts.second)
        }
    }
    val spoken = "${kindLabel(kind)} ${parts.first}${parts.second} 元"
    Text(
        text = text,
        modifier = modifier.semantics { contentDescription = spoken },
        style = style,
        color = tint,
        maxLines = 1,
        softWrap = false,
    )
}

/** 拆分为「整数（含千分位）」与「.小数」两段。 */
internal fun splitAmount(amount: Double): Pair<String, String> {
    val formatted = abs(amount).formatAmount(Locale.CHINA, fractionDigits = 2)
    val dot = formatted.lastIndexOf('.')
    return if (dot < 0) formatted to "" else formatted.substring(0, dot) to formatted.substring(dot)
}

private fun kindLabel(kind: AmountKind): String = when (kind) {
    AmountKind.EXPENSE -> "支出"
    AmountKind.INCOME -> "收入"
    AmountKind.TRANSFER -> "转账"
    AmountKind.NEUTRAL -> "金额"
}
