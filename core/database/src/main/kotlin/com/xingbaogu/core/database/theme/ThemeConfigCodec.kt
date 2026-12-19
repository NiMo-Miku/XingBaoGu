package com.xingbaogu.core.database.theme

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.resultOf
import com.xingbaogu.core.model.theme.BackgroundConfig
import com.xingbaogu.core.model.theme.ColorScheme
import com.xingbaogu.core.model.theme.ShapeConfig
import com.xingbaogu.core.model.theme.ThemeConfig
import com.xingbaogu.core.model.theme.ThemeVariant
import com.xingbaogu.core.model.theme.TypographyConfig
import com.xingbaogu.domain.usecase.settings.ThemeDocumentCodec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

public object ThemeConfigCodec : ThemeDocumentCodec {
    override fun decode(document: String): Result<ThemeConfig> = resultOf(::documentError) {
        val root = Json.parseToJsonElement(document) as? JsonObject ?: invalid("Expected a theme object")
        val format = root.text("format")
        val version = root.integer("version")
        if (format != ThemeDocumentCodec.FORMAT || version != ThemeDocumentCodec.VERSION.toLong()) {
            throw UnsupportedThemeDocument()
        }
        val name = root.text("name").also { require(it.isNotBlank()) }
        if ("light" in root || "dark" in root || "config" !in root) {
            ThemeConfig(name, root.requiredObject("light").variant(), root.requiredObject("dark").variant())
        } else {
            // Design 10 also describes a single-variant envelope.
            val variant = root.requiredObject("config").variant()
            if (root.boolean("isDark", false)) {
                ThemeConfig(name, variant.oppositeAppearance(dark = false), variant)
            } else {
                ThemeConfig(name, variant, variant.oppositeAppearance(dark = true))
            }
        }
    }

    override fun encode(config: ThemeConfig): Result<String> = resultOf(::documentError) {
        if (!ThemeDocumentCodec.supports(config.format, config.version)) throw UnsupportedThemeDocument()
        require(config.name.isNotBlank())
        buildJsonObject {
            put("format", config.format)
            put("version", config.version)
            put("name", config.name)
            put("light", config.light.toJson())
            put("dark", config.dark.toJson())
        }.toString()
    }
}

private class UnsupportedThemeDocument : Exception()

private fun documentError(failure: Exception): AppError = when (failure) {
    is UnsupportedThemeDocument -> AppError.UNSUPPORTED_FORMAT
    else -> AppError.CORRUPT_DATA
}

private fun JsonObject.variant(): ThemeVariant {
    val colors = requiredObject("colors")
    val shape = optionalObject("shape")
    val typography = optionalObject("typography")
    val background = optionalObject("background")
    val shapeDefaults = ShapeConfig()
    val typographyDefaults = TypographyConfig()
    val backgroundDefaults = BackgroundConfig()
    return ThemeVariant(
        colors = ColorScheme(
            primary = colors.argb("primary"), onPrimary = colors.argb("onPrimary"),
            secondary = colors.argb("secondary"), onSecondary = colors.argb("onSecondary"),
            background = colors.argb("background"), onBackground = colors.argb("onBackground"),
            surface = colors.argb("surface"), onSurface = colors.argb("onSurface"),
            textPrimary = colors.argb("textPrimary"), textSecondary = colors.argb("textSecondary"),
            income = colors.argb("income"), expense = colors.argb("expense"), transfer = colors.argb("transfer"),
            warning = colors.argb("warning"), success = colors.argb("success"),
        ),
        shape = ShapeConfig(
            radiusSmall = shape.number("radiusSmall", shapeDefaults.radiusSmall),
            radiusMedium = shape.number("radiusMedium", shapeDefaults.radiusMedium),
            radiusLarge = shape.number("radiusLarge", shapeDefaults.radiusLarge),
        ),
        typography = TypographyConfig(
            scale = typography.number("scale", typographyDefaults.scale),
            useMonospaceNumber = typography.boolean("useMonospaceNumber", typographyDefaults.useMonospaceNumber),
        ),
        background = BackgroundConfig(
            imagePath = background["imagePath"]?.takeUnless { it == JsonNull }?.let { background.text("imagePath") },
            alpha = background.number("alpha", backgroundDefaults.alpha),
            blur = background.number("blur", backgroundDefaults.blur),
        ),
    ).also { it.validateStyles() }
}

private fun ThemeVariant.toJson(): JsonObject {
    validateStyles()
    return buildJsonObject {
        put("colors", buildJsonObject {
            putArgb("primary", colors.primary)
            putArgb("onPrimary", colors.onPrimary)
            putArgb("secondary", colors.secondary)
            putArgb("onSecondary", colors.onSecondary)
            putArgb("background", colors.background)
            putArgb("onBackground", colors.onBackground)
            putArgb("surface", colors.surface)
            putArgb("onSurface", colors.onSurface)
            putArgb("textPrimary", colors.textPrimary)
            putArgb("textSecondary", colors.textSecondary)
            putArgb("income", colors.income)
            putArgb("expense", colors.expense)
            putArgb("transfer", colors.transfer)
            putArgb("warning", colors.warning)
            putArgb("success", colors.success)
        })
        put("shape", buildJsonObject {
            put("radiusSmall", shape.radiusSmall)
            put("radiusMedium", shape.radiusMedium)
            put("radiusLarge", shape.radiusLarge)
        })
        put("typography", buildJsonObject {
            put("scale", typography.scale)
            put("useMonospaceNumber", typography.useMonospaceNumber)
        })
        put("background", buildJsonObject {
            put("alpha", background.alpha)
            put("blur", background.blur)
        })
    }
}

internal fun ThemeConfig.validateConfigStyles() {
    light.validateStyles()
    dark.validateStyles()
}

private fun ThemeVariant.validateStyles() {
    require(shape.radiusSmall.isFinite() && shape.radiusSmall >= 0f)
    require(shape.radiusMedium.isFinite() && shape.radiusMedium >= 0f)
    require(shape.radiusLarge.isFinite() && shape.radiusLarge >= 0f)
    require(typography.scale.isFinite() && typography.scale > 0f)
    require(background.alpha in 0f..1f && background.blur.isFinite() && background.blur >= 0f)
}

private fun JsonObject.requiredObject(key: String): JsonObject = this[key] as? JsonObject ?: invalid(key)
private fun JsonObject.optionalObject(key: String): JsonObject =
    if (key in this) requiredObject(key) else JsonObject(emptyMap())

private fun JsonObject.primitive(key: String, string: Boolean): JsonPrimitive =
    (this[key] as? JsonPrimitive)?.takeIf { it != JsonNull && it.isString == string } ?: invalid(key)

private fun JsonObject.text(key: String): String = primitive(key, string = true).content
private fun JsonObject.integer(key: String): Long = primitive(key, string = false).longOrNull ?: invalid(key)
private fun JsonObject.argb(key: String): Long = integer(key).also { requireArgb(it) }

private fun JsonObject.number(key: String, default: Float): Float =
    if (key in this) primitive(key, string = false).floatOrNull ?: invalid(key) else default

private fun JsonObject.boolean(key: String, default: Boolean): Boolean =
    if (key in this) primitive(key, string = false).booleanOrNull ?: invalid(key) else default

private fun JsonObjectBuilder.putArgb(key: String, value: Long) {
    requireArgb(value)
    put(key, value)
}

private fun requireArgb(value: Long) = require(value in Int.MIN_VALUE.toLong()..0xFFFFFFFFL)
private fun invalid(field: String): Nothing = throw IllegalArgumentException("Invalid theme field: $field")
