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
import com.xingbaogu.core.network.update.GhProxy
import com.xingbaogu.ui.format.*
import com.xingbaogu.ui.uimaterial3.DisplayPrefs
import com.xingbaogu.ui.vm.*
import com.xingbaogu.ui.uimaterial3.LocalAppearance
import com.xingbaogu.ui.uimaterial3.M3AppearancePrefs
import java.time.YearMonth
import java.util.Locale

@Composable
fun M3ManagementPage(route: String, bookId: Long, onBack: () -> Unit, onChanged: () -> Unit = {}, onDetail: (LedgerItem) -> Unit = {}, onOpenRoute: (String) -> Unit = {}, onBudget: () -> Unit = {}) {
    when (route) {
        "基础设置" -> BasicM3(onBack)
        "我的习惯" -> HabitsM3(onBack)
        "分类管理" -> CategoriesM3(onBack, onChanged)
        "账本管理" -> BooksM3(onBack, onChanged)
        "标签管理" -> TagsM3(onBack, onChanged)
        "备份与恢复", "导入导出" -> BackupsM3(bookId, onBack, onChanged)
        "WebDAV 配置" -> WebDavM3(onBack)
        "主题" -> ThemesM3(onBack, onBudget)
        "网络与行情" -> NetworkM3(onBack, onChanged)
        "自动记账" -> AutoBookM3(onBack)
        "关于" -> AboutM3(onBack)
        "搜索账单" -> SearchM3(bookId, onBack, onDetail)
        "日历" -> CalendarM3(bookId, onBack, onDetail)
        "报销" -> ReimburseM3(bookId, onBack, onChanged, onDetail)
        else -> M3Page(route.ifBlank { "设置" }, onBack = onBack) { p ->
            Column(Modifier.fillMaxSize().padding(p).padding(18.dp)) { M3Card { Text("暂无此页面：$route"); TextButton(onClick = { onOpenRoute("关于") }) { Text("关于") } } }
        }
    }
}

