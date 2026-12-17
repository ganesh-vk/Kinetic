@file:Suppress("MagicNumber")

package app.kinetic.workout.core.theme

enum class ThemeMode {
    DARK,
    LIGHT,
    AMOLED;

    fun displayName(): String = when (this) {
        DARK -> "Dark"
        LIGHT -> "Light"
        AMOLED -> "AMOLED"
    }
}

/** Color palette theme with foreground, background, and 16-slot ANSI palette. */
data class PaletteTheme(
    val background: String,
    val foreground: String,
    val palette: List<String>,
    val cursorColor: String,
    val cursorText: String,
    val selectionBackground: String,
    val selectionForeground: String,
) {
    fun mode(): ThemeMode {
        if (background.equals("#000000", ignoreCase = true)) return ThemeMode.AMOLED
        val hex = background.removePrefix("#")
        val r = hex.substring(0, 2).toInt(16) / 255.0
        val g = hex.substring(2, 4).toInt(16) / 255.0
        val b = hex.substring(4, 6).toInt(16) / 255.0
        val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
        return if (luminance < 0.5) ThemeMode.DARK else ThemeMode.LIGHT
    }

    fun export(): String = buildString {
        palette.forEachIndexed { index, color -> appendLine("palette = $index=$color") }
        appendLine("background = $background")
        appendLine("foreground = $foreground")
        appendLine("cursor-color = $cursorColor")
        appendLine("cursor-text = $cursorText")
        appendLine("selection-background = $selectionBackground")
        appendLine("selection-foreground = $selectionForeground")
    }

    companion object {
        private const val MAX_SOURCE_LENGTH = 65_536
        private const val MAX_PALETTE_INDEX = 255
        private const val APP_PALETTE_SIZE = 16
        private const val DEFAULT_SELECTION_INDEX = 8
        private val colorPattern = Regex("#?[0-9a-fA-F]{6}")
        private val colorKeys = setOf(
            "background", "foreground", "cursor-color", "cursor-text",
            "selection-background", "selection-foreground",
        )

        fun parse(source: String): Result<PaletteTheme> = runCatching {
            require(source.length <= MAX_SOURCE_LENGTH) { "Theme must be smaller than 64 KB." }
            val colors = mutableMapOf<String, String>()
            val palette = mutableMapOf<Int, String>()
            source.lineSequence().forEachIndexed { index, raw ->
                val line = raw.trim()
                if (line.isNotEmpty() && !line.startsWith('#')) {
                    val key = line.substringBefore('=').trim()
                    if (key == "palette" || key in colorKeys) {
                        require('=' in line) { "Line ${index + 1}: expected key = value." }
                        val value = line.substringAfter('=').trim().removeSurrounding("\"")
                        if (key == "palette") {
                            val slot = value.substringBefore('=').trim().toIntOrNull()
                            require(slot != null && slot in 0..MAX_PALETTE_INDEX && '=' in value) {
                                "Line ${index + 1}: palette index must be 0–255."
                            }
                            palette[slot] = parseColor(value.substringAfter('=').trim(), index)
                        } else {
                            colors[key] = parseColor(value, index)
                        }
                    }
                }
            }
            val background = requireNotNull(colors["background"]) { "Missing background." }
            val foreground = requireNotNull(colors["foreground"]) { "Missing foreground." }
            val entries = (0 until APP_PALETTE_SIZE).map { requireNotNull(palette[it]) { "Missing palette = $it=…" } }
            PaletteTheme(
                background, foreground, entries,
                colors["cursor-color"] ?: foreground,
                colors["cursor-text"] ?: background,
                colors["selection-background"] ?: entries[DEFAULT_SELECTION_INDEX],
                colors["selection-foreground"] ?: foreground,
            )
        }

        private fun parseColor(value: String, line: Int): String {
            require(colorPattern.matches(value)) { "Line ${line + 1}: use a six-digit hex color." }
            return "#${value.removePrefix("#").uppercase()}"
        }
    }
}

typealias GhosttyTheme = PaletteTheme
