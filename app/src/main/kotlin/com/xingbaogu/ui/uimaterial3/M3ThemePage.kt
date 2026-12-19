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

@Composable internal fun ThemesM3(back: () -> Unit, onBudget: () -> Unit) {
    val current by M3AppearancePrefs.appearance.collectAsState()
    M3Page("主题", "为界面调出喜欢的颜色与手感", onBack = back) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp * current.density), verticalArrangement = Arrangement.spacedBy(12.dp * current.density)) {
            M3Hero {
                Text(M3Palettes.getOrNull(current.palette - 1)?.name ?: "青绿 × 珊瑚", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("即时预览已开启，设置单独保存在本机。")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = M3AppearancePrefs::reset) { Text("重置外观") }
                }
            }
            HomeSettings(onBudget)
            M3Card {
                M3SectionTitle("明暗模式")
                Row { listOf("跟随系统", "浅色", "深色").forEachIndexed { index, label -> M3Pill(label, current.mode == index) { M3ThemeSwitch.request(index) } } }
                ThemeSwitchM3("跟随系统动态取色", current.dynamic) { enabled -> M3AppearancePrefs.update { it.copy(dynamic = enabled) } }
            }
            M3Card {
                M3SectionTitle("主题调色盘")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    (listOf<M3Palette?>(null) + M3Palettes).forEachIndexed { index, option ->
                        val selected = current.palette == index
                        val scale by androidx.compose.animation.core.animateFloatAsState(if (selected) 1f else 0.92f, if (current.motion) androidx.compose.animation.core.spring() else androidx.compose.animation.core.snap(), label = "paletteScale")
                        Column(Modifier.width(84.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clickable { M3AppearancePrefs.update { it.copy(palette = index, dynamic = false) } }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                Modifier.fillMaxWidth().height(54.dp),
                                shape = MaterialTheme.shapes.large,
                                color = androidx.compose.ui.graphics.Color.Transparent,
                                border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                                shadowElevation = if (selected) 4.dp else 0.dp,
                            ) {
                                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(
                                    option?.let { androidx.compose.ui.graphics.Color(it.gradientStart) } ?: MaterialTheme.colorScheme.primaryContainer,
                                    option?.let { androidx.compose.ui.graphics.Color(it.gradientEnd) } ?: MaterialTheme.colorScheme.tertiaryContainer,
                                ))))
                            }
                            Text(option?.name ?: "默认", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Text("对比度 ${(current.contrast * 100).toInt()}%", Modifier.padding(top = 10.dp))
                Slider(current.contrast, { value -> M3AppearancePrefs.update { it.copy(contrast = value) } }, valueRange = -1f..1f)
            }
            M3Card {
                M3SectionTitle("收支与显示")
                ThemeSwitchM3("纯黑背景（深色模式）", current.pureBlack) { enabled -> M3AppearancePrefs.update { it.copy(pureBlack = enabled) } }
                ThemeSwitchM3("交换收入与支出颜色", current.reverse) { enabled -> M3AppearancePrefs.update { it.copy(reverse = enabled) } }
                Text("圆角 ${(current.radius * 100).toInt()}%")
                Slider(current.radius, { value -> M3AppearancePrefs.update { it.copy(radius = value) } }, valueRange = 0f..1f)
                Text("界面密度 ${(current.density * 100).toInt()}%")
                Slider(current.density, { value -> M3AppearancePrefs.update { it.copy(density = value) } }, valueRange = .75f..1.25f)
            }
            M3Card {
                M3SectionTitle("交互动效")
                ThemeSwitchM3("悬浮底栏", current.floatingDock) { enabled -> M3AppearancePrefs.update { it.copy(floatingDock = enabled) } }
                ThemeSwitchM3("形变动效", current.motion) { enabled -> M3AppearancePrefs.update { it.copy(motion = enabled) } }
                ThemeSwitchM3("触觉反馈", current.haptics) { enabled -> M3AppearancePrefs.update { it.copy(haptics = enabled) } }
            }
        }
    }
}


@Composable private fun ThemeSwitchM3(label: String, value: Boolean, change: (Boolean) -> Unit) {
    M3SettingsRow(label, value, onCheckedChange = change)
}