@Composable private fun BasicM3(back: () -> Unit) {
    var book by remember { mutableStateOf(DisplayPrefs.showBook) }; var account by remember { mutableStateOf(DisplayPrefs.showAccount) }
    var remark by remember { mutableStateOf(DisplayPrefs.showRemark) }; var child by remember { mutableStateOf(DisplayPrefs.onlyChildCategory) }; var swap by remember { mutableStateOf(DisplayPrefs.swapRemarkCategory) }
    M3Page("基础设置", "账单列表", onBack = back) { p -> Column(Modifier.fillMaxSize().padding(p).verticalScroll(rememberScrollState()).padding(18.dp)) {
        M3Card { Text("显示偏好", style = MaterialTheme.typography.titleMedium); SwitchM3("显示账本", book) { book = it; DisplayPrefs.updateShowBook(it) }; SwitchM3("显示账户", account) { account = it; DisplayPrefs.updateShowAccount(it) }; SwitchM3("显示备注", remark) { remark = it; DisplayPrefs.updateShowRemark(it) }; SwitchM3("仅显示二级分类", child) { child = it; DisplayPrefs.updateOnlyChildCategory(it) }; SwitchM3("备注与分类互换", swap) { swap = it; DisplayPrefs.updateSwapRemarkCategory(it) } }
        Text("仅影响流水展示。", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}
@Composable private fun SwitchM3(label: String, value: Boolean, change: (Boolean) -> Unit) {
    M3SettingsRow(label, value, onCheckedChange = change)
}

@Composable private fun HabitsM3(back: () -> Unit, vm: HabitViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    M3Page("我的习惯", "常用记账组合", onBack = back) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (s.loading) item { M3LoadingSkeleton(2) }; s.error?.let { item { Text(it.message(), color = MaterialTheme.colorScheme.error) } }
        if (!s.loading && s.error == null && s.items.isEmpty()) item { M3Card { Text("暂无习惯") } }
        items(s.items) { e ->
            val title = when (e) { is HabitEntry.CategoryAccount -> "${e.categoryName} · ${e.assetName}"; is HabitEntry.Transfer -> "${e.fromAssetName} → ${e.toAssetName}" }
            val (useCount, lastUsedAt) = when (e) {
                is HabitEntry.CategoryAccount -> e.habit.useCount to e.habit.lastUsedAt
                is HabitEntry.Transfer -> e.habit.useCount to e.habit.lastUsedAt
            }
            M3ListCard(title = title, detail = "$useCount 次 · ${formatDateTime(lastUsedAt)}", trailing = { M3ActionButton("删除", { vm.delete(e) }, outlined = true) })
        }
    } }
}

@Composable private fun CategoriesM3(back: () -> Unit, changed: () -> Unit, vm: CategoryManageViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState(); var message by remember { mutableStateOf<String?>(null) }; var newParent by remember { mutableStateOf(false) }; var childParent by remember { mutableStateOf<ParentCategory?>(null) }; val open = remember { mutableStateListOf<Long>() }; var migrateFrom by remember { mutableStateOf<Pair<Long, Long?>?>(null) }; var migrateTo by remember { mutableStateOf<Pair<Long, Long?>?>(null) }
    LaunchedEffect(Unit) { vm.bind() }
    LaunchedEffect(vm) { vm.messages.collect { value ->
        message = value
        if (value.startsWith("已添加") || value.startsWith("已删除") || value == "已迁移") changed()
    } }
    M3Page("分类管理", onBack = back, actions = { TextButton(onClick = { newParent = true }) { Text("新增") } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        message?.let { item { M3Card { Text(it); TextButton(onClick = { message = null }) { Text("关闭") } } } }
        item { Row { M3Pill("支出", s.type == CategoryType.EXPENSE) { vm.setType(CategoryType.EXPENSE) }; M3Pill("收入", s.type == CategoryType.INCOME) { vm.setType(CategoryType.INCOME) } } }
        if (s.loading) item { M3LoadingSkeleton(2) }; s.error?.let { item { Text(it.message(), color = MaterialTheme.colorScheme.error) } }
        items(s.parents, key = { it.id }) { c -> M3Card {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(c.name, Modifier.weight(1f).clickable { if (!open.add(c.id)) open.remove(c.id) }); TextButton(onClick = { childParent = c }) { Text("＋子类") }; TextButton(onClick = { migrateFrom = c.id to null }, enabled = !c.hide) { Text("迁移") }; TextButton(onClick = { vm.deleteParent(c.id); changed() }, enabled = !c.hide) { Text("删除") } }
            if (c.id in open) s.childrenByParent[c.id].orEmpty().forEach { child -> Row(verticalAlignment = Alignment.CenterVertically) { Text(child.name, Modifier.weight(1f)); TextButton(onClick = { migrateFrom = c.id to child.id }, enabled = !child.hide) { Text("迁移") }; TextButton(onClick = { vm.deleteChild(child.id); changed() }, enabled = !child.hide) { Text("移除") } } }
        } }
    } }
    // 分类迁移：先选目标（一级或其子类），再二次确认；迁移后来源分类若无其他引用即可删除。
    migrateFrom?.let { (fromParent, fromChild) -> if (migrateTo == null) {
        val sourceName = (s.parents.firstOrNull { it.id == fromParent }?.name ?: "") + (fromChild?.let { id -> s.childrenByParent[fromParent].orEmpty().firstOrNull { it.id == id }?.let { " / $it" } } ?: "")
        AlertDialog(onDismissRequest = { migrateFrom = null }, title = { Text("迁移「$sourceName」到…") }, text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("账单、周期、订阅、预算与记账习惯会一起改挂。", style = MaterialTheme.typography.bodySmall)
                s.parents.filter { !it.hide && (it.id != fromParent || fromChild != null) }.forEach { p ->
                    Text(p.name, Modifier.fillMaxWidth().clickable { migrateTo = p.id to null }.padding(vertical = 10.dp), style = MaterialTheme.typography.titleSmall)
                    s.childrenByParent[p.id].orEmpty().filter { !it.hide && !(p.id == fromParent && it.id == fromChild) }.forEach { ch ->
                        Text("　${ch.name}", Modifier.fillMaxWidth().clickable { migrateTo = p.id to ch.id }.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }, confirmButton = {}, dismissButton = { TextButton({ migrateFrom = null }) { Text("取消") } })
    } else {
        val (toParent, toChild) = migrateTo!!
        val targetName = (s.parents.firstOrNull { it.id == toParent }?.name ?: "") + (toChild?.let { id -> s.childrenByParent[toParent].orEmpty().firstOrNull { it.id == id }?.let { " / $it" } } ?: "（仅一级）")
        AlertDialog(onDismissRequest = { migrateTo = null }, title = { Text("确认迁移到「$targetName」？") }, text = { Text("迁移会改写这些记录的分类归属，操作不可自动撤销。分类本身保留，迁移后可手动删除来源分类。") },
            confirmButton = { Button({ vm.migrateCategory(fromParent, fromChild, toParent, toChild); migrateFrom = null; migrateTo = null; changed() }) { Text("确认迁移") } },
            dismissButton = { TextButton({ migrateTo = null }) { Text("返回") } })
    } }
    if (newParent) NameM3("新增分类", { newParent = false }) { vm.addParent(it); changed(); newParent = false }
    childParent?.let { c -> NameM3("添加子分类", { childParent = null }) { vm.addChild(c.id, it); changed(); childParent = null } }
}

@Composable private fun BooksM3(back: () -> Unit, changed: () -> Unit, vm: BookManageViewModel = hiltViewModel(), sessionVm: LedgerSessionViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState(); val session by sessionVm.state.collectAsState(); var msg by remember { mutableStateOf<String?>(null) }; var delete by remember { mutableLongStateOf(0) }
    LaunchedEffect(vm) { vm.messages.collect { msg = it } }
    M3Page("账本管理", onBack = back, actions = { TextButton(onClick = { vm.openEditor() }) { Text("新增") } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        msg?.let { item { M3Card { Text(it); TextButton(onClick = { msg = null }) { Text("关闭") } } } }; if (s.loading) item { M3LoadingSkeleton(2) }
        if (s.books.isEmpty() && !s.loading) item { M3Card { Text("还没有账本") } }
        items(s.books, key = { it.id }) { b -> M3ListCard(title = b.name, detail = if (session.activeBookId == b.id) "当前账本" else "账本", trailing = { TextButton(onClick = { vm.selectBook(b.id); changed() }) { Text("切换") }; TextButton(onClick = { vm.openEditor(b) }) { Text("改名") }; TextButton(onClick = { delete = b.id }, enabled = !b.hide) { Text("删除") } }) }
        s.editor?.let { e -> item { M3Card { M3FormField(e.name, vm::editName, "账本名称", isError = e.error != null, supportingText = { e.error?.let { Text(it) } }); Row { TextButton(onClick = vm::closeEditor) { Text("取消") }; M3ActionButton("保存", onClick = { vm.save(); changed() }, enabled = !s.writing && e.name.isNotBlank()) } } } }
    } }
    if (delete > 0) AlertDialog(onDismissRequest = { delete = 0 }, title = { Text("删除账本？") }, text = { Text("有关联数据的账本不能删除。") }, confirmButton = { TextButton(onClick = { vm.deleteBook(delete); changed(); delete = 0 }) { Text("删除") } }, dismissButton = { TextButton(onClick = { delete = 0 }) { Text("取消") } })
}

@Composable private fun TagsM3(back: () -> Unit, changed: () -> Unit, vm: TagManageViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState(); val msg by vm.messages.collectAsState(); var add by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<com.xingbaogu.core.model.Tag?>(null) }
    var deleting by remember { mutableStateOf<com.xingbaogu.core.model.Tag?>(null) }
    LaunchedEffect(msg) { if (msg == "已添加" || msg == "已删除" || msg == "已修改") changed() }
    M3Page("标签管理", onBack = back, actions = { TextButton(onClick = { add = true }) { Text("新增") } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        msg?.let { item { M3Card { Text(it); TextButton(onClick = vm::consumeMessage) { Text("关闭") } } } }; if (s.loading) item { M3LoadingSkeleton(2) }; if (!s.loading && msg == null && s.tags.isEmpty()) item { M3Card { Text("暂无标签") } }
        items(s.tags, key = { it.id }) { t -> M3Card { Row(verticalAlignment = Alignment.CenterVertically) { Text(t.name, Modifier.weight(1f)); M3ActionButton("改名", { rename = t }, outlined = true); M3ActionButton("删除", { deleting = t }, outlined = true) } } }
    } }
    if (add) NameM3("新建标签", { add = false }) { vm.consumeMessage(); vm.add(it); add = false }
    rename?.let { tag ->
        var name by remember(tag.id) { mutableStateOf(tag.name) }
        AlertDialog(onDismissRequest = { rename = null }, title = { Text("修改标签") },
            text = { M3FormField(name, { name = it }, "标签名称") },
            confirmButton = { TextButton({ vm.consumeMessage(); vm.rename(tag, name); rename = null }, enabled = name.isNotBlank()) { Text("保存") } },
            dismissButton = { TextButton({ rename = null }) { Text("取消") } })
    }
    deleting?.let { tag ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除「${tag.name}」？") },
            confirmButton = { TextButton({ vm.consumeMessage(); vm.delete(tag); deleting = null }) { Text("删除") } },
            dismissButton = { TextButton({ deleting = null }) { Text("取消") } })
    }
}

