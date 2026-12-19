package com.xingbaogu.ui.uimaterial3.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.xingbaogu.ui.uimaterial3.M3AmountText
import com.xingbaogu.ui.uimaterial3.M3Appearance
import com.xingbaogu.ui.uimaterial3.M3FlowTile
import com.xingbaogu.ui.uimaterial3.M3Theme

/** 纯黑与收支反色组合矩阵，便于快速检查深色对比度和金额色义。 */
@Preview(name = "纯黑 × 反色矩阵", group = "03 · 颜色与字级", widthDp = 390)
@Composable
private fun PureBlackReverseMatrix() {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("深色外观矩阵", style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MatrixCell(reverse = false, Modifier.weight(1f))
            MatrixCell(reverse = true, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MatrixCell(reverse: Boolean, modifier: Modifier = Modifier) {
    M3Theme(M3Appearance(mode = 2, pureBlack = true, reverse = reverse, motion = false, haptics = false)) {
        Surface(modifier, color = MaterialTheme.colorScheme.background, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (reverse) "反色" else "默认", style = MaterialTheme.typography.labelLarge)
                M3FlowTile(
                    leading = { Text("¥") },
                    title = { Text("示例流水", maxLines = 1); Text("纯黑背景", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailing = { M3AmountText("−120.00", false) },
                )
                M3AmountText("+8,300.00", true, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
