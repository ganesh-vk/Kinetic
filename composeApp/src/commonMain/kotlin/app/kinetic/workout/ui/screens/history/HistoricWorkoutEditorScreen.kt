@file:OptIn(ExperimentalComposeUiApi::class)

package app.kinetic.workout.ui.screens.history

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.SupersetPosition
import app.kinetic.workout.domain.model.supersetPosition
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.history.HistoricWorkoutEditorScreenModel
import app.kinetic.workout.presentation.history.HistoricWorkoutUiState
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.ui.components.*
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Drag_indicator
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
fun HistoricWorkoutEditorScreen(
    screenModel: HistoricWorkoutEditorScreenModel,
    sessionId: String?,
    onBack: () -> Unit = {},
    onNavigateToExerciseStats: (String) -> Unit = {},
    onNavigateToExerciseReorder: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()

    LaunchedEffect(sessionId) {
        screenModel.loadSession(sessionId)
    }

    LaunchedEffect(state.isSaved) {
        if (state.isSaved && !state.isLoading) {
            onBack()
        }
    }

    var showExitConfirmation by remember { mutableStateOf(false) }
    val requestBack = {
        if (!state.isSaving) {
            if (state.isDirty) showExitConfirmation = true else onBack()
        }
    }
    BackHandler(enabled = !state.isLoading, onBack = requestBack)
    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text("Save changes?") },
            text = { Text("Discarding will lose your unsaved changes.") },
            confirmButton = {
                TextButton(onClick = { showExitConfirmation = false; screenModel.saveChanges() }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        screenModel.discardChanges()
                        showExitConfirmation = false
                        onBack()
                    }) { Text("Discard") }
                    TextButton(onClick = { showExitConfirmation = false }) { Text("Cancel") }
                }
            },
        )
    }

    HistoricWorkoutContent(
        state = state,
        screenModel = screenModel,
        onBack = requestBack,
        onNavigateToExerciseStats = onNavigateToExerciseStats,
        onNavigateToExerciseReorder = onNavigateToExerciseReorder,
        modifier = modifier,
    )
}

