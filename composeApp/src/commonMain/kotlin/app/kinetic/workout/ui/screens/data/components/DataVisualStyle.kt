@file:Suppress("MagicNumber") // Quiet grid and selection opacity.

package app.kinetic.workout.ui.screens.data.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor

/** Shared analytics surfaces and grid; chart emphasis uses the theme's primary role. */
internal object DataVisualStyle {
    val grid: Color
        @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)

    val track: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainerHighest

    val surface: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainerLow

    /** Soft accent fill behind a selected choice. */
    val selection: Color
        @Composable get() = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

    /** Green for an increase, error for a decrease, muted when unchanged. */
    @Composable
    fun deltaColor(sign: Int): Color = when {
        sign > 0 -> paletteColor(PaletteSlot.Green)
        sign < 0 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
