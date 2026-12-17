package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun rememberCsvFilePicker(
    onFileSelected: (String) -> Unit,
    onError: (String) -> Unit,
): () -> Unit