@Composable
private fun HistoricWorkoutContent(
    state: HistoricWorkoutUiState,
    screenModel: HistoricWorkoutEditorScreenModel,
    onBack: () -> Unit,
    onNavigateToExerciseStats: (String) -> Unit,
    onNavigateToExerciseReorder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isLoading) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val session = state.session
    if (session == null) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = state.error ?: "Session not found",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }

    var showSwapPickerForOrder by remember { mutableStateOf<Int?>(null) }
    var showAddPicker by remember { mutableStateOf(false) }
    var editingExercise by remember { mutableStateOf<Exercise?>(null) }
    var showCreateExercise by remember { mutableStateOf(false) }
    var createExerciseSwapOrder by remember { mutableStateOf<Int?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showSaveTemplateDialog by remember { mutableStateOf(false) }
    var showHeatmapDetails by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf(session.name) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimeDialog by remember { mutableStateOf(false) }

    if (showDatePicker) {
        ScrollableDatePickerDialog(
            initialDate = session.startedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date,
            title = "Select workout date",
            onDismiss = { showDatePicker = false },
            onDateSelected = {
                screenModel.updateSessionDate(it)
                showDatePicker = false
            },
        )
    }

    if (showTimeDialog) {
        val localStart = session.startedAt.toLocalDateTime(TimeZone.currentSystemDefault())
        var hour by remember(session.startedAt) { mutableStateOf(localStart.hour.toString().padStart(2, '0')) }
        var minute by remember(session.startedAt) { mutableStateOf(localStart.minute.toString().padStart(2, '0')) }
        AlertDialog(
            onDismissRequest = { showTimeDialog = false },
            title = { Text("Workout start time") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = hour,
                        onValueChange = { hour = it.take(2) },
                        placeholder = { Text("Hour") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = KineticTextFieldDefaults.shape,
                        colors = KineticTextFieldDefaults.dialogColors(),
                    )
                    TextField(
                        value = minute,
                        onValueChange = { minute = it.take(2) },
                        placeholder = { Text("Minute") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = KineticTextFieldDefaults.shape,
                        colors = KineticTextFieldDefaults.dialogColors(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        screenModel.updateSessionStartTime(hour.toIntOrNull() ?: -1, minute.toIntOrNull() ?: -1)
                        showTimeDialog = false
                    },
                    enabled = hour.toIntOrNull() in 0..23 && minute.toIntOrNull() in 0..59,
                ) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { showTimeDialog = false }) { Text("Cancel") } },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete workout?") },
            text = { Text("This workout will be permanently deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        screenModel.deleteSession()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSaveTemplateDialog) {
        AlertDialog(
            onDismissRequest = {
                showSaveTemplateDialog = false
                screenModel.clearTemplateSaveStatus()
            },
            title = { Text("Save as template") },
            text = {
                Column {
                    TextField(
                        value = templateName,
                        onValueChange = {
                            templateName = it
                            screenModel.clearTemplateSaveStatus()
                        },
                        placeholder = { Text("Template name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = KineticTextFieldDefaults.shape,
                        isError = state.templateSaveError != null,
                        supportingText = state.templateSaveError?.let { err ->
                            { Text(err, color = MaterialTheme.colorScheme.error) }
                        },
                        colors = KineticTextFieldDefaults.dialogColors(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        screenModel.saveAsTemplate(templateName) {
                            showSaveTemplateDialog = false
                        }
                    },
                    enabled = templateName.isNotBlank() && !state.isSaving,
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSaveTemplateDialog = false
                    screenModel.clearTemplateSaveStatus()
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    val weightUnit = state.weightUnit
    val recordsByExercise = remember(state.recordDimensions) {
        state.recordDimensions.entries.groupBy { it.key.exerciseOrder }
            .mapValues { (_, records) -> records.associate { it.key.setId to it.value } }
    }

    Column(modifier = modifier.fillMaxSize()) {
        KineticTopAppBar(
            title = if (state.isNew) "Log past workout" else "Edit workout",
            onBack = onBack,
            actions = {
                if (session.exercises.size > 1) {
                    IconButton(onClick = onNavigateToExerciseReorder) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Drag_indicator,
                            contentDescription = "Reorder exercises",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = screenModel::saveChanges,
                    enabled = !state.isSaving && state.timeError == null && state.setsError == null,
                ) { Text(if (state.isNew) "Save workout" else "Save changes") }
            }
        )

        state.templateSaveMessage?.let { msg ->
            KineticCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { screenModel.clearTemplateSaveStatus() },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Close,
                            contentDescription = "Dismiss",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        listOfNotNull(state.error, state.setsError).distinct().forEach {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).testTag("history-editor-list"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "metadata") {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextField(
                        value = session.name,
                        onValueChange = { screenModel.updateSessionName(it) },
                        placeholder = { Text("Workout name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = KineticTextFieldDefaults.shape,
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        colors = KineticTextFieldDefaults.colors(),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { showDatePicker = true },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Text(formatDate(session.startedAt), fontWeight = FontWeight.Medium)
                        }
                        FilledTonalButton(
                            onClick = { showTimeDialog = true },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            val start = session.startedAt.toLocalDateTime(TimeZone.currentSystemDefault())
                            Text(
                                "${start.hour.toString().padStart(2, '0')}:${start.minute.toString().padStart(2, '0')}",
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    TextField(
                        value = state.durationMinutesInput,
                        onValueChange = screenModel::updateDurationMinutes,
                        label = { Text("Duration (minutes)") },
                        isError = state.timeError != null,
                        supportingText = state.timeError?.let { message -> { Text(message) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = KineticTextFieldDefaults.shape,
                        colors = KineticTextFieldDefaults.colors(),
                    )
                    // Local text so typing never waits on the model round-trip.
                    var sessionNotes by remember(session.sessionId) { mutableStateOf(session.notes.orEmpty()) }
                    TextField(
                        value = sessionNotes,
                        onValueChange = {
                            sessionNotes = it
                            screenModel.updateSessionNotes(it)
                        },
                        placeholder = { Text("Workout notes") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = KineticTextFieldDefaults.shape,
                        colors = KineticTextFieldDefaults.colors(),
                        minLines = 2,
                    )
                }
            }

            item(key = "summary") {
                val totalVolume = session.exercises.sumOf { exercise ->
                    exercise.sets.sumOf { if (it.setType == SetType.Warmup) 0.0 else (it.weightKg ?: 0.0) * it.reps }
                }
                val volumeText = if (state.weightUnit == WeightUnit.KG) {
                    "${totalVolume.toInt()} kg"
                } else {
                    "${(totalVolume * 2.20462).toInt()} lb"
                }
                WorkoutSummaryBar(
                    session = session,
                    duration = app.kinetic.workout.presentation.workout.formatWorkoutDuration(session.actualDuration?.inWholeSeconds ?: 0),
                    volume = volumeText,
                    totalSets = session.exercises.sumOf { exercise -> exercise.sets.count { it.setType != SetType.Warmup } },
                    collapsed = false,
                    onHeatmapClick = { showHeatmapDetails = true },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            item(key = "photos") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    WorkoutPhotos(session.photoUris, enabled = !state.isSaving,
                        onChanged = screenModel::updatePhotos, onPickerError = screenModel::reportPhotoPickerError)
                }
            }

            items(
                items = session.exercises,
                key = { exercise -> exercise.sessionExerciseId },
                contentType = { "exercise" },
            ) { exerciseInSession ->
                val exerciseUi = remember(
                    exerciseInSession,
                    state.previousSets[exerciseInSession.exercise.id],
                    state.previousNotes[exerciseInSession.exercise.id],
                ) {
                    ExerciseInSessionUi(
                        exercise = exerciseInSession,
                        lastSessionSets = state.previousSets[exerciseInSession.exercise.id] ?: emptyList(),
                        lastSessionNotes = state.previousNotes[exerciseInSession.exercise.id],
                        unitOverride = exerciseInSession.exercise.weightUnitOverride,
                    )
                }
                val supersetIndex = session.exercises.indexOfFirst { it.sessionExerciseId == exerciseInSession.sessionExerciseId }
                val supersetPos = supersetPosition(session.exercises.map { it.supersetGroup }, supersetIndex)
                val showSectionDivider = supersetIndex in 0 until session.exercises.lastIndex &&
                    supersetPos != SupersetPosition.FIRST &&
                    supersetPos != SupersetPosition.MIDDLE
                Column(modifier = Modifier.fillMaxWidth()) {
                    SupersetFrame(supersetPos, itemSpacing = 16.dp) {
                        Box(modifier = Modifier.padding(start = if (supersetPos != null) 12.dp else 0.dp)) {
                            ExerciseSection(
                                exerciseUi = exerciseUi,
                                onLogSet = { _, _, _, _, _ -> },
                                onSwapExercise = { exerciseOrder ->
                                    showSwapPickerForOrder = exerciseOrder
                                },
                                onAddExercise = {
                                    showAddPicker = true
                                },
                                onUpdateNotes = { notes ->
                                    screenModel.updateExerciseNotes(exerciseInSession.order, notes)
                                },
                                onWeightUnitSelected = { unit ->
                                    screenModel.updateExerciseWeightUnit(exerciseInSession.exercise.id, unit)
                                },
                                onClearWeightUnitOverride = {
                                    screenModel.updateExerciseWeightUnit(exerciseInSession.exercise.id, null)
                                },
                                unitSystem = state.weightUnit,
                                advancedTrackingMode = state.advancedTrackingMode,
                                onExerciseClick = {
                                    onNavigateToExerciseStats(exerciseInSession.exercise.id)
                                },
                                onLongPress = onNavigateToExerciseReorder,
                                onEditExerciseClick = { editingExercise = exerciseInSession.exercise },
                                onSetsChanged = { order, sets ->
                                    screenModel.updateSets(
                                        order,
                                        sets,
                                        exerciseInSession.exercise.weightUnitOverride ?: weightUnit,
                                    )
                                },
                                recordDimensions = recordsByExercise[exerciseInSession.order].orEmpty(),
                                onDeleteExercise = { order ->
                                    screenModel.deleteExercise(order)
                                },
                                activeWorkoutPresentation = true,
                            )
                        }
                    }
                    if (showSectionDivider) {
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }

            item(key = "add-exercise") {
                Button(
                    onClick = { showAddPicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Text("+ Add exercise", style = MaterialTheme.typography.labelLarge)
                }
            }

            item(key = "actions") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            templateName = session.name
                            screenModel.clearTemplateSaveStatus()
                            showSaveTemplateDialog = true
                        },
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp),
                    ) { Text("Save as template", style = MaterialTheme.typography.labelLarge) }
                    if (!state.isNew) FilledTonalButton(
                        onClick = {
                            showDeleteDialog = true
                        },
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text("Delete workout", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            item(key = "footer-spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showHeatmapDetails) {
        WorkoutMuscleDetailsSheet(
            session = session,
            onDismiss = { showHeatmapDetails = false },
            heatmapTitle = "Worked muscles",
        )
    }

    // Swap Picker
    if (showSwapPickerForOrder != null) {
        val order = showSwapPickerForOrder!!
        ExercisePickerSheet(
            replacing = true,
            exercises = state.availableExercises,
            onDismiss = { showSwapPickerForOrder = null },
            onExerciseSelected = { exerciseId ->
                screenModel.swapExercise(order, exerciseId)
                showSwapPickerForOrder = null
            },
            onCreateExercise = {
                showSwapPickerForOrder = null
                createExerciseSwapOrder = order
                showCreateExercise = true
            }
        )
    }

    // Add Picker
    if (showAddPicker) {
        ExercisePickerSheet(
            exercises = state.availableExercises,
            onDismiss = { showAddPicker = false },
            onExerciseSelected = { exerciseId ->
                val exercise = state.availableExercises.firstOrNull { it.id == exerciseId }
                if (exercise != null) {
                    screenModel.addExercise(exercise)
                }
                showAddPicker = false
            },
            onCreateExercise = {
                showAddPicker = false
                createExerciseSwapOrder = null
                showCreateExercise = true
            }
        )
    }

    if (showCreateExercise) {
        CreateExerciseSheet(
            onDismiss = {
                showCreateExercise = false
                createExerciseSwapOrder = null
            },
            onSaved = { exercise ->
                screenModel.createExercise(exercise, createExerciseSwapOrder)
                showCreateExercise = false
                createExerciseSwapOrder = null
            },
        )
    }

    // Edit Exercise Sheet
    if (editingExercise != null) {
        EditExerciseSheet(
            exercise = editingExercise!!,
            onDismiss = { editingExercise = null },
            onSaved = { updatedExercise ->
                screenModel.updateExercise(updatedExercise)
                editingExercise = null
            },
        )
    }
}

internal fun formatDate(
    instant: kotlinx.datetime.Instant,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val localDate = instant.toLocalDateTime(timeZone).date.toString()
    val parts = localDate.split("-")
    if (parts.size == 3) {
        return "${parts[2]}/${parts[1]}/${parts[0].takeLast(2)}"
    }
    return localDate
}
