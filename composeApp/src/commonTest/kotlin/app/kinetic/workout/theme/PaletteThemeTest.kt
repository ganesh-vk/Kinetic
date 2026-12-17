package app.kinetic.workout.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import app.kinetic.workout.core.theme.GhosttyThemes
import app.kinetic.workout.core.theme.GhosttyTheme
import app.kinetic.workout.core.theme.ThemeMode
import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.contrastRatio
import app.kinetic.workout.ui.theme.materialColorScheme
import app.kinetic.workout.ui.theme.parseColorHex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaletteThemeTest {
    @Test
    fun numericCursorHasContrastAgainstEveryPresetInputFill() {
        GhosttyThemes.sources.forEach { (name, source) ->
            val scheme = GhosttyTheme.parse(source).getOrThrow().materialColorScheme()
            val fill = scheme.surfaceContainerHigh.copy(alpha = 0.65f).compositeOver(scheme.surface)
            assertTrue(contrastRatio(scheme.onSurface, fill) >= 4.5f, "$name numeric cursor contrast")
        }
    }
    @Test
    fun pureBlackPresetKeepsBlackSurfacesBluePrimaryAndDistinctGreenCompletionColor() {
        val theme = GhosttyTheme.parse(GhosttyThemes.sources.getValue("AMOLED Pure Black")).getOrThrow()
        val scheme = theme.materialColorScheme()
        val green = parseColorHex(theme.palette[PaletteSlot.Green])
        assertEquals(ThemeMode.AMOLED, theme.mode())
        assertEquals(Color.Black, scheme.background)
        assertEquals(Color.Black, scheme.surface)
        assertEquals(parseColorHex("#409CFF"), scheme.primary)
        assertEquals(parseColorHex("#30DB5B"), green)
        assertTrue(green != scheme.primary)
        assertTrue(contrastRatio(green, Color.Black) >= 4.5f)
        // Neutral grey hierarchy, not a tinted or near-black fallback.
        assertEquals(parseColorHex("#0A0A0A"), scheme.surfaceContainerLow)
        assertEquals(parseColorHex("#121212"), scheme.surfaceContainer)
        assertEquals(parseColorHex("#1A1A1A"), scheme.surfaceContainerHigh)
        assertEquals(parseColorHex("#222222"), scheme.surfaceContainerHighest)
        // Off-white body text, not pure white.
        assertTrue(scheme.onSurface != Color.White)
        assertTrue(contrastRatio(scheme.onSurface, Color.Black) >= 15f)
    }

    @Test
    fun amoledPresetsKeepEveryBaseRoleBlackAndSeparateCardsAndInputs() {
        GhosttyThemes.sources.forEach { (name, source) ->
            val theme = GhosttyTheme.parse(source).getOrThrow()
            if (theme.mode() != ThemeMode.AMOLED) return@forEach
            val scheme = theme.materialColorScheme()
            listOf(
                scheme.background, scheme.surface, scheme.surfaceContainerLowest,
                scheme.surfaceDim, scheme.surfaceTint, scheme.scrim, scheme.inverseOnSurface,
            ).forEach { assertEquals(Color.Black, it, "$name black role") }
            val ladder = listOf(
                scheme.surface, scheme.surfaceContainerLow, scheme.surfaceContainer,
                scheme.surfaceContainerHigh, scheme.surfaceContainerHighest,
            )
            ladder.zipWithNext().forEach { (lower, higher) ->
                assertTrue(higher.luminance() > lower.luminance(), "$name surface steps must rise")
            }
            // Cards (surfaceContainer) on black and inputs (surfaceContainerHigh) on cards stay visible.
            assertTrue(contrastRatio(scheme.surfaceContainer, scheme.surface) >= 1.08f, "$name card on black")
            assertTrue(contrastRatio(scheme.surfaceContainerHigh, scheme.surfaceContainer) >= 1.05f, "$name input on card")
            assertTrue(scheme.surfaceContainerHighest.luminance() < 0.03f, "$name containers stay very dark")
            listOf(scheme.secondaryContainer, scheme.tertiaryContainer, scheme.errorContainer).forEach {
                assertTrue(contrastRatio(it, scheme.surface) >= 1.1f, "$name tinted container visible on black")
                assertTrue(contrastRatio(scheme.onSurface, it) >= 4.5f, "$name text on tinted container")
            }
        }
    }

    @Test
    fun explicitColorsReachMaterialRolesUnchanged() {
        GhosttyThemes.sources.values.forEach { source ->
            val theme = GhosttyTheme.parse(source).getOrThrow()
            val scheme = theme.materialColorScheme()
            assertEquals(parseColorHex(theme.background), scheme.background)
            assertEquals(parseColorHex(theme.foreground), scheme.onBackground)
            assertEquals(parseColorHex(theme.palette[4]), scheme.primary)
            assertEquals(parseColorHex(theme.palette[1]), scheme.error)
            assertEquals(parseColorHex(theme.selectionBackground), scheme.primaryContainer)
            assertEquals(parseColorHex(theme.selectionForeground), scheme.onPrimaryContainer)
            assertEquals(scheme.background, scheme.surfaceTint)
        }
    }

    @Test
    fun monochromePaletteHasNoGeneratedColorOrAmoledTransformation() {
        val theme = GhosttyThemes.default.copy(
            background = "#000000", foreground = "#FFFFFF", palette = List(16) { "#FFFFFF" },
            cursorColor = "#FFFFFF", cursorText = "#000000",
            selectionBackground = "#FFFFFF", selectionForeground = "#000000",
        )
        val scheme = theme.materialColorScheme()
        assertEquals(Color.Black, scheme.background)
        assertEquals(Color.Black, scheme.surface)
        assertEquals(Color.Black, scheme.onPrimary)
        val roles = listOf(
            scheme.primary, scheme.secondary, scheme.tertiary, scheme.error,
            scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh,
            scheme.surfaceContainerHighest, scheme.outline, scheme.outlineVariant,
            scheme.secondaryContainer, scheme.tertiaryContainer, scheme.errorContainer,
            scheme.inverseSurface, scheme.inverseOnSurface, scheme.inversePrimary,
        )
        roles.forEach { assertTrue(it.red == it.green && it.green == it.blue, "Unexpected colored role: $it") }
    }

    @Test
    fun bundledThemesHaveReadableBodyTextAcrossSurfaceHierarchy() {
        GhosttyThemes.sources.forEach { (name, source) ->
            val scheme = GhosttyTheme.parse(source).getOrThrow().materialColorScheme()
            listOf(
                scheme.background, scheme.surface, scheme.surfaceContainerLow, scheme.surfaceContainer,
                scheme.surfaceContainerHigh, scheme.surfaceContainerHighest,
            ).forEach { surface ->
                assertTrue(contrastRatio(surface, scheme.onSurface) >= 4.5f, "$name body text contrast")
                assertTrue(contrastRatio(surface, scheme.onSurfaceVariant) >= 4.5f, "$name secondary text contrast")
            }
            assertTrue(contrastRatio(scheme.background, scheme.onBackground) >= 4.5f, "$name text on background")
            assertTrue(contrastRatio(scheme.primary, scheme.onPrimary) >= 4.5f, "$name primary button contrast")
            assertTrue(
                contrastRatio(scheme.primaryContainer, scheme.onPrimaryContainer) >= 4.5f,
                "$name selected container contrast",
            )
            // Accent and error marks must at least meet the 3:1 non-text/UI threshold on the page.
            assertTrue(contrastRatio(scheme.primary, scheme.background) >= 3f, "$name accent on background")
            assertTrue(contrastRatio(scheme.error, scheme.background) >= 3f, "$name error on background")
        }
    }

    @Test
    fun secondaryInkIsReadableAndOutlinesRemainDecorativeAcrossEveryPreset() {
        GhosttyThemes.sources.forEach { (name, source) ->
            val theme = GhosttyTheme.parse(source).getOrThrow()
            val original = theme.export()
            val scheme = theme.materialColorScheme()
            listOf(
                scheme.background, scheme.surface, scheme.surfaceVariant,
                scheme.surfaceContainerLowest, scheme.surfaceContainerLow, scheme.surfaceContainer,
                scheme.surfaceContainerHigh, scheme.surfaceContainerHighest,
            ).forEach { surface ->
                assertTrue(contrastRatio(scheme.onSurfaceVariant, surface) >= 4.5f, "$name secondary ink on $surface")
            }
            assertTrue(scheme.onSurfaceVariant != scheme.onSurface, "$name secondary ink should be muted")
            assertTrue(
                contrastRatio(scheme.outline, scheme.surface) < contrastRatio(scheme.onSurfaceVariant, scheme.surface),
                "$name outline should be quieter than secondary ink",
            )
            assertTrue(
                contrastRatio(scheme.outlineVariant, scheme.surface) < contrastRatio(scheme.outline, scheme.surface),
                "$name separator should be quieter than outline",
            )
            assertEquals(original, theme.export(), "$name mapping must not rewrite saved colors")
        }
    }

    @Test
    fun customNeutralThemesKeepTheirColorsAndReadableSecondaryInk() {
        listOf("#171717" to "#FAFAFA", "#FAFAFA" to "#171717").forEach { (background, foreground) ->
            val theme = GhosttyThemes.default.copy(background = background, foreground = foreground)
            val original = theme.export()
            val scheme = theme.materialColorScheme()
            assertEquals(parseColorHex(background), scheme.surface)
            assertEquals(parseColorHex(foreground), scheme.onSurface)
            assertEquals(parseColorHex(theme.palette[4]), scheme.primary)
            assertTrue(contrastRatio(scheme.onSurfaceVariant, scheme.surfaceContainerHighest) >= 4.5f)
            assertEquals(original, theme.export())
        }
    }
}
