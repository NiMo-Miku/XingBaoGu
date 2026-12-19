package com.xingbaogu.ui.uimaterial3

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot

/**
 * Root pages live in a HorizontalPager so adjacent tabs can be swiped. The dock is not part of any page:
 * [dock] is drawn once, above the pager, so it stays where it is while pages slide underneath.
 * [LocalDockPosition] exposes the continuous scroll position so the dock's indicator can follow the finger.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun M3PageMotion(
    page: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onChange: ((Int) -> Unit)? = null,
    dock: (@Composable () -> Unit)? = null,
    content: @Composable (Int) -> Unit,
) {
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = page) { 4 }
    val motion = LocalAppearance.current.motion
    val requested = androidx.compose.runtime.rememberUpdatedState(page)
    // The page a dock tap is scrolling to. While it is set, the pages passed on the way are not reported back:
    // rewriting `page` mid-flight would restart the effect below and cancel the scroll between two pages.
    val pending = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    val dragging = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is androidx.compose.foundation.interaction.DragInteraction.Start -> { pending.value = null; dragging.value = true }
                is androidx.compose.foundation.interaction.DragInteraction.Stop -> dragging.value = false
                is androidx.compose.foundation.interaction.DragInteraction.Cancel -> dragging.value = false
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.currentPage }.collect { current ->
            val target = pending.value
            if (target == null || target == current) {
                pending.value = null
                if (requested.value != current) onChange?.invoke(current)
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(page, motion) {
        // A drag in progress owns the pager; it reports its own page as it goes.
        if ((pager.currentPage != page || pager.currentPageOffsetFraction != 0f) && !dragging.value) {
            pending.value = page
            if (motion) pager.animateScrollToPage(page) else pager.scrollToPage(page)
        }
    }
    val position = androidx.compose.runtime.derivedStateOf { pager.currentPage + pager.currentPageOffsetFraction }
    androidx.compose.foundation.layout.Box(modifier) {
        androidx.compose.runtime.CompositionLocalProvider(LocalM3ExternalDock provides true, LocalDockPosition provides position) {
            androidx.compose.foundation.pager.HorizontalPager(state = pager, userScrollEnabled = enabled, modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1, key = { it }) { index -> content(index) }
        }
        if (dock != null) androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(),
            contentAlignment = if (m3UsesNavRail()) Alignment.CenterStart else Alignment.BottomCenter) {
            androidx.compose.runtime.CompositionLocalProvider(LocalDockPosition provides position) { dock() }
        }
    }
}

internal val LocalDockPosition: androidx.compose.runtime.ProvidableCompositionLocal<androidx.compose.runtime.State<Float>?> =
    androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<Float>?> { null }
/** Set inside the root pager: pages lay their navigation out invisibly; the visible dock is drawn by [M3PageMotion]. */
internal val LocalM3ExternalDock: androidx.compose.runtime.ProvidableCompositionLocal<Boolean> =
    androidx.compose.runtime.staticCompositionLocalOf<Boolean> { false }

/** Same rule as [M3BottomNavigation]: wide portrait screens use a left rail instead of a bottom bar. */
@Composable
internal fun m3UsesNavRail(): Boolean {
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    return config.screenWidthDp >= 600 && config.screenHeightDp >= config.screenWidthDp
}

/** Subtle ambient emphasis, fully disabled by the reduced motion preference. */
@Composable
fun M3BreathingLayer(enabled: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (enabled) {
        val transition = rememberInfiniteTransition(label = "ambient-breathing")
        val scale = transition.animateFloat(
            initialValue = 0.992f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = tween(2800, easing = FastOutSlowInEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "ambient-breath-scale",
        )
        androidx.compose.foundation.layout.Box(modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) { content() }
    } else androidx.compose.foundation.layout.Box(modifier) { content() }
}

/** Low cost ambient gradient that gives the shell a living surface without animating every card. */
@Composable
fun M3AmbientBackground(enabled: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (!enabled) {
        Box(modifier) { content() }
        return
    }
    val transition = rememberInfiniteTransition(label = "ambient-gradient")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = tween(12000, easing = FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "ambient-gradient-phase",
    )
    val a = 0.035f + phase.value * 0.025f
    Box(modifier.background(Brush.linearGradient(listOf(
        Color(0xFF4D9A8B).copy(alpha = a),
        Color.Transparent,
        Color(0xFFE18A72).copy(alpha = a),
    )))) { content() }
}

internal data class M3Origin(
    val left: Float, val top: Float, val width: Float, val height: Float,
    val containerColor: Color? = null,
    val shape: androidx.compose.ui.graphics.Shape? = null,
)
internal class M3OriginScope {
    var clicked: M3Origin? = null
        private set

    fun withClick(origin: M3Origin?, action: () -> Unit) {
        val prior = clicked
        clicked = origin
        try { action() } finally { clicked = prior }
    }
}
internal val LocalM3Origin = androidx.compose.runtime.compositionLocalOf<M3OriginScope?> { null }
internal val LocalM3PageActive = androidx.compose.runtime.compositionLocalOf { true }

internal class M3OriginClick(
    private val host: M3OriginScope?,
    private val containerColor: Color?,
    private val shape: androidx.compose.ui.graphics.Shape?,
) {
    private var coordinates: androidx.compose.ui.layout.LayoutCoordinates? = null
    val modifier = if (host == null) Modifier else Modifier.onGloballyPositioned { coordinates = it }

    fun invoke(action: () -> Unit) {
        val rect = coordinates?.takeIf { it.isAttached }?.boundsInRoot()
        val origin = rect?.takeIf { it.width > 0f && it.height > 0f }?.let {
            M3Origin(it.left, it.top, it.width, it.height, containerColor, shape)
        }
        if (host == null) action() else host.withClick(origin, action)
    }
}

@Composable
internal fun rememberM3OriginClick(
    containerColor: Color? = null,
    shape: androidx.compose.ui.graphics.Shape? = null,
): M3OriginClick {
    val host = LocalM3Origin.current
    return androidx.compose.runtime.remember(host, containerColor, shape) { M3OriginClick(host, containerColor, shape) }
}
