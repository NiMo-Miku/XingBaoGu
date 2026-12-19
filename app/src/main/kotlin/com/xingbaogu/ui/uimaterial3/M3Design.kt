package com.xingbaogu.ui.uimaterial3

import android.os.Build
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 主题入口。[appearance] 传 null 时跟随持久化外观（M3AppearancePrefs.appearance）；
 * 传非 null 快照时按该快照渲染（并把它作为 LocalAppearance 下发），供双主题/揭示动画等场景使用。
 */
@Composable
fun M3Theme(appearance: M3Appearance? = null, content: @Composable () -> Unit) {
    if (appearance != null) AppearanceTheme(appearance, content)
    else {
        val stored by M3AppearancePrefs.appearance.collectAsState()
        AppearanceTheme(stored, content)
    }
}

@Composable
private fun AppearanceTheme(appearance: M3Appearance, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val themeMode = appearance.mode
    val dark = when (themeMode) { 1 -> false; 2 -> true; else -> androidx.compose.foundation.isSystemInDarkTheme() }
    val dynamic = appearance.dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val activePalette = if (dynamic) null else M3Palettes.getOrNull(appearance.palette - 1)
    val system = if (!dynamic) null else if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val scheme = androidx.compose.runtime.remember(appearance, dark, system) {
        ledgerScheme(appearance, dark, activePalette, system)
    }
    val fluidTone = resolveM3FluidTone(appearance, dark, scheme, activePalette)
    val effectiveShapes = androidx.compose.runtime.remember(appearance.radius) { ledgerShapes(appearance.radius) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = androidx.compose.runtime.remember(haptic, appearance.haptics) {
        object : androidx.compose.ui.hapticfeedback.HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: androidx.compose.ui.hapticfeedback.HapticFeedbackType) {
                if (appearance.haptics) haptic.performHapticFeedback(hapticFeedbackType)
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalAppearance provides appearance,
        LocalM3FluidTone provides fluidTone,
        androidx.compose.ui.platform.LocalHapticFeedback provides feedback,
    ) {
        MaterialTheme(colorScheme = scheme, shapes = effectiveShapes, typography = ledgerTypography, content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun M3Page(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    fab: (@Composable () -> Unit)? = null,
    navigation: (@Composable () -> Unit)? = null,
    navRail: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    backHandlerEnabled: Boolean = false,
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    if (onBack != null) androidx.activity.compose.BackHandler(enabled = backHandlerEnabled, onBack = onBack)
    val rail = (navRail != null || navigation != null) && m3UsesNavRail()
    val floatingNavigation = navigation != null && !rail && LocalAppearance.current.floatingDock
    Row(Modifier.fillMaxSize()) {
        if (rail) dockProxy { (navRail ?: navigation)?.invoke() }
        Scaffold(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                        }
                    },
                    navigationIcon = { onBack?.let { back -> TextButton(back, Modifier.semantics { contentDescription = "返回" }) { Text("‹", style = MaterialTheme.typography.headlineMedium) } } },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
            bottomBar = { if (!rail && navigation != null) dockProxy { navigation() } else bottomBar?.invoke() },
            floatingActionButton = { fab?.invoke() },
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            content = { insets ->
                // Keep the full viewport; only the scrollable tail needs dock clearance.
                if (floatingNavigation) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalDockInset provides insets.calculateBottomPadding()) {
                        content(androidx.compose.foundation.layout.PaddingValues(top = insets.calculateTopPadding()))
                    }
                } else content(insets)
            },
        )
    }
}

/**
 * Inside the root pager the visible dock is drawn once by [M3PageMotion] above every page. Each page still lays
 * the very same navigation out, invisibly, so its content keeps clearing exactly the same height or width.
 */
@Composable
private fun dockProxy(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics { }) { content() }
}

internal val LocalDockCollapsed = androidx.compose.runtime.compositionLocalOf { false }

