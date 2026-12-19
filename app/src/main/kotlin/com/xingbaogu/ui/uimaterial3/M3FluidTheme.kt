package com.xingbaogu.ui.uimaterial3

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * 主题调色盘。
 *
 * `M3Appearance.palette == 0` 表示跟随 seed/style（默认，向后兼容）；
 * `palette in 1..M3Palettes.size` 表示选择 `M3Palettes[palette - 1]`。
 */
data class M3Palette(
    val name: String,
    val primary: Long,
    val secondary: Long,
    val tertiary: Long,
    val lightBackdrop: Long,
    val darkBackdrop: Long,
    val gradientStart: Long,
    val gradientEnd: Long,
)

val M3Palettes: List<M3Palette> = listOf(
    M3Palette(
        name = "青绿 × 珊瑚", primary = 0xFF00796B, secondary = 0xFF4E7C74, tertiary = 0xFF2F6F86,
        lightBackdrop = 0xFFF2FAF7, darkBackdrop = 0xFF0E1A18, gradientStart = 0xFF0E7C6B, gradientEnd = 0xFFE07A5F,
    ),
    M3Palette(
        name = "琥珀暖调", primary = 0xFF8A5A00, secondary = 0xFF7C6A4E, tertiary = 0xFF5F6E9A,
        lightBackdrop = 0xFFFDF7EC, darkBackdrop = 0xFF191410, gradientStart = 0xFFB07A2E, gradientEnd = 0xFFF0C987,
    ),
    M3Palette(
        name = "靛蓝 × 紫", primary = 0xFF3F51B5, secondary = 0xFF5F6BA8, tertiary = 0xFF7E57C2,
        lightBackdrop = 0xFFF4F5FD, darkBackdrop = 0xFF101322, gradientStart = 0xFF3949AB, gradientEnd = 0xFF9C6BD6,
    ),
    M3Palette(
        name = "玫瑰 × 杏", primary = 0xFFB04A6A, secondary = 0xFF8E6B72, tertiary = 0xFF7C6BA0,
        lightBackdrop = 0xFFFDF4F5, darkBackdrop = 0xFF1C1216, gradientStart = 0xFFC2557A, gradientEnd = 0xFFF0B37E,
    ),
    M3Palette(
        name = "森绿 × 湖蓝", primary = 0xFF3E6B45, secondary = 0xFF527A63, tertiary = 0xFF2E7C93,
        lightBackdrop = 0xFFF3FAF5, darkBackdrop = 0xFF0F1A15, gradientStart = 0xFF2F6B4A, gradientEnd = 0xFF4E9BB5,
    ),
)

/** 由 AppearanceTheme 解析并下发：渐变端点、光斑色与底色，均已按明暗/对比度调整。 */
internal data class M3FluidTone(
    val heroStart: Color,
    val heroEnd: Color,
    val cardStart: Color,
    val cardEnd: Color,
    val backdrop: Color,
    val glows: List<Color>,
    val onHero: Color,
    val dark: Boolean,
)

private val DefaultFluidTone = M3FluidTone(
    heroStart = Color(0xFFB9E4DA), heroEnd = Color(0xFFF3C7BC),
    cardStart = Color(0xFFE4F3EE), cardEnd = Color(0xFFF7E4DD),
    backdrop = Color(0xFFFFF8F1), glows = listOf(Color(0xFF00796B), Color(0xFFDF7968), Color(0xFF568B80)),
    onHero = Color(0xFF1B1B1B), dark = false,
)

internal val LocalM3FluidTone = staticCompositionLocalOf { DefaultFluidTone }

internal fun resolveM3FluidTone(appearance: M3Appearance, dark: Boolean, scheme: ColorScheme, active: M3Palette?): M3FluidTone {
    val start = active?.let { Color(it.gradientStart) } ?: scheme.primary
    val end = active?.let { Color(it.gradientEnd) } ?: scheme.tertiary
    val backdrop = if (dark && appearance.pureBlack) Color.Black else scheme.surface
    return M3FluidTone(
        heroStart = lerp(scheme.primaryContainer, scheme.surface, .18f),
        heroEnd = lerp(scheme.surface, end, if (dark) .23f else .19f),
        cardStart = scheme.surfaceContainerLow, cardEnd = lerp(scheme.surfaceContainerLow, start, .05f),
        backdrop = backdrop, glows = listOf(start, end, scheme.secondary),
        onHero = scheme.onSurface, dark = dark,
    )
}

