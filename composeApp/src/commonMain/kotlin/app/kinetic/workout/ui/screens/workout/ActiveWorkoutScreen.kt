package app.kinetic.workout.ui.screens.workout

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.domain.model.*
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.workout.*
import app.kinetic.workout.ui.components.*
import app.kinetic.workout.ui.platform.rememberWorkoutReminderPermissionRequester
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Timer
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.seconds

private const val SUMMARY_COLLAPSE_THRESHOLD_PX = 24
private const val MILLIS_PER_MINUTE = 60_000L

private class RestEdit(val occurrenceId: Long) {
    var isOpen = true
}

@Composable
fun ActiveWorkoutScreen(
    state: ActiveWorkoutUiState,
    screenModel: ActiveWorkoutScreenModel,
    onBack: () -> Unit = {},
    onWorkoutCompleted: (String) -> Unit = {},
    onNavigateToExerciseStats: (String) -> Unit = {},
    onNavigateToExerciseReorder: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val holder = rememberSaveableStateHolder()
    if (state.session != null && state.finishReview != null) {
        WorkoutFinishReviewScreen(state, onBack = screenModel::dismissFinishReview,
            onEdit = screenModel::editFinishReview,
            onPhotosChanged = screenModel::updateWorkoutPhotos,
            onPhotoPickerError = screenModel::reportPhotoPickerError,
            onConfirm = { choice -> screenModel.confirmFinishReview(choice, onWorkoutCompleted) }, modifier = modifier)
    } else {
        holder.SaveableStateProvider(state.session?.sessionId ?: "empty") {
            ActiveWorkoutContent(state, screenModel, onNavigateToExerciseStats,
                onNavigateToExerciseReorder, modifier)
        }
    }
}

