package app.kinetic.workout.domain.model.preferences

import kotlinx.serialization.Serializable

@Serializable
enum class AdvancedTrackingMode {
    NONE,
    RPE,
    RIR,
}

@Serializable
data class UiPreferences(
    val theme: ThemePreferences = ThemePreferences(),
    // Legacy backup fields. Appearance is controlled exclusively by theme.
    val themeMode: ThemeMode = ThemeMode.DARK,
    val themeSeedColor: String = "#0EA5E9",
    val useDynamicColors: Boolean = false,
    val fontSize: FontSize = FontSize.MEDIUM,
    val showExerciseDescriptions: Boolean = true,
    val showExerciseImages: Boolean = true,
    val showExerciseNotes: Boolean = true,
    val compactMode: Boolean = false,
    val showCompletedSetsSeparately: Boolean = false,
    val unitSystem: String = "METRIC",
    val showRpe: Boolean = false,
    val showRir: Boolean = false,
    val advancedTrackingMode: AdvancedTrackingMode = AdvancedTrackingMode.NONE,
)

@Serializable
enum class ThemeMode {
    LIGHT,
    DARK,
    SYSTEM,
    AMOLED,
}

@Serializable
enum class FontSize {
    SMALL,
    MEDIUM,
    LARGE,
}
