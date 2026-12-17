package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun rememberWorkoutReminderPermissionRequester(onResult: (Boolean) -> Unit): () -> Unit