@Composable
internal fun SharedDockScroll(tab: Int, content: @Composable () -> Unit) {
    // 只重置折叠状态和手势累计量，不重建页面树或重置各页列表位置。
    val collapsed = androidx.compose.runtime.remember(tab) { androidx.compose.runtime.mutableStateOf(false) }
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toPx() }
    val connection = androidx.compose.runtime.remember(tab, threshold) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            private var distance = 0f
            private var hasDragged = false
            override fun onPostScroll(
                consumed: androidx.compose.ui.geometry.Offset,
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset {
                // 切页时上一页可能还在惯性滚动，等新手势开始再响应。
                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) hasDragged = true
                if (!hasDragged) return androidx.compose.ui.geometry.Offset.Zero
                val dy = consumed.y + available.y
                if (dy * distance < 0f) distance = 0f
                distance = (distance + dy).coerceIn(-threshold, threshold)
                if (distance <= -threshold) collapsed.value = true
                if (distance >= threshold) collapsed.value = false
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    Box(Modifier.fillMaxSize().nestedScroll(connection)) {
        androidx.compose.runtime.CompositionLocalProvider(LocalDockCollapsed provides collapsed.value) { content() }
    }
}

internal val LocalDockInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

@Composable
fun M3BottomNavigation(selected: Int, onSelect: (Int) -> Unit, collapsed: Boolean = LocalDockCollapsed.current) {
    val config = LocalConfiguration.current
    val motion = LocalAppearance.current.motion
    val floating = LocalAppearance.current.floatingDock
    val widePortrait = config.screenWidthDp >= 600 && config.screenHeightDp >= config.screenWidthDp
    val colors = MaterialTheme.colorScheme
    val labels = listOf("账单", "统计", "资产", "我的")
    val expanded by animateFloatAsState(
        targetValue = if (collapsed && !widePortrait) 0f else 1f,
        animationSpec = if (motion) androidx.compose.animation.core.tween(230) else androidx.compose.animation.core.snap(),
        label = "dockExpansion",
    )
    val line = with(androidx.compose.ui.platform.LocalDensity.current) {
        MaterialTheme.typography.labelMedium.lineHeight.toDp()
    }
    val compactHeight = maxOf(47.dp, line + 16.dp)
    val itemHeight = androidx.compose.ui.unit.lerp(compactHeight - 8.dp, maxOf(64.dp, line + 28.dp), expanded)
    val touchHeight = maxOf(48.dp, itemHeight)
    val inset = androidx.compose.ui.unit.lerp(4.dp, if (floating) 8.dp else 6.dp, expanded)
    val hiddenPadding = (touchHeight - itemHeight) / 2
    val position = LocalDockPosition.current ?: animateFloatAsState(selected.toFloat(),
        if (motion) androidx.compose.animation.core.tween(345) else androidx.compose.animation.core.snap(), label = "dock-preview")
    val track = Modifier.drawBehind {
        val p = position.value.coerceIn(0f, labels.lastIndex.toFloat())
        val width = if (widePortrait) size.width else size.width / labels.size
        val height = itemHeight.toPx()
        val slot = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) labels.lastIndex - p else p
        val x = if (widePortrait) 0f else width * slot
        val y = if (widePortrait) p * (height + 8.dp.toPx()) else (size.height - height) / 2f
        drawRoundRect(colors.primary, androidx.compose.ui.geometry.Offset(x, y),
            androidx.compose.ui.geometry.Size(width, height), androidx.compose.ui.geometry.CornerRadius(minOf(width, height) / 2f))
    }
    val destination: @Composable (Int, Modifier) -> Unit = { index, modifier ->
        val active = index == selected
        val shape = if (floating && !widePortrait) RoundedCornerShape(50) else RoundedCornerShape(26.dp)
        val ink by animateColorAsState(if (active) colors.onPrimary else colors.onSurfaceVariant,
            if (motion) androidx.compose.animation.core.tween(210) else androidx.compose.animation.core.snap(), label = "dock-ink")
        Box(modifier.height(touchHeight).clip(shape)
            .selectable(active, role = Role.Tab, onClick = { onSelect(index) }), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth().height(itemHeight).graphicsLayer {
                val near = 1f - kotlin.math.abs(position.value - index).coerceAtMost(1f)
                scaleX = .96f + .04f * near
                scaleY = scaleX
            },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (expanded > .01f) androidx.compose.foundation.Canvas(Modifier.size(22.dp * expanded)) {
                    val line = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx() * expanded)
                    val unit = size.width / 22f
                    fun point(x: Int, y: Int) = androidx.compose.ui.geometry.Offset(unit * x, unit * y)
                    when (index) {
                        0 -> { drawRoundRect(ink, point(3, 2), androidx.compose.ui.geometry.Size(16 * unit, 18 * unit), androidx.compose.ui.geometry.CornerRadius(4 * unit), style = line); for (y in listOf(8, 13)) drawLine(ink, point(7,y), point(15,y), line.width) }
                        1 -> listOf(10, 4, 7).forEachIndexed { i, y -> drawLine(ink, point(5+i*6, y), point(5+i*6, 18), 4*unit, androidx.compose.ui.graphics.StrokeCap.Round) }
                        2 -> { drawRoundRect(ink, point(2,4), androidx.compose.ui.geometry.Size(18*unit, 15*unit), androidx.compose.ui.geometry.CornerRadius(4*unit), style = line); drawCircle(ink, 2*unit, point(15,11)) }
                        else -> { drawCircle(ink, 4*unit, point(11,6), style = line); drawArc(ink, 180f, 180f, false, point(3,13), androidx.compose.ui.geometry.Size(16*unit, 13*unit), style = line) }
                    }
                }
                Text(labels[index], color = ink, style = MaterialTheme.typography.labelMedium, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
    if (widePortrait) Box(Modifier.fillMaxHeight().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(38.dp), color = colors.surfaceContainerHigh, shadowElevation = 6.dp) {
            Column(Modifier.padding(6.dp).then(track).selectableGroup().semantics { contentDescription = "主导航" }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.indices.forEach { destination(it, Modifier.width(68.dp)) }
            }
        }
    } else Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = if (floating) 12.dp else 0.dp, vertical = if (floating) 12.dp * expanded else 0.dp),
        contentAlignment = Alignment.Center) {
        Box(
            Modifier.widthIn(max = if (floating) 440.dp else androidx.compose.ui.unit.Dp.Infinity).fillMaxWidth(),
        ) {
            // Only the painted bar contracts below the minimum touch target.
            Box(Modifier.matchParentSize().padding(vertical = hiddenPadding)
                .background(colors.surfaceContainerHigh, RoundedCornerShape(if (floating) 40.dp else 0.dp)))
            Row(Modifier.fillMaxWidth().padding(inset).then(track).selectableGroup()) {
                labels.indices.forEach { destination(it, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun M3MorphFab(onClick: () -> Unit, expanded: Boolean, label: String = "记一笔", modifier: Modifier = Modifier) {
    val motion = LocalAppearance.current.motion
    val source = rememberM3OriginClick()
    val progress by animateFloatAsState(if (expanded) 1f else 0f, if (motion) spring(0.72f, 360f) else androidx.compose.animation.core.snap(), label = "fabShape")
    ExtendedFloatingActionButton(
        modifier = modifier.then(source.modifier),
        onClick = { source.invoke(onClick) }, icon = { Text("＋", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { if (!expanded) contentDescription = label }) },
        text = { Text(label, fontWeight = FontWeight.Bold) }, expanded = expanded,
        containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = RoundedCornerShape(28.dp - 12.dp * progress, 28.dp, 28.dp - 12.dp * progress, 28.dp),
    )
}

@Composable
fun AppearanceMotion(content: @Composable () -> Unit) {
    content()
}

@Composable
fun M3Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = if (LocalM3FluidTone.current.dark) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.onSurface),
    ) { Column(Modifier.padding(16.dp * LocalAppearance.current.density), content = content) }
}

@Composable
fun M3SectionTitle(title: String, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun M3Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalAppearance.current.motion
    val fill by animateColorAsState(if (selected) colors.primary else colors.surface,
        if (motion) androidx.compose.animation.core.tween(190) else androidx.compose.animation.core.snap(), label = "pill")
    val ink by animateColorAsState(if (selected) colors.onPrimary else colors.onSurface,
        if (motion) androidx.compose.animation.core.tween(190) else androidx.compose.animation.core.snap(), label = "pill-text")
    Surface(selected = selected, onClick = onClick, shape = RoundedCornerShape(50), color = fill, contentColor = ink,
        border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)) {
        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun M3Hero(content: @Composable ColumnScope.() -> Unit) {
    M3GradientHero(content = content)
}