private fun DrawScope.softGlow(color: Color, center: Offset, radius: Float, alpha: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

private fun DrawScope.fluidGlows(tone: M3FluidTone, phase: Float) {
    val w = size.width
    val h = size.height
    val r = size.minDimension
    if (r <= 0f) return
    val a = (if (tone.dark) .32f else .12f) * (.76f + .24f * kotlin.math.sin(3f * phase))
    val x = kotlin.math.sin(phase)
    val y = kotlin.math.cos(phase)
    val swell = kotlin.math.sin(2f * phase)
    softGlow(tone.glows[0], Offset(w * (.28f + .34f * x), h * (.18f + .2f * y)), r * (.98f + .09f * swell), a)
    softGlow(tone.glows[1], Offset(w * (.75f + .24f * y), h * (.42f + .38f * x)), r * .88f, a * .86f)
    softGlow(tone.glows[2], Offset(w * (.54f - .39f * y), h * (.86f - .15f * swell)), r * .92f, a * .72f)
}

/**
 * 整屏多色渐变 + 2~3 个缓慢漂移的径向光斑。自带完整底色（先铺 colorScheme.background 再叠渐变），
 * 可直接当根容器背景使用（页面 Scaffold 容器色已改为透明）。
 * 相位只在 draw 阶段被读取（Canvas 的 onDraw 内），不会触发重组 / 重排。
 * 关闭动效时相位固定为静态值、不启动无限动画。
 */
@Composable
fun M3FluidBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val tone = LocalM3FluidTone.current
    val motion = LocalAppearance.current.motion
    if (tone.dark && LocalAppearance.current.pureBlack) {
        Box(modifier.background(Color.Black), content = content)
        return
    }
    val phase = LocalAuroraClock.current ?: m3LoadingPhase(motion, 24000, "aurora-orbit")
    val shader = if (android.os.Build.VERSION.SDK_INT >= 33 && !androidx.compose.ui.platform.LocalInspectionMode.current) {
        androidx.compose.runtime.remember(tone) {
            runCatching { aurora(tone) }.onFailure {
                android.util.Log.w("M3FluidBackdrop", "着色器不可用，切换到渐变绘制", it)
            }.getOrNull()
        }
    } else null
    androidx.compose.runtime.CompositionLocalProvider(LocalAuroraClock provides phase) {
      Box(modifier) {
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val angle = phase.value * 6.2831855f
            if (shader != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                shader(this, angle)
            } else {
                drawRect(tone.backdrop)
                fluidGlows(tone, angle)
            }
        }
        content()
      }
    }
}

// 同一时钟驱动页面和概览，导航时波峰不会重新从左侧开始。
private val LocalAuroraClock = staticCompositionLocalOf<State<Float>?> { null }

@Composable
internal fun Modifier.summaryWash(): Modifier {
    val phase = LocalAuroraClock.current ?: return this
    val tone = LocalM3FluidTone.current
    return drawWithCache {
        val radius = (size.width * .72f).coerceAtLeast(1f)
        val light = Brush.radialGradient(
            listOf(tone.glows[1], tone.glows[1].copy(alpha = 0f)), Offset.Zero, radius,
        )
        onDrawBehind {
            val t = phase.value * 6.2831855f
            val x = size.width * (.61f + .40f * kotlin.math.sin(t))
            val y = size.height * (.5f + .45f * kotlin.math.cos(2f * t))
            translate(x, y) {
                drawCircle(light, radius, Offset.Zero, alpha = .13f + .055f * kotlin.math.sin(3f * t))
            }
        }
    }
}

