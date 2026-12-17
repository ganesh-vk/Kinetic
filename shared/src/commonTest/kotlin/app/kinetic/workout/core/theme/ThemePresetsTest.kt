package app.kinetic.workout.core.theme

import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.ThemePreferences
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThemePresetsTest {
    private fun preset(name: String) = PaletteTheme.parse(ThemePresets.sources.getValue(name)).getOrThrow()

    @Test
    fun everyPresetDeclaresEveryColorRoleExplicitly() {
        val keys = listOf(
            "background", "foreground", "cursor-color", "cursor-text", "selection-background", "selection-foreground",
        )
        ThemePresets.sources.forEach { (name, source) ->
            val lines = source.lines().map { it.substringBefore('=').trim() to it }
            keys.forEach { key -> assertTrue(lines.any { it.first == key }, "$name must declare $key") }
            (0 until 16).forEach { slot ->
                assertTrue(source.lines().any { it.trim().startsWith("palette = $slot=") }, "$name must declare palette $slot")
            }
            assertEquals(16, PaletteTheme.parse(source).getOrThrow().palette.size, name)
        }
    }

    @Test
    fun presetsKeepALightDarkAndAmoledBalance() {
        val modes = ThemePresets.sources.values.map { PaletteTheme.parse(it).getOrThrow().mode() }
        ThemeMode.entries.forEach { mode -> assertTrue(modes.count { it == mode } >= 3, "$mode presets") }
        assertEquals(ThemeMode.AMOLED, preset("AMOLED Pure Black").mode())
        assertEquals("Catppuccin Frappe", ThemePresets.DEFAULT_NAME)
        assertEquals(preset("Catppuccin Frappe"), ThemePresets.default)
    }

    @Test
    fun retiredPresetNamesAliasToCurrentPresets() {
        assertEquals(
            mapOf(
                "Dracula OLED" to "AMOLED Pure Black",
                "Tokyo Night Day" to "Catppuccin Latte",
                "Solarized Light" to "Flexoki Light",
            ),
            ThemePresets.legacyAliases,
        )
        ThemePresets.legacyAliases.forEach { (old, target) ->
            assertTrue(old !in ThemePresets.sources, "$old is retired")
            assertTrue(target in ThemePresets.sources, "$target is bundled")
            assertEquals(target, ThemePresets.canonicalName(old))
            val preferences = ThemePreferences(selectedTheme = old)
            assertTrue(preferences.isValid(), "$old stays a valid saved selection")
            assertEquals(preset(target), preferences.resolve())
            assertEquals(preset(target), preferences.resolve(isSystemDark = true))
            assertEquals(target, preferences.resolvedName(old))
            // Retired dark/light names keep their mode, so follow-system users are not jolted.
            assertEquals(
                if (old == "Dracula OLED") ThemeMode.AMOLED else ThemeMode.LIGHT,
                preset(target).mode(),
            )
        }
        assertNull(ThemePresets.canonicalName("Missing"))
        assertEquals("Catppuccin Frappe", ThemePreferences().resolvedName("Missing"))
    }

    @Test
    fun savedPreferencesWithRetiredNamesDecodeAndResolve() {
        val json = """{"ui":{"theme":{"selectedTheme":"Dracula OLED","followSystem":true,""" +
            """"lightTheme":"Solarized Light","darkTheme":"Tokyo Night Day"}}}"""
        val theme = Json { ignoreUnknownKeys = true }.decodeFromString<KineticPreferences>(json).ui.theme
        assertTrue(theme.isValid())
        assertEquals(preset("Flexoki Light"), theme.resolve(isSystemDark = false))
        assertEquals(preset("Catppuccin Latte"), theme.resolve(isSystemDark = true))
        assertEquals(preset("AMOLED Pure Black"), theme.copy(followSystem = false).resolve(isSystemDark = true))
    }

    @Test
    fun customThemeSavedBeforeAPresetOfTheSameNameStillWinsAndValidates() {
        val custom = ThemePresets.default.copy(background = "#101010").export()
        val preferences = ThemePreferences(selectedTheme = "GitHub Dark", customThemes = mapOf("GitHub Dark" to custom))
        assertNotNull(ThemePresets.sources["GitHub Dark"])
        assertTrue(preferences.isValid())
        assertEquals("#101010", preferences.resolve().background)
        assertEquals("GitHub Dark", preferences.resolvedName("GitHub Dark"))
    }
}
