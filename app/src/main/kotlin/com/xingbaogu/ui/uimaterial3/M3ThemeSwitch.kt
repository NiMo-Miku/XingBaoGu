package com.xingbaogu.ui.uimaterial3

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 明暗主题切换请求；[anchor] 为揭示起点（窗口坐标，通常是被点击按钮的中心）。 */
data class M3ThemeSwitchRequest(
    val mode: Int,
    val anchor: Offset? = null,
)

/**
 * 明暗主题切换的统一入口。
 *
 * 直接写 [M3AppearancePrefs] 会整屏同时变色；走这里则先给当前界面拍一张快照，
 * 再用扩散圆把新主题「揭示」出来：圆形经过的区域才是新配色。
 */
@Stable
object M3ThemeSwitch {
    private val _request = MutableStateFlow<M3ThemeSwitchRequest?>(null)
    val request: StateFlow<M3ThemeSwitchRequest?> = _request.asStateFlow()

    /** 把明暗模式切到 [mode]（0 跟随系统 / 1 浅色 / 2 深色）。 */
    fun request(mode: Int, anchor: Offset? = null) {
        if (M3AppearancePrefs.appearance.value.mode == mode) return
        _request.compareAndSet(null, M3ThemeSwitchRequest(mode, anchor))
    }

    internal fun consume() {
        _request.value = null
    }
}

private tailrec fun Context.hostWindow(): Window? = when (this) {
    is Activity -> window
    is ContextWrapper -> baseContext.hostWindow()
    else -> null
}

/** 只在点按时复制本应用窗口中的内容区，包括单独合成的滚动层和渐变层。 */
private suspend fun oldFrame(window: Window?, bounds: Rect): ImageBitmap? {
    if (window == null || bounds.isEmpty || !window.decorView.isAttachedToWindow) return null
    val region = android.graphics.Rect(bounds.left.roundToInt(), bounds.top.roundToInt(),
        bounds.right.roundToInt(), bounds.bottom.roundToInt())
    if (region.isEmpty) return null
    val result = CompletableDeferred<Int>()
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    try {
        PixelCopy.request(window, region, bitmap, { result.complete(it) }, Handler(Looper.getMainLooper()))
    } catch (_: IllegalArgumentException) {
        return null
    }
    return if (withTimeoutOrNull(220L) { result.await() } == PixelCopy.SUCCESS) bitmap.asImageBitmap() else null
}

/** 新主题只组合一次。旧帧从触点向最远的屏幕角逐渐让出画面。 */
@Composable
internal fun M3LiquidThemeHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val request by M3ThemeSwitch.request.collectAsState()
    val view = LocalView.current
    val surface = MaterialTheme.colorScheme.surface
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var oldColor by remember { mutableStateOf(surface) }
    var anchor by remember { mutableStateOf(Offset.Zero) }
    var revealing by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val mask = remember { Path() }

    LaunchedEffect(request) {
        val pending = request ?: return@LaunchedEffect
        try {
            if (M3AppearancePrefs.appearance.value.motion && !bounds.isEmpty) {
                val region = bounds
                anchor = pending.anchor?.minus(region.topLeft)?.takeIf { it.x.isFinite() && it.y.isFinite() }
                    ?: Offset(region.width / 2f, region.height * .16f)
                oldColor = surface
                progress.snapTo(0f)
                image = oldFrame(view.context.hostWindow(), region)
                revealing = true
            }
            M3AppearancePrefs.update { it.copy(mode = pending.mode) }
            if (revealing) {
                withFrameNanos { }
                progress.animateTo(1f, tween(640, easing = CubicBezierEasing(.28f, .06f, .18f, 1f)))
            }
        } finally {
            revealing = false
            image = null
            M3ThemeSwitch.consume()
        }
    }
    Box(modifier.onGloballyPositioned { bounds = it.boundsInWindow() }) {
        content()
        if (revealing) {
            val accent = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxSize()) {
                val start = Offset(anchor.x.coerceIn(0f, size.width), anchor.y.coerceIn(0f, size.height))
                val far = hypot(maxOf(start.x, size.width - start.x), maxOf(start.y, size.height - start.y))
                val t = progress.value
                val radius = (far + 2.dp.toPx()) * t
                mask.reset()
                if (radius > 0f) mask.addOval(Rect(start, radius))
                clipPath(mask, ClipOp.Difference) {
                    val frame = image
                    if (frame != null) drawImage(frame, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                    else drawRect(oldColor, alpha = .88f * (1f - t))
                }
                if (radius > 0f) {
                    drawCircle(accent, radius, start, alpha = .24f * (1f - t),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
        }
        if (request != null) Box(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        })
    }
}
