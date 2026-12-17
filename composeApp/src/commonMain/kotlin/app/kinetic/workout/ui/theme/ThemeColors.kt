@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.theme

import androidx.compose.ui.graphics.Color

private val HEX_COLOR_REGEX = Regex("#[0-9a-fA-F]{6}")

fun parseColorHex(hex: String): Color {
    require(HEX_COLOR_REGEX.matches(hex)) { "Use a six-digit hex color." }
    return Color(hex.removePrefix("#").toLong(16) or 0xFF000000)
}

object PaletteSlot {
    const val Black = 0
    const val Red = 1
    const val Green = 2
    const val Yellow = 3
    const val Blue = 4
    const val Magenta = 5
    const val Cyan = 6
    const val White = 7
    const val BrightBlack = 8
    const val BrightRed = 9
    const val BrightGreen = 10
    const val BrightYellow = 11
    const val BrightBlue = 12
    const val BrightMagenta = 13
    const val BrightCyan = 14
    const val BrightWhite = 15
}
