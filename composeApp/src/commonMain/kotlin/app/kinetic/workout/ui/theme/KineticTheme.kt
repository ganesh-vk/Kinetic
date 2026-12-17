@file:Suppress("MagicNumber") // Explicit palette and surface mapping.

package app.kinetic.workout.ui.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemeMode
import app.kinetic.workout.core.theme.ThemePresets

@Immutable
private class ParsedKineticPalette(
    val theme: PaletteTheme,
    val palette: List<Color>,
    val foreground: Color,
    val background: Color,
) {
    fun contentColor(bg: Color): Color {
        val preferred = if (contrastRatio(foreground, bg) >= contrastRatio(background, bg)) foreground else background
        if (contrastRatio(preferred, bg) >= 4.5f) return preferred
        return if (contrastRatio(Color.White, bg) >= contrastRatio(Color.Black, bg)) Color.White else Color.Black
    }

    companion object {
        fun from(theme: PaletteTheme): ParsedKineticPalette = ParsedKineticPalette(
            theme = theme,
            palette = theme.palette.map(::parseColorHex),
            foreground = parseColorHex(theme.foreground),
            background = parseColorHex(theme.background),
        )
    }
}

val LocalKineticPalette = staticCompositionLocalOf { ThemePresets.default }
private val LocalParsedKineticPalette = staticCompositionLocalOf { ParsedKineticPalette.from(ThemePresets.default) }

@Composable
fun paletteColor(index: Int): Color {
    val parsed = LocalParsedKineticPalette.current
    val current = LocalKineticPalette.current
    return if (parsed.theme == current) parsed.palette[index] else parseColorHex(current.palette[index])
}

/** Prefer theme text/background; use neutral ink if neither is readable on a solid color. */
@Composable
fun paletteContentColor(background: Color): Color {
    val parsed = LocalParsedKineticPalette.current
    val current = LocalKineticPalette.current
    return if (parsed.theme == current) parsed.contentColor(background) else current.contentColor(background)
}

private fun PaletteTheme.contentColor(background: Color): Color {
    val foreground = parseColorHex(foreground)
    val base = parseColorHex(this.background)
    val preferred = if (contrastRatio(foreground, background) >= contrastRatio(base, background)) foreground else base
    if (contrastRatio(preferred, background) >= 4.5f) return preferred
    return if (contrastRatio(Color.White, background) >= contrastRatio(Color.Black, background)) Color.White else Color.Black
}

internal fun contrastRatio(a: Color, b: Color): Float =
    (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

/** Mute derived text only as far as its surfaces allow, without replacing saved ink. */
private fun secondaryInk(background: Color, foreground: Color, highestSurface: Color): Color {
    var fraction = 0.65f
    var ink = lerp(background, foreground, fraction)
    while (fraction < 1f && minOf(contrastRatio(ink, background), contrastRatio(ink, highestSurface)) < 4.5f) {
        fraction = (fraction + 0.01f).coerceAtMost(1f)
        ink = lerp(background, foreground, fraction)
    }
    return ink
}

/** Foreground mix fractions for the neutral surface hierarchy, outlines, and tinted containers. */
private class SurfaceRamp(val low: Float, val container: Float, val high: Float, val highest: Float, val lines: LineRamp)

/** Foreground mix fractions for surface variant, outlines, and tinted containers. */
private class LineRamp(val variant: Float, val outlineVariant: Float, val outline: Float, val tint: Float)

/** Perceptual (Oklab) mixes; readable steps for any background with visible lightness. */
private val StandardRamp = SurfaceRamp(0.03f, 0.05f, 0.08f, 0.12f, LineRamp(0.10f, 0.14f, 0.35f, 0.12f))

/**
 * Pure black backgrounds mix in gamma-encoded sRGB. Oklab steps of a few percent from black
 * stay below #070707, which makes cards and inputs invisible on OLED; these fractions give
 * about #0A0A0A, #121212, #1A1A1A and #222222 for a light-grey foreground.
 */
private val PureBlackRamp = SurfaceRamp(0.045f, 0.08f, 0.115f, 0.148f, LineRamp(0.13f, 0.19f, 0.36f, 0.14f))

private fun srgbMix(start: Color, stop: Color, fraction: Float): Color = Color(
    red = start.red + (stop.red - start.red) * fraction,
    green = start.green + (stop.green - start.green) * fraction,
    blue = start.blue + (stop.blue - start.blue) * fraction,
)

internal fun PaletteTheme.materialColorScheme(): ColorScheme {
    val bg = parseColorHex(background)
    val fg = parseColorHex(foreground)
    val accent = parseColorHex(palette[4])
    val secondary = parseColorHex(palette[6])
    val tertiary = parseColorHex(palette[5])
    val error = parseColorHex(palette[1])
    val selection = parseColorHex(selectionBackground)
    val onSelection = parseColorHex(selectionForeground)
    val base = if (bg.luminance() < fg.luminance()) darkColorScheme() else lightColorScheme()
    val pureBlack = mode() == ThemeMode.AMOLED
    val ramp = if (pureBlack) PureBlackRamp else StandardRamp
    val mix: (Color, Float) -> Color = if (pureBlack) {
        { stop, fraction -> srgbMix(bg, stop, fraction) }
    } else {
        { stop, fraction -> lerp(bg, stop, fraction) }
    }
    val highestSurface = mix(fg, ramp.highest)
    return base.copy(
        primary = accent, onPrimary = contentColor(accent),
        primaryContainer = selection, onPrimaryContainer = onSelection,
        secondary = secondary, onSecondary = contentColor(secondary),
        secondaryContainer = mix(secondary, ramp.lines.tint), onSecondaryContainer = fg,
        tertiary = tertiary, onTertiary = contentColor(tertiary),
        tertiaryContainer = mix(tertiary, ramp.lines.tint), onTertiaryContainer = fg,
        error = error, onError = contentColor(error),
        errorContainer = mix(error, ramp.lines.tint), onErrorContainer = fg,
        background = bg, onBackground = fg,
        surface = bg, onSurface = fg,
        surfaceVariant = mix(fg, ramp.lines.variant), onSurfaceVariant = secondaryInk(bg, fg, highestSurface),
        surfaceContainerLowest = bg,
        surfaceContainerLow = mix(fg, ramp.low),
        surfaceContainer = mix(fg, ramp.container),
        surfaceContainerHigh = mix(fg, ramp.high),
        surfaceContainerHighest = highestSurface,
        surfaceBright = highestSurface, surfaceDim = bg,
        surfaceTint = bg,
        outline = mix(fg, ramp.lines.outline), outlineVariant = mix(fg, ramp.lines.outlineVariant),
        inverseSurface = fg, inverseOnSurface = bg, inversePrimary = contentColor(fg),
        scrim = bg,
    )
}

@Composable
fun KineticTheme(theme: PaletteTheme, content: @Composable () -> Unit) {
    val parsedPalette = remember(theme) { ParsedKineticPalette.from(theme) }
    val scheme = remember(theme) { theme.materialColorScheme() }
    val selection = remember(theme) {
        TextSelectionColors(
            parseColorHex(theme.cursorColor),
            parseColorHex(theme.selectionBackground).copy(alpha = 0.35f),
        )
    }
    MaterialTheme(colorScheme = scheme, typography = kineticTypography(), shapes = KineticShapes) {
        CompositionLocalProvider(
            LocalKineticPalette provides theme,
            LocalParsedKineticPalette provides parsedPalette,
            LocalTextSelectionColors provides selection,
        ) {
            content()
        }
    }
}
