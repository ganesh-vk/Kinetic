package app.kinetic.workout.ui.screens.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kinetic.workout.presentation.workout.ActiveWorkoutUiState
import app.kinetic.workout.presentation.workout.MAX_REVIEW_DURATION_SECONDS
import app.kinetic.workout.presentation.workout.MAX_WORKOUT_HOURS
import app.kinetic.workout.presentation.workout.ReviewDurationInput
import app.kinetic.workout.ui.components.WorkoutMuscleDetailsSheet
import app.kinetic.workout.ui.components.WorkoutPhotos
import app.kinetic.workout.ui.components.KineticTextFieldDefaults
import app.kinetic.workout.ui.components.KineticTopAppBar
import kotlin.time.Duration.Companion.seconds

@Composable
internal fun WorkoutFinishReviewScreen(
    state: ActiveWorkoutUiState,
    onBack: () -> Unit,
    onEdit: (String, String, Long, ReviewDurationInput?) -> Unit,
    onConfirm: (Boolean?) -> Unit,
    modifier: Modifier = Modifier,
    onPhotosChanged: (List<String>) -> Unit = {},
    onPhotoPickerError: () -> Unit = {},
) {
    val session = state.session ?: return
    val review = state.finishReview ?: return
    val time = review.editedDuration ?: ReviewDurationInput(review.durationSeconds)
    fun editTime(input: ReviewDurationInput) = onEdit(review.name, review.notes, input.seconds, input)
    var attempts by remember(session.sessionId) { mutableStateOf(0) }
    val titleError = attempts > 0 && review.name.isBlank()
    val timeError = attempts > 0 && !review.validDuration
    val hours = time.hours.toLongOrNull()
    val hoursError = timeError && (hours == null || hours !in 0..MAX_WORKOUT_HOURS)
    val minutesError = when {
        !timeError || hoursError -> null
        hours == MAX_WORKOUT_HOURS -> "Maximum 168 hours"
        time.minutes.toLongOrNull() == 0L -> "Enter at least 1 minute"
        else -> "Use 0–59 minutes"
    }
    val titleFocus = remember { FocusRequester() }
    val hoursFocus = remember { FocusRequester() }
    val minutesFocus = remember { FocusRequester() }
    val titleView = remember { BringIntoViewRequester() }
    val timeView = remember { BringIntoViewRequester() }
    LaunchedEffect(attempts) {
        if (titleError) {
            titleFocus.requestFocus()
            titleView.bringIntoView()
        } else if (timeError) {
            (if (hoursError) hoursFocus else minutesFocus).requestFocus()
            timeView.bringIntoView()
        }
    }
    var showMuscles by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxSize().imePadding().padding(bottom = 16.dp)) {
        KineticTopAppBar(title = "Review workout", onBack = onBack, backEnabled = !state.isBusy, titleMaxLines = 2)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TextField(value = review.name, onValueChange = { onEdit(it, review.notes, review.durationSeconds, null) },
                isError = titleError, supportingText = if (titleError) ({ Text("Enter a title") }) else null,
                label = { Text("Title") }, singleLine = true, enabled = !state.isBusy,
                modifier = Modifier.fillMaxWidth().bringIntoViewRequester(titleView).focusRequester(titleFocus),
                colors = KineticTextFieldDefaults.colors(), shape = KineticTextFieldDefaults.shape)
            TextField(value = review.notes, onValueChange = { onEdit(review.name, it, review.durationSeconds, null) },
                label = { Text("Notes (optional)") }, minLines = 3, enabled = !state.isBusy,
                modifier = Modifier.fillMaxWidth(), colors = KineticTextFieldDefaults.colors(), shape = KineticTextFieldDefaults.shape)
            Row(Modifier.bringIntoViewRequester(timeView), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(value = time.hours, onValueChange = { editTime(time.copy(hours = it)) },
                    label = { Text("Hours") }, singleLine = true, enabled = !state.isBusy,
                    isError = hoursError, supportingText = if (hoursError) ({ Text("Use 0–168 hours") }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).focusRequester(hoursFocus),
                    colors = KineticTextFieldDefaults.colors(), shape = KineticTextFieldDefaults.shape)
                TextField(value = time.minutes, onValueChange = { editTime(time.copy(minutes = it)) },
                    label = { Text("Minutes") }, singleLine = true, enabled = !state.isBusy,
                    isError = minutesError != null, supportingText = if (minutesError != null) ({ Text(minutesError) }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).focusRequester(minutesFocus),
                    colors = KineticTextFieldDefaults.colors(), shape = KineticTextFieldDefaults.shape)
            }
            ActiveWorkoutSummary(session.copy(endedAt = session.startedAt + review.durationSeconds.coerceIn(0, MAX_REVIEW_DURATION_SECONDS).seconds),
                state.weightUnit, collapsed = true, onHeatmapClick = { showMuscles = true })
            WorkoutPhotos(state.photoDrafts ?: session.photoUris, enabled = !state.isBusy,
                onChanged = onPhotosChanged, onPickerError = onPhotoPickerError)
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        Button(enabled = !state.isBusy, onClick = {
            if (review.name.isBlank() || !review.validDuration) attempts++ else onConfirm(null)
        },
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 48.dp)) { Text(if (state.isBusy) "Saving…" else "Save workout") }
    }
    if (review.templateChoiceRequired) {
        AlertDialog(onDismissRequest = { onEdit(review.name, review.notes, review.durationSeconds, null) },
            title = { Text("Update template?") },
            text = { Text("Exercise order or set structure changed.") },
            confirmButton = { TextButton(enabled = !state.isBusy, onClick = {
                onConfirm(true)
            }) { Text("Update template") } },
            dismissButton = { TextButton(enabled = !state.isBusy, onClick = {
                onConfirm(false)
            }) { Text("Keep existing") } },
        )
    }
    if (showMuscles) WorkoutMuscleDetailsSheet(session, onDismiss = { showMuscles = false })
}
