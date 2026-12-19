package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun M3DateRangeDialog(
    initialStart: LocalDate?, initialEnd: LocalDate?, onDismiss: () -> Unit,
    onApply: (LocalDate, LocalDate) -> Unit,
) {
    var start by remember { mutableStateOf(initialStart) }
    var end by remember { mutableStateOf(initialEnd) }
    var month by remember { mutableStateOf(YearMonth.from(initialStart ?: LocalDate.now())) }
    val left = start
    val right = end
    val colors = MaterialTheme.colorScheme
    val offset = month.atDay(1).dayOfWeek.value - 1
    AlertDialog(onDismissRequest = onDismiss, title = { Text("选择日期范围") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(when {
                left == null -> "请选择起始日"
                right == null -> "$left · 再选一天"
                else -> "$left 至 $right · 共 ${right.toEpochDay() - left.toEpochDay() + 1} 天"
            }, color = colors.primary)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ month = month.minusYears(1) }, Modifier.weight(1f)) { Text("«") }
                IconButton({ month = month.minusMonths(1) }, Modifier.weight(1f)) { Text("‹") }
                Text("${month.year}年${month.monthValue}月", style = MaterialTheme.typography.titleSmall)
                IconButton({ month = month.plusMonths(1) }, Modifier.weight(1f)) { Text("›") }
                IconButton({ month = month.plusYears(1) }, Modifier.weight(1f)) { Text("»") }
            }
            Row { "一二三四五六日".forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(it.toString()) } } }
            repeat(6) { week ->
                Row {
                    repeat(7) { col ->
                        val n = week * 7 + col - offset + 1
                        if (n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f).height(42.dp))
                        else {
                            val d = month.atDay(n)
                            val inside = left != null && right != null && d in left..right
                            val bg = when {
                                d == left -> colors.primary
                                d == right -> colors.tertiary
                                inside -> colors.secondaryContainer
                                else -> colors.surfaceContainerHigh
                            }
                            Box(Modifier.weight(1f).height(42.dp).background(bg).clickable {
                                if (left == null || right != null) { start = d; end = null }
                                else { start = minOf(left, d); end = maxOf(left, d) }
                            }, contentAlignment = Alignment.Center) {
                                Text(n.toString(), color = contentColorFor(bg))
                            }
                        }
                    }
                }
            }
        }
    }, confirmButton = {
        TextButton({ if (left != null && right != null) onApply(left, right) }, enabled = left != null && right != null) { Text("应用") }
    }, dismissButton = { TextButton(onDismiss) { Text("取消") } })
}
