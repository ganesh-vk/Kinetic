package app.kinetic.workout.core.theme

import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.ThemePreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GhosttyThemeTest {
    @Test
    fun bundledThemesAndEditedBlackThemeRoundTrip() {
        for ((_, source) in GhosttyThemes.sources) {
            val theme = GhosttyTheme.parse(source).getOrThrow()
            assertEquals(theme, GhosttyTheme.parse(theme.export()).getOrThrow())
        }
        val black = GhosttyThemes.default.copy(background = "#000000", foreground = "#FFFFFF")
        assertEquals(black, GhosttyTheme.parse(black.export()).getOrThrow())
    }

    @Test
    fun acceptsCommentsCrLfQuotedColorsAndLastOverride() {
        val source = "# Imported theme\r\n" + GhosttyThemes.default.export().replace("\n", "\r\n") +
            "background = 000000\r\nforeground = \"#FFFFFF\"\r\npalette = 4=#FFFFFF\r\n" +
            "font-size = 18\r\ncommand = ignored\r\npalette = 255=#123456\r\n"
        val theme = GhosttyTheme.parse(source).getOrThrow()
        assertEquals("#000000", theme.background)
        assertEquals("#FFFFFF", theme.foreground)
        assertEquals("#FFFFFF", theme.palette[4])
        assertEquals(16, theme.palette.size)
    }

    @Test
    fun malformedColorsMissingSlotsAndInvalidIndexesFailWithoutThrowing() {
        val source = GhosttyThemes.default.export()
        val invalid = listOf(
            "", "palette = x=#000000", source + "background = #FFFF",
            source + "palette = 256=#000000", source + "palette = -1=#000000",
            source + "palette = 2=not-a-color", source.replace("palette = 5=", "unsupported = 5="),
            source.replace("foreground =", "foregroun ="), "a".repeat(65_537),
        )
        invalid.forEach { assertTrue(GhosttyTheme.parse(it).isFailure) }
    }

    @Test
    fun omittedCursorAndSelectionColorsHaveDeterministicDefaults() {
        val source = GhosttyThemes.default.export().lineSequence()
            .filterNot { it.startsWith("cursor-") || it.startsWith("selection-") }.joinToString("\n")
        val theme = GhosttyTheme.parse(source).getOrThrow()
        assertEquals(theme.foreground, theme.cursorColor)
        assertEquals(theme.background, theme.cursorText)
        assertEquals(theme.palette[8], theme.selectionBackground)
    }

    @Test
    fun fixedAndSystemSelectionsResolveWithoutChangingColors() {
        val preferences = ThemePreferences(selectedTheme = "Tokyo Night")
        assertEquals(preferences.resolve(false), preferences.resolve(true))
        val system = preferences.copy(followSystem = true)
        assertEquals("#1A1B26", system.resolve().background)
        assertEquals("#EFF1F5", system.resolve(false).background)
        assertEquals("#303446", system.resolve(true).background)
        assertEquals(GhosttyThemes.default, preferences.copy(selectedTheme = "Missing").resolve(false))
        val corrupt = preferences.copy(selectedTheme = "Broken", customThemes = mapOf("Broken" to "invalid"))
        assertEquals(GhosttyThemes.default, corrupt.resolve(true))
    }

    @Test
    fun customDefinitionsSurvivePreferenceSerializationAndOldPreferencesUseDefaults() {
        val black = GhosttyThemes.default.copy(background = "#000000", foreground = "#FFFFFF")
        val theme = ThemePreferences(selectedTheme = "Midnight", customThemes = mapOf("Midnight" to black.export()))
        val preferences = KineticPreferences().let { it.copy(ui = it.ui.copy(theme = theme)) }
        val restored = Json.decodeFromString<KineticPreferences>(Json.encodeToString(preferences))
        assertEquals(theme, restored.ui.theme)
        assertEquals(black, restored.ui.theme.resolve(false))
        assertEquals(ThemePreferences(), Json.decodeFromString<KineticPreferences>("{}").ui.theme)
    }
}
