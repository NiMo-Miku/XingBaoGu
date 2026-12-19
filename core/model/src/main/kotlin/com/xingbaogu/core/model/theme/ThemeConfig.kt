package com.xingbaogu.core.model.theme

/** Theme document independent of the stored theme row and the UI toolkit. */
public data class ThemeConfig public constructor(
    public val name: String,
    public val light: ThemeVariant,
    public val dark: ThemeVariant,
    public val format: String = "xingbaogu-theme",
    public val version: Int = 1,
)

public data class ThemeVariant public constructor(
    public val colors: ColorScheme,
    public val shape: ShapeConfig = ShapeConfig(),
    public val typography: TypographyConfig = TypographyConfig(),
    public val background: BackgroundConfig = BackgroundConfig(),
)

/** Colors are packed ARGB values. */
public data class ColorScheme public constructor(
    public val primary: Long,
    public val onPrimary: Long,
    public val secondary: Long,
    public val onSecondary: Long,
    public val background: Long,
    public val onBackground: Long,
    public val surface: Long,
    public val onSurface: Long,
    public val textPrimary: Long,
    public val textSecondary: Long,
    public val income: Long,
    public val expense: Long,
    public val transfer: Long,
    public val warning: Long,
    public val success: Long,
)

public data class ShapeConfig public constructor(
    public val radiusSmall: Float = 8f,
    public val radiusMedium: Float = 12f,
    public val radiusLarge: Float = 20f,
)

public data class TypographyConfig public constructor(
    public val scale: Float = 1.0f,
    public val useMonospaceNumber: Boolean = true,
)

public data class BackgroundConfig public constructor(
    public val imagePath: String? = null,
    public val alpha: Float = 1.0f,
    public val blur: Float = 0f,
)
