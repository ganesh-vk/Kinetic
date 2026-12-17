package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable

/** While in composition, the keyboard resizes the screen instead of panning it, so inset padding is not doubled. */
@Composable
expect fun ResizeForKeyboard()
