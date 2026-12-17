package app.kinetic.workout.ui.screens.history

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import app.kinetic.workout.presentation.history.HistoricWorkoutEditorScreenModel
import app.kinetic.workout.presentation.history.HistoricWorkoutUiState
import app.kinetic.workout.ui.screens.workout.ExerciseReorderContent

@Composable
fun HistoricExerciseReorderScreen(
    state: HistoricWorkoutUiState,
    screenModel: HistoricWorkoutEditorScreenModel,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    ExerciseReorderContent(
        session = state.session,
        isBusy = state.isSaving,
        message = state.error,
        onReorder = { screenModel.reorderExercises(it) },
        onBack = onBack,
        modifier = modifier.testTag("historic-exercise-reorder-screen"),
        emptyText = "No workout",
        rowTestTagPrefix = "historic-exercise-reorder-row",
    )
}