@Composable
private fun ActiveWorkoutContent(
    state: ActiveWorkoutUiState,
    screenModel: ActiveWorkoutScreenModel,
    onNavigateToExerciseStats: (String) -> Unit,
    onNavigateToExerciseReorder: () -> Unit,
    modifier: Modifier,
) {
    val session = state.session

    if (state.isBusy && session == null) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    if (session == null) {
        EmptyWorkoutState(
            onStartFreestyle = screenModel::startFreestyleSession,
            isBusy = state.isBusy,
            modifier = modifier,
        )
        return
    }

    var showSwapPickerForOrder by remember { mutableStateOf<Int?>(null) }
    var showAddPicker by remember { mutableStateOf(false) }
    var editingExercise by remember { mutableStateOf<Exercise?>(null) }
    var showCreateExercise by remember { mutableStateOf(false) }
    var createExerciseSwapOrder by remember { mutableStateOf<Int?>(null) }
    var showWarmupForOrder by remember { mutableStateOf<Int?>(null) }
    var warmupFirstSetOrder by remember { mutableStateOf<Int?>(null) }
    var showHeatmapDetails by remember { mutableStateOf(false) }
    var restEdit by remember(session.sessionId) { mutableStateOf<RestEdit?>(null) }
    var removeOccurrenceId by remember(session.sessionId) { mutableStateOf<Long?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun closeKeyboard() {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    val exerciseListState = rememberLazyListState()
    val setFeedback = remember(session.sessionId) { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val isSummaryCollapsed by remember {
        derivedStateOf {
            exerciseListState.firstVisibleItemIndex > 0 ||
                exerciseListState.firstVisibleItemScrollOffset > SUMMARY_COLLAPSE_THRESHOLD_PX
        }
    }
    val exercises = session.exercises
    val supersetGroups = remember(exercises) { exercises.map { it.supersetGroup } }
    val restSecondsByOrder = remember(exercises, state.restDurationSource) {
        exercises.associate { occurrence ->
            val templateRest = occurrence.restBetweenSets?.inWholeSeconds?.toInt()?.takeIf { it > 0 }
                ?.takeIf { state.restDurationSource == app.kinetic.workout.domain.model.preferences.RestDurationSource.TEMPLATE }
            occurrence.order to (templateRest ?: occurrence.exercise.defaultRestSeconds.coerceAtLeast(0))
        }
    }
    val recordsByExercise = remember(state.recordDimensions) {
        state.recordDimensions.entries.groupBy { it.key.exerciseOrder }
            .mapValues { (_, records) -> records.associate { it.key.setId to it.value } }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = session.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (state.isDeload) {
                        Text(
                            text = "Deload",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            closeKeyboard()
                            screenModel.setShowTimerSheet(true)
                        }
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Timer,
                            contentDescription = "Rest timer",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = { closeKeyboard(); screenModel.openFinishReview() },
                        enabled = !state.isBusy,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            // Set saves briefly disable Finish; keep its appearance stable.
                            disabledContainerColor = MaterialTheme.colorScheme.primary,
                            disabledContentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Finish", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            ActiveWorkoutSummary(
                session = session,
                weightUnit = state.weightUnit,
                collapsed = isSummaryCollapsed,
                onHeatmapClick = { showHeatmapDetails = true },
            )

            state.message?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    textAlign = TextAlign.Center,
                )
            }

            // Exercises list
            LazyColumn(
                state = exerciseListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 80.dp)
            ) {
                item(key = "top-spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(8.dp)) }

                itemsIndexed(
                    items = exercises,
                    key = { _, exercise -> exercise.sessionExerciseId },
                    contentType = { _, _ -> "exercise" },
                ) { index, exerciseInSession ->
                    val exerciseUi = remember(
                        exerciseInSession,
                        state.previousSets[exerciseInSession.order],
                        state.suggestedSets[exerciseInSession.order],
                        state.isDeload,
                        state.progressionSuggestions[exerciseInSession.order],
                        state.warmupDrafts[exerciseInSession.order],
                        state.previousNotes[exerciseInSession.exercise.id],
                        state.templateNotes[exerciseInSession.sessionExerciseId],
                    ) {
                        ExerciseInSessionUi(
                            exercise = exerciseInSession,
                            lastSessionSets = state.previousSets[exerciseInSession.order] ?: emptyList(),
                            suggestedSets = state.suggestedSets[exerciseInSession.order] ?: emptyList(),
                            isDeload = state.isDeload,
                            progressionSuggestion = state.progressionSuggestions[exerciseInSession.order],
                            warmupDrafts = state.warmupDrafts[exerciseInSession.order] ?: emptyList(),
                            lastSessionNotes = state.templateNotes[exerciseInSession.sessionExerciseId]
                                ?: state.previousNotes[exerciseInSession.exercise.id],
                            unitOverride = exerciseInSession.exercise.weightUnitOverride,
                        )
                    }
                    val supersetPosition = supersetPosition(supersetGroups, index)
                    val showSectionDivider = index < exercises.lastIndex &&
                        supersetPosition != SupersetPosition.FIRST &&
                        supersetPosition != SupersetPosition.MIDDLE
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SupersetFrame(supersetPosition, itemSpacing = 16.dp) {
                            Box(modifier = Modifier.padding(start = if (supersetPosition != null) 12.dp else 0.dp)) {
                                ExerciseSection(
                                    exerciseUi = exerciseUi,
                                    onInvalidCompletion = { message ->
                                        scope.launch {
                                            setFeedback.currentSnackbarData?.dismiss()
                                            setFeedback.showSnackbar(message)
                                        }
                                    },
                                    onLogSet = { _, _, _, _, _ -> },
                                    onLogSetAtOrder = { exerciseOrder, setOrder, reps, weightKg, setType, rpe, onResult ->
                                        screenModel.logSet(exerciseOrder, setOrder, reps, weightKg, setType, rpe, onResult)
                                    },
                                    onLogDurationAtOrder = { exerciseOrder, setOrder, durationSeconds, setType, onResult ->
                                        screenModel.logSet(
                                            exerciseOrder = exerciseOrder,
                                            setOrder = setOrder,
                                            reps = 1,
                                            weightKg = null,
                                            setType = setType,
                                            rpe = null,
                                            onResult = onResult,
                                            duration = durationSeconds.seconds,
                                        )
                                    },
                                    onEditLoggedSet = { exerciseOrder, setOrder, edited ->
                                        screenModel.editLoggedSet(exerciseOrder, setOrder, edited, debounce = false)
                                    },
                                    onEditLoggedSetDebounced = { exerciseOrder, setOrder, edited ->
                                        screenModel.editLoggedSet(exerciseOrder, setOrder, edited, debounce = true)
                                    },
                                    onRemoveLoggedSet = { exerciseOrder, setOrder, onResult ->
                                        screenModel.deleteSet(exerciseOrder, setOrder, onResult)
                                    },
                                    onUncheckLoggedSet = { exerciseOrder, setOrder, onResult ->
                                        screenModel.uncheckSet(exerciseOrder, setOrder, onResult)
                                    },
                                    onDiscardSetDraft = screenModel::discardSetDraft,
                                    retainedInputs = screenModel.retainedSetInputs(exerciseInSession.sessionExerciseId, exerciseInSession.exercise.id),
                                    onRetainInputs = screenModel::retainSetInputs,
                                    onSetsChanged = { order, inputs ->
                                        screenModel.retainSetInputs(order, inputs)
                                        screenModel.retainWarmupDrafts(order, inputs.mapNotNull { it.setOrder }.toSet())
                                    },
                                    onDeleteExercise = { removeOccurrenceId = exerciseInSession.sessionExerciseId },
                                    onSwapExercise = { exerciseOrder ->
                                        showSwapPickerForOrder = exerciseOrder
                                    },
                                    onAddExercise = {
                                        showAddPicker = true
                                    },
                                    onUpdateNotes = { notes ->
                                        screenModel.updateExerciseNotesById(exerciseInSession.sessionExerciseId, notes, debounce = true)
                                    },
                                    onFlushNotes = {
                                        screenModel.flushExerciseNotes(exerciseInSession.sessionExerciseId)
                                    },
                                    notesDraft = screenModel.notesDraftFor(exerciseInSession.sessionExerciseId),
                                    notesEditable = !state.isCompleting,
                                    onOpenRestTimer = {
                                        closeKeyboard()
                                        restEdit = RestEdit(exerciseInSession.sessionExerciseId)
                                    },
                                    restSeconds = restSecondsByOrder[exerciseInSession.order] ?: 0,
                                    onWeightUnitSelected = { unit ->
                                        screenModel.updateExerciseWeightUnit(exerciseInSession.exercise.id, unit)
                                    },
                                    onClearWeightUnitOverride = {
                                        screenModel.updateExerciseWeightUnit(exerciseInSession.exercise.id, null)
                                    },
                                    unitSystem = state.weightUnit,
                                    advancedTrackingMode = state.advancedTrackingMode,
                                    plateMathEnabled = state.plateMathEnabled,
                                    barWeightKg = state.defaultBarWeightKg,
                                    plateDenominations = state.defaultPlateDenominations,
                                    onExerciseClick = {
                                        onNavigateToExerciseStats(exerciseInSession.exercise.id)
                                    },
                                    onLongPress = onNavigateToExerciseReorder,
                                    onEditExerciseClick = { editingExercise = exerciseInSession.exercise },
                                    warmupPlan = state.warmupPlans[exerciseInSession.order],
                                    onOpenWarmupCalculator = if (state.warmupSetSuggestions) {
                                        { nextSetOrder ->
                                            warmupFirstSetOrder = nextSetOrder
                                            showWarmupForOrder = exerciseInSession.order
                                        }
                                    } else {
                                        null
                                    },
                                    onMoveUp = if (index > 0) {
                                        {
                                            screenModel.moveExerciseUp(exerciseInSession.order)
                                        }
                                    } else {
                                        null
                                    },
                                    onMoveDown = if (index < exercises.lastIndex) {
                                        {
                                            screenModel.moveExerciseDown(exerciseInSession.order)
                                        }
                                    } else {
                                        null
                                    },
                                    onSupersetWithNext = if (index < exercises.lastIndex &&
                                        supersetPosition != SupersetPosition.FIRST && supersetPosition != SupersetPosition.MIDDLE
                                    ) {
                                        { screenModel.supersetWithNext(exerciseInSession.sessionExerciseId) }
                                    } else {
                                        null
                                    },
                                    onRemoveFromSuperset = if (supersetPosition != null) {
                                        { screenModel.removeFromSuperset(exerciseInSession.sessionExerciseId) }
                                    } else {
                                        null
                                    },
                                    recordDimensions = recordsByExercise[exerciseInSession.order].orEmpty(),
                                    activeWorkoutPresentation = true,
                                    retainedStructure = screenModel.retainedSetStructure(exerciseInSession.sessionExerciseId),
                                    onStructureChanged = { screenModel.retainSetStructure(exerciseInSession.sessionExerciseId, it) },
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

                item(key = "add-exercise", contentType = "add-button") {
                    Button(
                        onClick = { showAddPicker = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text("+ Add exercise", style = MaterialTheme.typography.labelLarge)
                    }
                }

                item(key = "bottom-spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(16.dp)) }
            }

            // Docked below the list so it never covers exercise cards.
            ActiveWorkoutTimerDock(
                sessionId = session.sessionId,
                screenModel = screenModel,
            )

            if (showHeatmapDetails) {
                WorkoutMuscleDetailsSheet(
                    session = session,
                    onDismiss = { showHeatmapDetails = false },
                )
            }
        }

        SnackbarHost(setFeedback, Modifier.align(Alignment.BottomCenter).imePadding().padding(12.dp)) { data ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.inverseSurface) {
                Text(data.visuals.message, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }

        if (state.showTimerSheet) {
            TimerBottomSheet(
                initialMode = state.pickerMode,
                defaultSeconds = state.pickerDurationSeconds,
                onSelectionChanged = screenModel::rememberTimerSelection,
                onDismiss = {
                    closeKeyboard()
                    screenModel.setShowTimerSheet(false)
                },
                onTimerStarted = { mode, seconds ->
                    closeKeyboard()
                    screenModel.startTimerFromSheet(mode, seconds)
                }
            )
        }

        restEdit?.let { edit ->
            val id = edit.occurrenceId
            if (session.exercises.any { it.sessionExerciseId == id }) {
                key(edit) {
                    DisposableEffect(edit) { onDispose { edit.isOpen = false } }
                    fun saveRest(seconds: Int, onResult: (Boolean) -> Unit) {
                        screenModel.updateExerciseRest(
                            id,
                            seconds,
                            onSaved = {
                                if (edit.isOpen && restEdit === edit) {
                                    closeKeyboard()
                                    restEdit = null
                                }
                                onResult(true)
                            },
                            onFailure = { onResult(false) },
                        )
                    }
                    RestTimerBottomSheet(
                        initialSeconds = screenModel.exerciseRestSeconds(id),
                        onDismiss = { closeKeyboard(); restEdit = null },
                        onSave = ::saveRest,
                    )
                }
            }
        }

        if (state.warmupSetSuggestions) {
            showWarmupForOrder?.let { order ->
                val exercise = session.exercises.firstOrNull { it.order == order }
                val plan = state.warmupPlans[order]
                if (exercise != null && plan != null) {
                    WarmupCalculatorSheet(
                        plan = plan,
                        weightUnit = exercise.exercise.weightUnitOverride ?: state.weightUnit,
                        hasExistingWarmups = exercise.sets.any { it.setType == SetType.Warmup } ||
                            state.warmupDrafts[order].orEmpty().isNotEmpty(),
                        onDismiss = { showWarmupForOrder = null },
                        onApply = {
                            if (screenModel.applyWarmupSuggestions(order, warmupFirstSetOrder)) {
                                showWarmupForOrder = null
                                warmupFirstSetOrder = null
                            }
                        },
                    )
                }
            }
        }

        // Swap Picker
        if (showSwapPickerForOrder != null) {
            val order = showSwapPickerForOrder!!
            ExercisePickerSheet(
                replacing = true,
                exercises = state.availableExercises,
                onDismiss = { showSwapPickerForOrder = null },
                onExerciseSelected = { exerciseId ->
                    screenModel.swapExerciseInSession(order, exerciseId)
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
                        screenModel.addExerciseToSession(exercise)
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
                    screenModel.createExerciseForSession(exercise, createExerciseSwapOrder)
                    showCreateExercise = false
                    createExerciseSwapOrder = null
                },
            )
        }

        removeOccurrenceId?.let { id ->
            session.exercises.firstOrNull { it.sessionExerciseId == id }?.let { occurrence ->
                AlertDialog(
                    onDismissRequest = { removeOccurrenceId = null },
                    title = { Text("Remove exercise?") },
                    text = { Text(if (occurrence.sets.isNotEmpty())
                        "Remove ${occurrence.exercise.name} and its ${occurrence.sets.size} recorded sets? This cannot be undone."
                        else "Remove ${occurrence.exercise.name} from this workout?") },
                    confirmButton = { TextButton(enabled = !state.isBusy, onClick = {
                        closeKeyboard()
                        screenModel.removeExercise(id)
                        removeOccurrenceId = null
                    }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
                    dismissButton = { TextButton(onClick = { removeOccurrenceId = null }) { Text("Cancel") } },
                )
            }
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
}

@Composable
private fun EmptyWorkoutState(
    onStartFreestyle: () -> Unit,
    isBusy: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "No active workout",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onStartFreestyle,
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Start empty workout")
            }
        }
    }
}

// Keep 1 Hz timer ticks isolated in this scope so ActiveWorkoutContent never recomposes on ticks.
@Composable
private fun ActiveWorkoutTimerDock(
    sessionId: String,
    screenModel: ActiveWorkoutScreenModel,
) {
    val timerState by screenModel.timerState.collectAsState()
    val requestNotificationPermission = rememberWorkoutReminderPermissionRequester(
        screenModel::onRestTimerNotificationPermissionResult,
    )
    LaunchedEffect(sessionId, timerState.isTimerRunning, timerState.timerMode) {
        if (screenModel.consumeRestTimerNotificationPermissionRequest()) {
            requestNotificationPermission()
        }
    }
    if (timerState.isTimerRunning) {
        TimerBottomBar(
            mode = timerState.timerMode,
            remainingSeconds = timerState.restTimerSeconds,
            totalSeconds = timerState.restTimerTotalSeconds,
            isPaused = timerState.isTimerPaused,
            onAddTime = screenModel::addRestTimerTime,
            onPauseResume = {
                if (timerState.isTimerPaused) screenModel.resumeRestTimer() else screenModel.pauseRestTimer()
            },
            onSkip = screenModel::stopRestTimer,
        )
    }
}

// Keep clock reads in the summary scope so elapsed time does not invalidate the exercise list or heatmap.
@Composable
internal fun ActiveWorkoutSummary(
    session: WorkoutSession,
    weightUnit: WeightUnit,
    collapsed: Boolean,
    onHeatmapClick: () -> Unit,
) {
    val totalVolume = remember(session.exercises) {
        session.exercises.sumOf { exercise ->
            exercise.sets.sumOf { if (it.setType == SetType.Warmup) 0.0 else (it.weightKg ?: 0.0) * it.reps }
        }
    }
    val totalSets = remember(session.exercises) {
        session.exercises.sumOf { exercise -> exercise.sets.count { it.setType != SetType.Warmup } }
    }
    val volumeText = if (weightUnit == WeightUnit.KG) {
        "${totalVolume.toInt()} kg"
    } else {
        "${(totalVolume * 2.20462).toInt()} lb"
    }

    WorkoutSummaryBar(
        session = session,
        duration = "",
        volume = volumeText,
        totalSets = totalSets,
        collapsed = collapsed,
        onHeatmapClick = onHeatmapClick,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        durationContent = { durationModifier ->
            WorkoutDurationStat(
                startedAt = session.startedAt,
                endedAt = session.endedAt,
                collapsed = collapsed,
                modifier = durationModifier,
            )
        },
    )
}

@Composable
private fun WorkoutDurationStat(
    startedAt: Instant,
    endedAt: Instant?,
    collapsed: Boolean,
    modifier: Modifier = Modifier,
) {
    var elapsedMinutes by remember(startedAt, endedAt) {
        val elapsedMs = ((endedAt ?: Clock.System.now()).toEpochMilliseconds() - startedAt.toEpochMilliseconds())
            .coerceAtLeast(0L)
        mutableStateOf(elapsedMs / MILLIS_PER_MINUTE)
    }
    LaunchedEffect(startedAt, endedAt) {
        if (endedAt != null) return@LaunchedEffect
        val startMs = startedAt.toEpochMilliseconds()
        while (true) {
            val elapsedMs = (Clock.System.now().toEpochMilliseconds() - startMs).coerceAtLeast(0L)
            elapsedMinutes = elapsedMs / MILLIS_PER_MINUTE
            val delayMs = MILLIS_PER_MINUTE - (elapsedMs % MILLIS_PER_MINUTE)
            kotlinx.coroutines.delay(delayMs)
        }
    }
    val durationText = formatWorkoutDuration(elapsedMinutes * WORKOUT_SECONDS_PER_MINUTE)
    SummaryStatItem(
        label = "Duration",
        value = durationText,
        collapsed = collapsed,
        modifier = modifier,
    )
}
