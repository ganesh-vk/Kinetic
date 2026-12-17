package app.kinetic.workout.domain.model.preferences

import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemePresets
import kotlinx.serialization.Serializable

@Serializable
data class ThemePreferences(
    val selectedTheme: String = ThemePresets.DEFAULT_NAME,
    val followSystem: Boolean = false,
    val lightTheme: String = "Catppuccin Latte",
    val darkTheme: String = ThemePresets.DEFAULT_NAME,
    val customThemes: Map<String, String> = emptyMap(),
) {
    /**
     * Custom names may equal a built-in name when the preset was bundled after the custom theme
     * was saved; the custom definition shadows the preset. New collisions are refused on save.
     * Retired built-in names stay valid selections through [ThemePresets.legacyAliases].
     */
    fun isValid(): Boolean {
        val names = customThemes.keys.map { it.lowercase() }
        val definitionsValid = customThemes.all { (name, source) ->
            name.isNotBlank() && name == name.trim() && name.length <= MAX_THEME_NAME_LENGTH &&
                PaletteTheme.parse(source).isSuccess
        }
        val selectable = selectedTheme in customThemes || ThemePresets.canonicalName(selectedTheme) != null
        return definitionsValid && names.distinct().size == names.size && selectable
    }

    /** The name [name] renders as: a custom theme, the current built-in (following aliases), or the default. */
    fun resolvedName(name: String): String =
        if (name in customThemes) name else ThemePresets.canonicalName(name) ?: ThemePresets.DEFAULT_NAME

    fun source(name: String): String = customThemes[name]
        ?: ThemePresets.sources.getValue(resolvedName(name))

    fun resolve(): PaletteTheme {
        return PaletteTheme.parse(source(selectedTheme)).getOrElse { ThemePresets.default }
    }

    fun resolve(isSystemDark: Boolean): PaletteTheme {
        val name = if (followSystem) {
            if (isSystemDark) darkTheme else lightTheme
        } else {
            selectedTheme
        }
        return PaletteTheme.parse(source(name)).getOrElse { ThemePresets.default }
    }
}

private const val MAX_THEME_NAME_LENGTH = 80
