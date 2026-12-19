package com.xingbaogu.core.database.theme

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.mapper.toConfig
import com.xingbaogu.core.database.mapper.toFlatTheme
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.model.theme.BackgroundConfig
import com.xingbaogu.core.model.theme.ShapeConfig
import com.xingbaogu.core.model.theme.TypographyConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ThemeConfigCodecTest {
    private val default = checkNotNull(BuiltInThemes.byKey("builtin.intellectual"))

    @Test
    fun `round trips distinct variants and signed and unsigned ARGB values`() {
        val theme = default.copy(
            name = "主题 \"A\"",
            light = default.light.copy(colors = default.light.colors.copy(primary = -12052865L, secondary = 0xFFFFFFFFL)),
            dark = default.dark.copy(
                shape = ShapeConfig(5f, 9f, 15f),
                typography = TypographyConfig(1.5f, false),
                background = BackgroundConfig(alpha = 0.6f, blur = 7f),
            ),
        )
        assertEquals(Result.Success(theme), ThemeConfigCodec.decode(ThemeConfigCodec.encode(theme).value()))
    }

    @Test
    fun `exports neither variant image path and retains rendering options`() {
        val theme = default.copy(
            light = default.light.copy(background = BackgroundConfig("private-light.jpg", 0.7f, 1f)),
            dark = default.dark.copy(background = BackgroundConfig("private-dark.jpg", 0.5f, 3f)),
        )
        val json = ThemeConfigCodec.encode(theme).value()
        assertFalse("imagePath" in json)
        val restored = ThemeConfigCodec.decode(json).value()
        assertEquals(BackgroundConfig(alpha = 0.7f, blur = 1f), restored.light.background)
        assertEquals(BackgroundConfig(alpha = 0.5f, blur = 3f), restored.dark.background)
    }

    @Test
    fun `missing required fields and malformed values fail validation`() {
        val root = Json.parseToJsonElement(ThemeConfigCodec.encode(default).value()) as JsonObject
        val corrupt = Result.Failure(AppError.CORRUPT_DATA)
        for (key in listOf("format", "version", "name", "light", "dark")) {
            assertEquals(corrupt, ThemeConfigCodec.decode(JsonObject(root - key).toString()), key)
        }
        val light = root.getValue("light") as JsonObject
        val colors = light.getValue("colors") as JsonObject
        val missingColor = JsonObject(light + ("colors" to JsonObject(colors - "primary")))
        assertEquals(corrupt, ThemeConfigCodec.decode(JsonObject(root + ("light" to missingColor)).toString()))
        assertEquals(corrupt, ThemeConfigCodec.decode("{bad"))
        assertEquals(corrupt, ThemeConfigCodec.decode("""{"format":"xingbaogu-theme","version":"1"}"""))
    }

    @Test
    fun `unsupported version is rejected before the payload is inspected`() {
        val failure = Result.Failure(AppError.UNSUPPORTED_FORMAT)
        for (version in listOf(0, 2, 3_000_000_000L)) {
            assertEquals(failure, ThemeConfigCodec.decode("""{"format":"xingbaogu-theme","version":$version,"light":null}"""))
        }
        assertEquals(failure, ThemeConfigCodec.decode("""{"format":"different-theme","version":1}"""))
        assertEquals(failure, ThemeConfigCodec.encode(default.copy(version = 2)))
    }

    @Test
    fun `design 10 single variant defaults optional sections and derives the other variant`() {
        val root = Json.parseToJsonElement(ThemeConfigCodec.encode(default).value()) as JsonObject
        val colors = (root.getValue("dark") as JsonObject).getValue("colors")
        val json = """{"format":"xingbaogu-theme","version":1,"name":"Night","isDark":true,"config":{"colors":$colors}}"""
        val restored = ThemeConfigCodec.decode(json).value()
        assertEquals(default.dark.colors, restored.dark.colors)
        assertEquals(ShapeConfig(), restored.dark.shape)
        assertEquals(TypographyConfig(), restored.dark.typography)
        assertEquals(BackgroundConfig(), restored.dark.background)
        assertNotEquals(restored.dark.colors.background, restored.light.colors.background)
    }

    @Test
    fun `flat storage preserves supported values and derives the missing appearance`() {
        val theme = default.copy(light = default.light.copy(
            shape = ShapeConfig(4f, 16f, 30f),
            typography = TypographyConfig(1.25f, false),
            background = BackgroundConfig("wall.jpg", 0.4f, 8f),
        ))
        val row = theme.toFlatTheme(updateTime = 10)
        assertEquals(10L, row.updateTime)
        assertEquals(theme.light.colors.primary.toInt(), row.colorPrimary)
        assertEquals(16f, row.cornerRadius)
        assertEquals(1.25f, row.fontScale)
        assertEquals("wall.jpg", row.backgroundImage)
        assertEquals(0.4f, row.backgroundAlpha)

        val restored = row.toConfig()
        assertEquals(theme.light.colors.primary, restored.light.colors.primary)
        assertEquals(ShapeConfig(radiusMedium = 16f), restored.light.shape)
        assertEquals(TypographyConfig(scale = 1.25f), restored.light.typography)
        assertEquals(BackgroundConfig("wall.jpg", 0.4f), restored.light.background)
        assertNotEquals(restored.light.colors.background, restored.dark.colors.background)
        assertEquals(theme.light.colors.primary, row.copy(isDark = true).toConfig().dark.colors.primary)
    }

    @Test
    fun `built in keys resolve to distinct configs and valid flat seeds`() {
        val romantic = checkNotNull(BuiltInThemes.byKey("builtin.romantic"))
        assertNotEquals(default.light.colors, romantic.light.colors)
        assertNull(BuiltInThemes.byKey("missing"))
        val rows = BuiltInThemes.seeds(20)
        assertEquals(listOf(default, romantic), rows.map { it.toModel().toConfig() })
        assertEquals(listOf(true to 20L, true to 20L), rows.map { it.isBuiltIn to it.updateTime })
    }

    private fun <T> Result<T>.value(): T = (this as Result.Success).value
}
