package com.xingbaogu.core.ui

import com.xingbaogu.core.model.theme.ShapeConfig
import com.xingbaogu.core.ui.astro.StarField
import com.xingbaogu.core.ui.component.splitAmount
import com.xingbaogu.core.ui.theme.AstroStyle
import com.xingbaogu.core.ui.theme.BuiltInThemes
import com.xingbaogu.core.ui.theme.ThemeMode
import com.xingbaogu.core.ui.theme.resolve
import com.xingbaogu.core.ui.theme.xingbaoguShapesOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.pow

class ThemeTokensTest {

    @Test
    fun `builtin themes have fixed tone and world`() {
        assertTrue(BuiltInThemes.Intellectual.isDark)
        assertEquals(AstroStyle.STAR_CHART, BuiltInThemes.Intellectual.astroStyle)
        assertTrue(!BuiltInThemes.Romantic.isDark)
        assertEquals(AstroStyle.MOONLIGHT, BuiltInThemes.Romantic.astroStyle)
    }

    @Test
    fun `byKey falls back to default`() {
        assertEquals(BuiltInThemes.Romantic, BuiltInThemes.byKey("builtin.romantic"))
        assertEquals(BuiltInThemes.default, BuiltInThemes.byKey("missing"))
        assertEquals(BuiltInThemes.default, BuiltInThemes.byKey(null))
    }

    @Test
    fun `resolve honours mode`() {
        val cfg = BuiltInThemes.Romantic.config.copy(dark = BuiltInThemes.Intellectual.variant)
        assertEquals(true, cfg.resolve(ThemeMode.SYSTEM, systemDark = true).second)
        assertEquals(false, cfg.resolve(ThemeMode.LIGHT, systemDark = true).second)
        assertEquals(BuiltInThemes.Intellectual.variant, cfg.resolve(ThemeMode.DARK, false).first)
    }

    @Test
    fun `semantic colors meet WCAG AA on background`() {
        BuiltInThemes.all.forEach { t ->
            val c = t.variant.colors
            listOf(c.textPrimary, c.textSecondary, c.income, c.expense, c.transfer, c.warning).forEach {
                val ratio = contrast(it, c.background)
                assertTrue(ratio >= 4.5, "${t.name} 0x${it.toString(16)} contrast $ratio")
            }
        }
    }

    @Test
    fun `primary button text is readable`() {
        BuiltInThemes.all.forEach { t ->
            val c = t.variant.colors
            assertTrue(contrast(c.onPrimary, c.primary) >= 4.5, t.name)
        }
    }

    @Test
    fun `star field is deterministic and bounded`() {
        val a = StarField.generate(7, 50)
        assertEquals(a, StarField.generate(7, 50))
        assertTrue(a.all { it.x in 0f..1f && it.y in 0f..1f && it.magnitude in 0f..1f })
        assertTrue(StarField.generate(7, -3).isEmpty())
        a.forEach { s ->
            for (i in 0..20) assertTrue(StarField.brightness(s, i / 20f) in 0.35f..1f)
        }
    }

    @Test
    fun `amount splits integer and fraction`() {
        assertEquals("8,500" to ".00", splitAmount(8500.0))
        assertEquals("18" to ".00", splitAmount(-18.0))
        assertEquals("0" to ".18", splitAmount(0.1775))
    }

    @Test
    fun `shape radii are clamped`() {
        val s = xingbaoguShapesOf(ShapeConfig(radiusSmall = -1f, radiusMedium = 100f, radiusLarge = 20f))
        assertEquals(0f, s.radiusSmall)
        assertEquals(48f, s.radiusMedium)
        assertEquals(20f, s.radiusLarge)
    }

    private fun lum(argb: Long): Double {
        fun ch(shift: Int): Double {
            val v = ((argb shr shift) and 0xFF) / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }

    private fun contrast(a: Long, b: Long): Double {
        val la = lum(a)
        val lb = lum(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