@Composable private fun WebDavM3(back: () -> Unit, vm: WebDavViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState(); val msg by vm.messages.collectAsState(); var url by remember { mutableStateOf("") }; var user by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }
    LaunchedEffect(s.settings) { url = s.settings.url.orEmpty(); user = s.settings.user.orEmpty() }
    M3Page("WebDAV 配置", onBack = back) { p -> Column(Modifier.fillMaxSize().padding(p).verticalScroll(rememberScrollState()).padding(16.dp)) { M3Card {
        M3FormField(url, { url = it }, "服务器地址"); M3FormField(user, { user = it }, "用户名"); M3FormField(pass, { pass = it }, "密码")
        Text(if (s.settings.hasCredential) "凭据已保存" else "未配置", Modifier.padding(top = 6.dp)); Row { Button(onClick = { vm.save(url, user, pass); pass = "" }, enabled = !s.working && url.isNotBlank()) { Text("保存") }; OutlinedButton(onClick = { vm.test(url, user, pass) }, enabled = !s.working && url.isNotBlank()) { Text("测试连接") }; TextButton(onClick = vm::clear) { Text("清除") } }; msg?.let { Text(it) }
    } } }
}

@Composable private fun NetworkM3(back: () -> Unit, changed: () -> Unit, vm: NetworkSettingsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState(); LaunchedEffect(Unit) { vm.refresh() }
    M3Page("网络与行情", onBack = back) { p -> Column(Modifier.fillMaxSize().padding(p).verticalScroll(rememberScrollState()).padding(16.dp)) { M3Card {
        val browser = androidx.compose.ui.platform.LocalUriHandler.current
        var unavailable by remember { mutableStateOf(false) }
        M3SectionTitle("行情来源 · 浏览器打开")
        listOf("天天基金（东方财富）" to "https://fund.eastmoney.com/", "新浪财经" to "https://finance.sina.com.cn/", "腾讯财经" to "https://finance.qq.com/").forEach { (label, url) ->
            TextButton({ unavailable = runCatching { browser.openUri(url) }.isFailure }) { Text("$label ↗") }
        }
        if (unavailable) Text("无法打开浏览器")
        SwitchM3("允许联网", s.enableNetwork, vm::setNetworkEnabled); SwitchM3("自动同步基金收益", s.enableMarketSync, vm::setMarketSyncEnabled); Text("同步间隔：${s.marketSyncInterval} 小时")
        Row { listOf(12, 24, 48, 168).forEach { h -> TextButton(onClick = { vm.setMarketSyncInterval(h) }) { Text(if (h == s.marketSyncInterval) "✓$h" else "$h") } } }
        Text("绑定 ${s.bindingCount} 个 · ${s.lastSyncAt?.let(::formatDateTime) ?: "未同步"}", style = MaterialTheme.typography.bodySmall); Button(onClick = { vm.syncNow(changed) }, enabled = !s.syncing && s.enableNetwork && s.enableMarketSync) { if (s.syncing) M3LoadingDots(size = 6.dp) else Text("立即同步") }; s.notice?.let { Text(it) }; s.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
    } } }
}

