package com.xingbaogu.ui.uimaterial3

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

private const val HOLD_MS = 2_000L

@Composable
internal fun ClearLedgerAction(enabled: Boolean, onClear: () -> Unit) {
    var dialog by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    OutlinedButton(onClick = { dialog = true }, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error)) { Text("清空所有账本数据") }
    if (!dialog || !enabled) return
    var started by remember { mutableLongStateOf(0L) }
    var progress by remember { mutableFloatStateOf(0f) }
    val confirm by rememberUpdatedState(onClear)
    LaunchedEffect(started) {
        progress = 0f
        if (started != 0L) while (progress < 1f) {
            withFrameMillis { progress = ((SystemClock.uptimeMillis() - started) / HOLD_MS.toFloat()).coerceIn(0f, 1f) }
        }
    }
    AlertDialog(
        onDismissRequest = { dialog = false },
        title = { Text("清空所有账本数据？") },
        text = { Text("所有账本、账户及余额、收支、转账、报销、附件、分类、标签、预算、周期和习惯记录都将删除，随后建立一个空白日常账本。\n\n不会创建备份或恢复点。已有本地和云端备份不受影响。此操作不可撤销。") },
        dismissButton = { TextButton({ dialog = false }) { Text("取消") } },
        confirmButton = {
            Box(Modifier.width(174.dp).height(52.dp).clip(MaterialTheme.shapes.large)
                .background(colors.errorContainer).semantics {
                    role = Role.Button
                    contentDescription = "持续按住两秒删除，提前松开取消"
                }.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        started = SystemClock.uptimeMillis()
                        try {
                            val cancelled = withTimeoutOrNull(HOLD_MS) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val finger = event.changes.singleOrNull() ?: break
                                    val point = finger.position
                                    if (finger.id != down.id || !finger.pressed || finger.isConsumed ||
                                        point.x < 0f || point.x >= size.width || point.y < 0f || point.y >= size.height) break
                                    finger.consume()
                                }
                                true
                            }
                            if (cancelled == null && dialog) {
                                dialog = false
                                confirm()
                            }
                        } finally { started = 0L }
                    }
                }, contentAlignment = Alignment.Center) {
                Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress).background(colors.error.copy(alpha = .20f)))
                Text(if (started == 0L) "长按 2 秒删除" else "松开取消", color = colors.onErrorContainer, style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}
