package com.xingbaogu.ui.uimaterial3

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.xingbaogu.BuildConfig
import com.xingbaogu.core.model.Asset
import com.xingbaogu.core.model.ParentCategory
import com.xingbaogu.core.model.backup.BackupEntry
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.enums.CategoryType
import com.xingbaogu.core.model.habit.HabitEntry
import com.xingbaogu.ui.format.*
import com.xingbaogu.ui.uimaterial3.DisplayPrefs
import com.xingbaogu.ui.vm.*
import com.xingbaogu.ui.uimaterial3.LocalAppearance
import com.xingbaogu.ui.uimaterial3.M3AppearancePrefs
import java.time.YearMonth
import java.util.Locale

@Composable internal fun BackupsM3(bookId: Long, back: () -> Unit, changed: () -> Unit,
    vm: BackupViewModel = hiltViewModel(), csv: ImportExportViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    val c by csv.state.collectAsState()
    val message by vm.messages.collectAsState()
    val csvMessage by csv.messages.collectAsState()
    val busy = s.working || c.working
    val ready = !busy && s.restorePreview == null && c.preview == null
    val resolver = androidx.compose.ui.platform.LocalContext.current.contentResolver
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            val name = runCatching {
                resolver.query(it, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.getOrNull() ?: "backup.zip"
            vm.previewRestore(it.toString(), name)
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { csv.exportCsv(bookId, it.toString()) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { csv.previewImport(it.toString()) }
    }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vm) { vm.refresh() }
    val homePrefs = homePreferences()
    LaunchedEffect(s.restoreCompleted, s.cleared, message) {
        message?.let { notice = it }
        if (s.cleared) {
            val edit = homePrefs.edit()
            homePrefs.all.keys.filter { it.startsWith("monthly_budget") || it.startsWith("show_budget") }.forEach { edit.remove(it) }
            edit.apply()
            changed()
        }
        if (s.restoreCompleted) { changed(); vm.refresh() }
        if (message != null || s.restoreCompleted || s.cleared) vm.consumeMessage()
    }
    LaunchedEffect(csvMessage) {
        csvMessage?.let {
            notice = it
            if (it.startsWith("已导入")) changed()
            csv.consumeMessage()
        }
    }
    val exit: () -> Unit = {
        if (!busy) when {
            s.restorePreview != null -> vm.cancelRestore()
            c.preview != null -> csv.cancelImport()
            else -> back()
        }
    }
    androidx.activity.compose.BackHandler(enabled = LocalM3PageActive.current, onBack = exit)
    M3Page("备份与恢复", "本地归档与账单导入", onBack = exit) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (busy || s.loading) item { M3LoadingSkeleton(2) }
            notice?.let { item { Text(it) } }
            item { M3Card {
                M3SectionTitle("完整备份")
                Button(onClick = vm::create, enabled = ready) { Text("立即本地备份") }
                OutlinedButton(onClick = { zip.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }, enabled = ready) { Text("从 ZIP 恢复") }
                s.restorePreview?.let { preview ->
                    Text(preview.entry.name)
                    Text("${formatDateTime(preview.manifest.createdAt)} · ${preview.manifest.recordCount} 条记录")
                    if (preview.requiresMigration) Text("恢复时将迁移旧版数据")
                    Text("确认后将替换当前全部数据", color = MaterialTheme.colorScheme.error)
                    Row {
                        Button(onClick = { vm.confirmRestore() }, enabled = !busy) { Text("确认恢复") }
                        TextButton(onClick = { vm.cancelRestore() }, enabled = !busy) { Text("取消") }
                    }
                }
            } }
            item { M3Card {
                M3SectionTitle("账单导入导出")
                Button(onClick = { export.launch("xingbaogu-${System.currentTimeMillis()}.csv") }, enabled = ready && bookId > 0) { Text("导出当前账本") }
                OutlinedButton(onClick = { pick.launch(com.xingbaogu.storage.LedgerImportDocuments.mimeTypes()) }, enabled = ready) { Text("导入 CSV / XLS / XLSX") }
                c.preview?.let { preview ->
                    Text(when (preview.format) {
                        com.xingbaogu.core.model.backup.ImportFormat.EXCEL_XLS -> "Excel · XLS"
                        com.xingbaogu.core.model.backup.ImportFormat.EXCEL_XLSX -> "Excel · XLSX"
                        com.xingbaogu.core.model.backup.ImportFormat.TABLE_CSV -> "表格 · CSV"
                        else -> "杏鲍菇 CSV"
                    }, style = MaterialTheme.typography.titleMedium)
                    Text("可导入 ${preview.importableCount} 条，跳过 ${preview.skippedCount} 条")
                    if (preview.summary.isNotEmpty()) Text(preview.summary, style = MaterialTheme.typography.bodyMedium)
                    preview.errors.take(5).forEach { error ->
                        val row = error.location as? com.xingbaogu.core.model.backup.ImportLocation.FileRow
                        Text("第 ${row?.lineNumber} 行：${error.message}", color = MaterialTheme.colorScheme.error)
                    }
                    Row {
                        Button(onClick = csv::confirmImport, enabled = !busy && preview.importableCount > 0) { Text("确认导入") }
                        TextButton(onClick = csv::cancelImport, enabled = !busy) { Text("取消") }
                    }
                }
            } }
            item { M3SectionTitle("本地归档 (${s.entries.size})") }
            items(s.entries, key = { it.archiveId }) { BackupRowM3(it) }
            item {
                Spacer(Modifier.height(12.dp))
                M3Card {
                    M3SectionTitle("账本数据")
                    Text("清空本机所有账本，保留已有备份。", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    ClearLedgerAction(ready && !s.loading, vm::clearLedger)
                }
            }
        }
    }
}
@Composable private fun BackupRowM3(e: BackupEntry) { M3Card { Text(e.name); Text("${e.modifiedAt?.let(::formatDateTime) ?: "时间未知"} · ${e.sizeBytes?.let { "${it / 1024} KB" } ?: ""}", style = MaterialTheme.typography.bodySmall) } }