/** 关于页：当前与最新版本、更新日志、手动检查更新、gh 代理切换与下载安装。 */
@Composable private fun AboutM3(back: () -> Unit, vm: com.xingbaogu.ui.vm.UpdateViewModel = hiltViewModel()) {
    val u by vm.state.collectAsState()
    val message by vm.messages.collectAsState(initial = null)
    var proxyDialog by remember { mutableStateOf(false) }
    var expandNotes by remember { mutableStateOf(false) }
    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.refreshProxy() }
    val info = u.info
    M3Page("关于", "杏鲍菇 · 个人记账", onBack = back, bottomBar = { androidx.compose.material3.SnackbarHost(snack) }) { p -> Column(Modifier.fillMaxSize().padding(p).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        M3Hero { Text("杏鲍菇", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Text("让每一笔日常都清晰可见。") }
        M3Card {
            Text("应用版本", style = MaterialTheme.typography.titleMedium)
            Text("当前 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", Modifier.padding(top = 4.dp))
            if (info != null) Text(
                if (info.hasNew) "最新 ${info.release.version} · 有新版本可用" else "已是最新版本",
                Modifier.padding(top = 2.dp),
                color = if (info.hasNew) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::checkNow, enabled = !u.busy) { Text(if (u.checking) "检查中…" else "检查更新") }
                if (info?.hasNew == true) Button(onClick = vm::downloadAndInstall, enabled = !u.busy) { Text(if (u.progress != null) "下载中…" else "下载更新") }
            }
            u.progress?.let { progress ->
                androidx.compose.material3.LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().padding(top = 8.dp))
                Text("已下载 ${(progress * 100).toInt()}%", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall)
            }
            u.error?.let { Text(it, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        if (info != null && info.release.notes.isNotBlank()) M3Card {
            Text("更新日志 ${info.release.version}", style = MaterialTheme.typography.titleMedium)
            Text(
                info.release.notes, Modifier.padding(top = 6.dp).then(if (expandNotes) Modifier else Modifier.heightIn(max = 180.dp)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (!expandNotes) TextButton(onClick = { expandNotes = true }) { Text("展开全部") } else TextButton(onClick = { expandNotes = false }) { Text("收起") }
        }
        M3Card {
            Text("下载代理", style = MaterialTheme.typography.titleMedium)
            Text("直连 GitHub 失败时，版本检查和更新包下载都会改走所选代理；部分代理不转发版本接口，此时检查仍会失败。", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(if (u.proxy.enabled) u.proxy.prefix else "不使用代理", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { proxyDialog = true }) { Text("切换") }
            }
        }
        M3Card { Text("隐私与数据"); Text("账本保存在本机。启用网络同步前请确认服务配置，并定期备份。检查更新只会访问 GitHub 的发布信息。") }
    } }
    if (proxyDialog) {
        var custom by remember { mutableStateOf(u.proxy.prefix.takeIf { it.isNotBlank() && GhProxy.PRESETS.none { p -> p.second == it } }.orEmpty()) }
        AlertDialog(onDismissRequest = { proxyDialog = false }, title = { Text("选择下载代理") }, text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                GhProxy.PRESETS.forEach { (label, prefix) ->
                    Row(Modifier.fillMaxWidth().clickable { vm.setProxy(prefix); proxyDialog = false }.padding(vertical = 10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(selected = u.proxy.prefix == prefix, onClick = null)
                        Text(label, Modifier.padding(start = 8.dp))
                    }
                }
                androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("自定义前缀", style = MaterialTheme.typography.labelLarge)
                M3FormField(custom, { custom = it }, "自定义代理前缀（https://…/）")
                Button(onClick = { if (custom.startsWith("https://")) { vm.setProxy(custom); proxyDialog = false } }, modifier = Modifier.padding(top = 8.dp), enabled = custom.startsWith("https://")) { Text("使用自定义") }
            }
        }, confirmButton = {}, dismissButton = { TextButton({ proxyDialog = false }) { Text("取消") } })
    }
}

@Composable private fun SearchM3(bookId: Long, back: () -> Unit, detail: (LedgerItem) -> Unit, vm: SearchViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState(); var q by androidx.compose.runtime.saveable.rememberSaveable(bookId) { mutableStateOf("") }; LaunchedEffect(bookId) { vm.bind(bookId); vm.search(q) }
    M3Page("搜索账单", onBack = back) { p -> Column(Modifier.fillMaxSize().padding(p)) {
        M3FormField(q, { q = it; vm.search(it) }, "搜索当前账本", Modifier.padding(12.dp), trailingIcon = { if (q.isNotEmpty()) TextButton({ q = ""; vm.search("") }) { Text("清空") } })
        if (!s.searching && q.isNotBlank() && s.error == null) Text("找到 ${s.items.size} 条（最多展示 100 条）", Modifier.padding(horizontal = 16.dp))
        when { s.searching -> Box(Modifier.padding(16.dp)) { M3LoadingDots() }; s.error != null -> Text(s.error?.message().orEmpty()); q.isBlank() -> Text("输入关键词开始搜索", Modifier.padding(16.dp)); s.items.isEmpty() -> Text("没有匹配结果", Modifier.padding(16.dp)); else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(s.items, key = { "${it.entryId.kind}-${it.entryId.id}" }) { e -> M3LedgerRow(e) { detail(e) } } } }
    } }
}

@Composable private fun ReimburseM3(bookId: Long, back: () -> Unit, changed: () -> Unit, detail: (LedgerItem) -> Unit, vm: ReimburseViewModel = hiltViewModel(), sessionVm: LedgerSessionViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState(); val session by sessionVm.state.collectAsState(); var target by remember { mutableStateOf<LedgerItem.Bill?>(null) }; LaunchedEffect(bookId) { vm.bind(bookId) }
    val summary = reimburseSummary(s.pending, s.done)
    M3Page("报销", onBack = back) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { M3Hero {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AccountMetric("可报销", summary.pending, Modifier.weight(1f))
                AccountMetric("已报销", summary.done, Modifier.weight(1f))
            }
            if (summary.hasExcess) Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                AccountMetric("超额报销", summary.excess, Modifier.weight(1f), MaterialTheme.colorScheme.error)
            }
        } }
        item { M3SectionTitle("可报销 · ${s.pending.size}") }; if (s.loading) item { M3LoadingSkeleton(2) }; s.error?.let { item { M3Card { Text(it.message()); TextButton(onClick = vm::load) { Text("重试") } } } }
        val pending = s.pending.filterIsInstance<LedgerItem.Bill>(); if (!s.loading && pending.isEmpty()) item { M3Card { Text("暂无待报销账单") } }
        items(pending, key = { "p-${it.bill.id}" }) { b -> M3Card { Text(b.m3ReimbursementDisplayTitle() ?: b.childCategoryName.ifBlank { b.parentCategoryName }, style = MaterialTheme.typography.titleMedium); Text("${b.parentCategoryName} · ${formatDate(b.bill.time)} · ¥${moneyM3(b.bill.amount)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Row { M3ActionButton("报销", onClick = { target = b }); TextButton(onClick = { detail(b) }) { Text("详情") } } } }
        item { M3SectionTitle("已报销 · ${s.done.size}") }; items(s.done.filterIsInstance<LedgerItem.Bill>(), key = { "d-${it.bill.id}" }) { b -> M3Card { Text(b.m3ReimbursementDisplayTitle() ?: b.childCategoryName.ifBlank { b.parentCategoryName }); Text("已报销 ¥${moneyM3(b.bill.reimbursementAmount ?: 0.0)}"); TextButton(onClick = { detail(b) }) { Text("详情") } } }
    } }
    target?.let { b -> ReimburseDialogM3(b, session.assets.filter { it.bookId == bookId && !it.hide }, s.working, { target = null }) { amount, asset -> vm.doReimburse(b.bill.id, amount, asset) { target = null; changed() } } }
}

private fun moneyM3(v: Double) = String.format(Locale.CHINA, "%.0f", kotlin.math.abs(v))

@Composable
private fun NameM3(title: String, dismiss: () -> Unit, save: (String) -> Unit) {
    M3TextInputDialog(title, "名称", dismiss, onSave = save)
}