private fun aurora(tone: M3FluidTone): DrawScope.(Float) -> Unit {
    val program = android.graphics.RuntimeShader("""
        uniform float2 viewport;
        uniform float phase;
        uniform float gain;
        layout(color) uniform half4 baseColor;
        layout(color) uniform half4 cool;
        layout(color) uniform half4 warm;
        layout(color) uniform half4 mist;
        float pool(float2 d) { return 1.0 - smoothstep(0.0, 0.38, dot(d,d)); }
        half4 main(float2 xy) {
            float2 p = xy / viewport;
            float t = phase;
            p += 0.105 * sin(p.yx * 5.4 + float2(2.0*t, -t) + 0.45*sin(7.0*p.xy+t));
            float a = pool(p - float2(0.34+0.38*sin(t),0.18+0.24*cos(t)));
            float b = pool(p - float2(0.68+0.35*cos(t),0.45+0.40*sin(t)));
            float c = pool(p - float2(0.45+0.41*cos(t),0.83+0.21*sin(2.0*t)));
            float breath = gain * (0.74+0.26*sin(3.0*t));
            half3 rgb = mix(baseColor.rgb, cool.rgb, half(a*breath));
            rgb = mix(rgb, warm.rgb, half(b*breath*0.82));
            return half4(mix(rgb, mist.rgb, half(c*breath*0.72)), 1.0);
        }
    """.trimIndent())
    program.setColorUniform("baseColor", tone.backdrop.toArgb())
    listOf("cool", "warm", "mist").forEachIndexed { i, name -> program.setColorUniform(name, tone.glows[i].toArgb()) }
    program.setFloatUniform("gain", if (tone.dark) .34f else .12f)
    val brush = androidx.compose.ui.graphics.ShaderBrush(program)
    return { angle ->
        if (size.minDimension > 0f) {
            program.setFloatUniform("viewport", size.width, size.height)
            program.setFloatUniform("phase", angle)
            drawRect(brush)
        }
    }
}

/** 用当前调色盘渐变作为 Hero 背景（最大圆角与双色底突出汇总层级）。 */
@Composable
fun M3GradientHero(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val tone = LocalM3FluidTone.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = tone.heroStart,
        contentColor = tone.onHero,
    ) {
        Column(
            Modifier.fillMaxWidth().drawWithCache {
                val wash = Brush.linearGradient(
                    listOf(tone.heroStart, lerp(tone.heroStart, tone.backdrop, .54f), tone.heroEnd),
                    start = Offset(0f, size.height), end = Offset(size.width, 0f),
                )
                val halo = Brush.radialGradient(
                    listOf(tone.glows[1].copy(alpha = .12f), tone.glows[1].copy(alpha = 0f)),
                    center = Offset(size.width * .94f, size.height * .15f),
                    radius = (size.width * .46f).coerceAtLeast(1f),
                )
                onDrawBehind { drawRect(wash); drawRect(halo) }
            }.padding(24.dp),
            content = content,
        )
    }
}

/** 用当前调色盘渐变作为卡片背景（保留 M3Card 的圆角与内边距习惯）。 */
@Composable
fun M3GradientCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val tone = LocalM3FluidTone.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = tone.cardStart, contentColor = tone.onHero),
    ) {
        Column(
            Modifier.background(Brush.linearGradient(listOf(tone.cardStart, tone.cardEnd)))
                .padding(16.dp * LocalAppearance.current.density),
            content = content,
        )
    }
}

/** 小面积装饰光斑，intensity 控制不透明度倍率；不要用在列表项上。 */
@Composable
fun M3FluidGlow(modifier: Modifier = Modifier, intensity: Float = 1f) {
    val tone = LocalM3FluidTone.current
    val motion = LocalAppearance.current.motion
    val phase: State<Float>? = if (motion) {
        rememberInfiniteTransition(label = "m3-fluid-glow").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Reverse),
            label = "m3-fluid-glow-phase",
        )
    } else null
    Canvas(modifier) {
        val p = phase?.value ?: 0.5f
        val base = if (tone.dark) 0.14f else 0.10f
        val alpha = (base * intensity.coerceIn(0f, 2f)).coerceAtMost(0.30f)
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val radius = size.minDimension * (0.55f + 0.08f * p)
        softGlow(tone.glows.first(), center, radius, alpha)
    }
}
