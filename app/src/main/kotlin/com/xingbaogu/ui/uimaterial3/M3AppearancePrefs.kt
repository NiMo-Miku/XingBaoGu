package com.xingbaogu.ui.uimaterial3

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class M3Appearance(
    val seed: Int = 0xFF00796B.toInt(),
    val contrast: Float = 0f,
    val pureBlack: Boolean = false,
    val radius: Float = 1f,
    val density: Float = 1f,
    val motion: Boolean = true,
    val haptics: Boolean = true,
    val mode: Int = 0,
    val dynamic: Boolean = false,
    val style: Int = 0,
    val reverse: Boolean = false,
    val floatingDock: Boolean = true,
    /** 0 = 跟随 seed/style（默认，向后兼容）；1..M3Palettes.size = 选择 M3Palettes[palette - 1]。 */
    val palette: Int = 0,
)

object M3AppearancePrefs {
    private const val NAME = "m3_appearance"
    private val _appearance = MutableStateFlow(M3Appearance())
    val appearance = _appearance.asStateFlow()
    private var prefs: android.content.SharedPreferences? = null
    fun init(context: Context) {
        prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        load()
    }
    private fun load() { val p = prefs ?: return; _appearance.value = M3Appearance(seed = p.getInt("seed", M3Appearance().seed), contrast = p.getFloat("contrast", 0f), pureBlack = p.getBoolean("black", false), radius = p.getFloat("radius", 1f), density = p.getFloat("density", 1f), motion = p.getBoolean("motion", true), haptics = p.getBoolean("haptics", true), mode = p.getInt("mode", 0), dynamic = p.getBoolean("dynamic", false), style = p.getInt("style", 0), reverse = p.getBoolean("reverse", false), floatingDock = p.getBoolean("floatingDock", true), palette = p.getInt("palette", 0)) }
    fun update(transform: (M3Appearance) -> M3Appearance) { val next = transform(_appearance.value); _appearance.value = next; prefs?.edit()?.putInt("seed", next.seed)?.putFloat("contrast", next.contrast)?.putBoolean("black", next.pureBlack)?.putFloat("radius", next.radius)?.putFloat("density", next.density)?.putBoolean("motion", next.motion)?.putBoolean("haptics", next.haptics)?.putInt("mode", next.mode)?.putBoolean("dynamic", next.dynamic)?.putInt("style", next.style)?.putBoolean("reverse", next.reverse)?.putBoolean("floatingDock", next.floatingDock)?.putInt("palette", next.palette)?.apply() }
    fun reset() { update { M3Appearance() } }
    fun setReturnRoute(route: String?) { prefs?.edit()?.putString("returnRoute", route)?.apply() }
    fun takeReturnRoute(): String? { val route = prefs?.getString("returnRoute", null); prefs?.edit()?.remove("returnRoute")?.apply(); return route }

}

internal val LocalAppearance = staticCompositionLocalOf { M3Appearance() }
