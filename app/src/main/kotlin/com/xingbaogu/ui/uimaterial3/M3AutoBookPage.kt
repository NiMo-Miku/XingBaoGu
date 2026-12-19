package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 自动记账设置页（界面外壳）。
 *
 * 当前只呈现交互骨架，不读写持久化、不申请权限、不接入解析引擎。
 * 开关状态仅为页面内 remember 值，离开页面即丢失。
 */
@Composable
internal fun AutoBookM3(back: () -> Unit) {
    var enabled by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf(true) }
    var sms by remember { mutableStateOf(false) }
    var ocr by remember { mutableStateOf(false) }
    var autoConfirm by remember { mutableStateOf(false) }

    M3Page("自动记账", "通知 · 短信 · 屏幕识别", onBack = back) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            M3Hero {
                Text("自动记账", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("付款后自动生成账单，减少重复录入。", Modifier.padding(top = 4.dp))
            }

            M3SectionTitle("总开关")
            M3Card {
                M3SettingsRow(
                    title = "启用自动记账",
                    checked = enabled,
                    detail = "关闭后所有采集渠道暂停",
                    onCheckedChange = { enabled = it },
                )
            }

            M3SectionTitle("采集渠道")
            M3Card {
                M3SettingsRow(
                    title = "通知监听",
                    checked = notice,
                    detail = "读取支付、银行与电商类通知",
                    onCheckedChange = { notice = it },
                )
                M3SettingsRow(
                    title = "短信",
                    checked = sms,
                    detail = "银行消费与入账短信",
                    onCheckedChange = { sms = it },
                )
                M3SettingsRow(
                    title = "屏幕识别（OCR）",
                    checked = ocr,
                    detail = "需无障碍权限，覆盖没有通知的应用",
                    onCheckedChange = { ocr = it },
                )
            }
            if (enabled && (notice || sms || ocr)) {
                Text(
                    "已选渠道需要对应系统权限；权限未授予时不会采集。",
                    Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            M3SectionTitle("记录方式")
            M3Card {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    M3Pill("自动入账", autoConfirm) { autoConfirm = true }
                    M3Pill("先待确认", !autoConfirm) { autoConfirm = false }
                }
                Text(
                    if (autoConfirm) "识别成功直接写入账本，余额立即变动。" else "识别结果先进入待确认清单，确认后才写入账本。",
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            M3SectionTitle("规则")
            M3Card {
                M3ControlRow(title = "规则库", detail = "尚未接入") {
                    Text("0 条", style = MaterialTheme.typography.bodyMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    M3ActionButton("管理规则", onClick = {}, enabled = false, outlined = true)
                    M3ActionButton("导入规则", onClick = {}, enabled = false, outlined = true)
                }
                Text(
                    "规则用于从通知或截图中提取金额、商户与分类。接入解析引擎后开放。",
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            M3SectionTitle("待确认")
            M3Card {
                M3ControlRow(title = "待确认账单", detail = "识别后尚未确认的记录") {
                    Text("0 笔", style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = {}, enabled = false) { Text("查看待确认") }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                "当前为界面预览：开关状态不会保存，采集与解析尚未接入。",
                Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
