package app.kinetic.workout.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ExerciseLoad
import app.kinetic.workout.domain.model.load
import app.kinetic.workout.domain.model.entryWeightKg
import app.kinetic.workout.domain.model.ProgressionDraft
import app.kinetic.workout.domain.model.ProgressionRecommendation
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.workout.AdvancedTrackingConversion
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.presentation.workout.deloadWeight
import app.kinetic.workout.presentation.workout.hasDeloadLoad
import app.kinetic.workout.presentation.exercise.formatExerciseDuration
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Delete
import com.composables.icons.materialsymbols.outlined.Edit
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_down
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_up
import com.composables.icons.materialsymbols.outlined.Swap_horiz
import com.composables.icons.materialsymbols.outlined.Timer
import com.composables.icons.materialsymbols.outlined.More_vert
import org.jetbrains.compose.resources.stringResource
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.exercise_notes_last
import kinetic.composeapp.generated.resources.exercise_notes_hint
import kinetic.composeapp.generated.resources.swap_exercise_cd
import kinetic.composeapp.generated.resources.rpe_column
import kinetic.composeapp.generated.resources.set_column
import kinetic.composeapp.generated.resources.previous_column
import kinetic.composeapp.generated.resources.reps_column
import kinetic.composeapp.generated.resources.rest_timer
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.seconds

@Immutable
@Serializable
data class SetInputState(
    val setOrder: Int? = null,
    val setType: SetType = SetType.Normal,
    val weight: String = "",
    val weightKg: Double? = null,
    val reps: String = "",
    val durationSeconds: String = "",
    val rpe: String = "",
    val completed: Boolean = false,
    // Keep the original component with saved unchecked inputs, including legacy null loads.
    val hasLoadSnapshot: Boolean = false,
    val performedWeightKg: Double? = null,
    val bodyweightKg: Double? = null,
    val durationTimer: SetDurationTimer = SetDurationTimer(),
)

internal val SetInputStateSaver = Saver<SnapshotStateList<SetInputState>, String>(
    save = { Json.encodeToString(it.toList()) },
    restore = { encoded ->
        mutableStateListOf<SetInputState>().apply { addAll(Json.decodeFromString<List<SetInputState>>(encoded)) }
    },
)

internal data class SetCompletion(
    val input: SetInputState,
    val reps: Int,
    val weightKg: Double,
    val rpe: Double?,
)

internal data class DurationSetCompletion(
    val input: SetInputState,
    val durationSeconds: Long,
)

private fun SetInputState.shouldAdoptDurationSuggestion(suggestion: RecordedSet?): Boolean =
    durationSeconds.isBlank() &&
        suggestion?.duration?.let { duration -> duration.isFinite() && duration > ZERO } == true

internal fun resolveSetCompletion(
    input: SetInputState,
    suggestion: RecordedSet?,
    effectiveUnit: WeightUnit,
    advancedTrackingMode: AdvancedTrackingMode,
    trackingValue: String = input.rpe,
    load: ExerciseLoad = ExerciseLoad.WEIGHT,
    onInvalid: (String) -> Unit = {},
): SetCompletion? {
    val reps = if (input.reps.isBlank()) suggestion?.reps else input.reps.toIntOrNull()
    if (reps == null || reps <= 0) {
        onInvalid("Enter reps")
        return null
    }
    val useSuggestedWeight = input.weight.isBlank()
    val weightKg = if (load == ExerciseLoad.BODYWEIGHT) 0.0 else if (useSuggestedWeight) {
        suggestion?.weightKg
    } else {
        input.weightKg ?: input.weight.toDoubleOrNull()?.displayWeightToKg(effectiveUnit)
    }
    if (weightKg == null || weightKg < 0.0 || !(weightKg * reps).isFinite()) {
        onInvalid("Enter weight")
        return null
    }

    val storedRpe = when (advancedTrackingMode) {
        AdvancedTrackingMode.RPE -> trackingValue.toDoubleOrNull()
        AdvancedTrackingMode.RIR -> trackingValue.toIntOrNull()?.let { AdvancedTrackingConversion.rirToRpe(it) }
        AdvancedTrackingMode.NONE -> null
    }
    return SetCompletion(
        input = input.copy(
            weight = if (useSuggestedWeight) weightKg.kgToDisplay(effectiveUnit) else input.weight,
            weightKg = weightKg,
            reps = reps.toString(),
            rpe = trackingValue,
            completed = true,
        ),
        reps = reps,
        weightKg = weightKg,
        rpe = storedRpe,
    )
}

internal fun resolveDurationSetCompletion(
    input: SetInputState,
    suggestion: RecordedSet?,
): DurationSetCompletion? {
    val useSuggestion = input.shouldAdoptDurationSuggestion(suggestion)
    val durationSeconds = if (useSuggestion) {
        suggestion?.duration?.inWholeSeconds
    } else {
        input.durationSeconds.toLongOrNull()
    } ?: return null
    if (durationSeconds <= 0L || !durationSeconds.seconds.isFinite()) return null
    return DurationSetCompletion(
        input = input.copy(
            durationSeconds = durationSeconds.toString(),
            weight = "",
            weightKg = null,
            reps = "1",
            rpe = "",
            completed = true,
        ),
        durationSeconds = durationSeconds,
    )
}

internal fun initialSetInputStates(
    exerciseUi: ExerciseInSessionUi,
    advancedTrackingMode: AdvancedTrackingMode,
    effectiveUnit: WeightUnit,
): List<SetInputState> {
    val exercise = exerciseUi.exercise
    val trackingType = exercise.exercise.trackingType
    val recordedSets = exercise.sets
    val plannedSetTargets = exercise.plannedSetTargets
    val warmupDraftInputs = exerciseUi.warmupDrafts
        .takeIf { trackingType == ExerciseTrackingType.WEIGHT_REPS }
        .orEmpty()
        .map { draft ->
        SetInputState(
            setOrder = draft.id,
            setType = SetType.Warmup,
            weight = draft.weightKg?.kgToDisplay(effectiveUnit) ?: "",
            weightKg = draft.weightKg,
            reps = draft.reps.toString(),
            completed = false,
        )
    }

    if (plannedSetTargets.isNotEmpty()) {
        val recordedSetsByOrder = recordedSets.associateBy { it.id }
        val plannedOrders = plannedSetTargets.mapTo(hashSetOf()) { it.order }
        return plannedSetTargets.map { target ->
            recordedSetsByOrder[target.order]?.toSetInputState(exercise.exercise, advancedTrackingMode, effectiveUnit)
                ?: SetInputState(
                    setOrder = target.order,
                    setType = target.setType,
                )
        } + recordedSets.filterNot { it.id in plannedOrders }.map {
            it.toSetInputState(exercise.exercise, advancedTrackingMode, effectiveUnit)
        } + warmupDraftInputs
    }

    return if (recordedSets.isEmpty()) {
        warmupDraftInputs.ifEmpty { listOf(SetInputState(setOrder = 1)) }
    } else {
        recordedSets.map { it.toSetInputState(exercise.exercise, advancedTrackingMode, effectiveUnit) } + warmupDraftInputs
    }
}

internal fun exerciseNotesGuidance(currentNotes: String, previousNotes: String?): String? =
    previousNotes?.takeIf { currentNotes.isEmpty() && it.isNotBlank() }

internal fun activeExerciseNotesGuidance(previousNotes: String?): String? =
    previousNotes?.takeIf { it.isNotBlank() }

internal fun activeExerciseNotesMaxLines(currentNotes: String, previousNotes: String?): Int =
    if (currentNotes.isEmpty() && previousNotes.isNullOrBlank()) 1 else 2

/** Reads the note text in its own scope so typing recomposes only this field, not the exercise card. */
@Composable
private fun ActiveExerciseNotesField(
    notesState: MutableState<String>,
    initialNotes: String,
    lastNotes: String?,
    editable: Boolean,
    onUpdateNotes: (String) -> Unit,
    onFlushNotes: (() -> Unit)?,
    onDone: () -> Unit,
) {
    // Text restored after process death has no pending save in the new screen model; queue one.
    LaunchedEffect(notesState) {
        if (editable && notesState.value != initialNotes) onUpdateNotes(notesState.value)
    }
    val notesText = notesState.value
    InlineExerciseNotesField(
        value = notesText,
        onValueChange = {
            notesState.value = it
            onUpdateNotes(it)
        },
        guidance = activeExerciseNotesGuidance(lastNotes),
        maxLines = activeExerciseNotesMaxLines(notesText, lastNotes),
        onDone = onDone,
        onFocusLost = onFlushNotes,
        readOnly = !editable,
        modifier = Modifier.testTag("exercise-notes"),
    )
}

@Composable
private fun InlineExerciseNotesField(
    value: String,
    onValueChange: (String) -> Unit,
    guidance: String?,
    maxLines: Int,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onFocusLost: (() -> Unit)? = null,
    readOnly: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val noteStyle = MaterialTheme.typography.bodySmall
    var isFocused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .onFocusChanged {
                if (isFocused && !it.isFocused) onFocusLost?.invoke()
                isFocused = it.isFocused
            }
            .then(modifier),
        readOnly = readOnly,
        singleLine = maxLines == 1,
        maxLines = maxLines,
        textStyle = noteStyle.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isFocused) colors.surfaceContainer else Color.Transparent)
                    .padding(
                        horizontal = if (isFocused) 10.dp else 0.dp,
                        vertical = if (isFocused) 8.dp else 4.dp,
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = guidance?.let { stringResource(Res.string.exercise_notes_last, it) }
                            ?: stringResource(Res.string.exercise_notes_hint),
                        style = noteStyle,
                        color = colors.onSurfaceVariant.copy(alpha = 0.65f),
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                innerTextField()
            }
        },
    )
}

internal fun nextSetInputState(inputs: List<SetInputState>, exercise: app.kinetic.workout.domain.model.ExerciseInSession): SetInputState {
    val existingOrders = inputs.mapNotNull { it.setOrder }.toSet()
    val missing = exercise.plannedSetTargets.sortedBy { it.order }.firstOrNull { it.order !in existingOrders }
    return if (missing != null) {
        SetInputState(setOrder = missing.order, setType = missing.setType)
    } else {
        SetInputState(setOrder = maxOf(existingOrders.maxOrNull() ?: 0, exercise.plannedSetTargets.maxOfOrNull { it.order } ?: 0) + 1)
    }
}

internal fun setEntrySuggestion(
    previous: RecordedSet?,
    exercise: app.kinetic.workout.domain.model.ExerciseInSession,
    setOrder: Int?,
): RecordedSet? {
    val target = exercise.plannedSetTargets.firstOrNull { it.order == setOrder }
    val suggestion = previous ?: target?.let {
        RecordedSet(id = it.order, setType = it.setType, reps = it.targetReps ?: 0, weightKg = null)
    } ?: return null
    return suggestion.copy(
        weightKg = previous?.entryWeightKg(exercise.exercise) ?: exercise.targetWeightKg,
        bodyweightKg = null,
    )
}

/** The row's input hint: its progression draft's load and reps when present, else [suggestion]. */
internal fun setEntryHint(suggestion: RecordedSet?, draft: ProgressionDraft?): RecordedSet? = when {
    draft == null -> suggestion
    suggestion == null -> RecordedSet(id = draft.order, setType = draft.setType, reps = draft.reps, weightKg = draft.weightKg)
    else -> suggestion.copy(reps = draft.reps, weightKg = draft.weightKg)
}

internal data class SetGuidance(
    val previous: RecordedSet?,
    val hint: RecordedSet?,
    val recommendWeight: Boolean,
    val recommendReps: Boolean,
)

/**
 * Row IDs identify writes, while guidance belongs to the visible slot, including after deletion.
 * Warm-up rows take warm-up slots and working rows take working slots, so removing a row never
 * moves warm-up guidance onto a working set (or the reverse).
 */
internal class ExerciseGuidance(
    private val ui: ExerciseInSessionUi,
    private val unit: WeightUnit,
    private val rowTypes: List<SetType>,
) {
    private val previous = RecordedSetLookup(ui.lastSessionSets)
    private val routine = RecordedSetLookup(ui.suggestedSets)
    private val drafts = ui.progressionSuggestion?.drafts.orEmpty().associateBy { it.order }
    private val slots: List<Int> = run {
        // Free workouts have no planned targets; last time's sets define the slots instead.
        val planned = ui.exercise.plannedSetTargets.map { it.order to it.setType }
            .ifEmpty { ui.lastSessionSets.filter { it.id > 0 }.map { it.id to it.setType } }
            .sortedBy { it.first }
        val warmups = planned.filter { it.second == SetType.Warmup }.map { it.first }
        val working = planned.filter { it.second != SetType.Warmup }.map { it.first }
        var warmupIndex = 0
        var workingIndex = 0
        var nextExtra = (planned.maxOfOrNull { it.first } ?: 0) + 1
        rowTypes.map { type ->
            val slot = if (type == SetType.Warmup) warmups.getOrNull(warmupIndex++) else working.getOrNull(workingIndex++)
            slot ?: nextExtra++
        }
    }
    private val rows: List<SetGuidance> = buildList {
        rowTypes.forEachIndexed { index, type ->
            val earlierWorkingWeight = withIndex()
                .lastOrNull { (i, row) -> rowTypes[i] != SetType.Warmup && row.hint?.weightKg != null }
                ?.value?.hint?.weightKg
            add(guidance(index, type, earlierWorkingWeight))
        }
    }

    fun draft(index: Int): ProgressionDraft? = drafts[slots.getOrNull(index)]?.takeIf {
        rowTypes.getOrNull(index) != SetType.Warmup &&
            ui.exercise.exercise.trackingType == ExerciseTrackingType.WEIGHT_REPS &&
            ui.exercise.exercise.load != ExerciseLoad.BODYWEIGHT
    }

    fun row(index: Int): SetGuidance? = rows.getOrNull(index)

    private fun guidance(index: Int, type: SetType, earlierWorkingWeight: Double?): SetGuidance {
        val order = slots[index]
        val warmup = type == SetType.Warmup
        val last = previous.matchingSet(order, index)?.takeIf { (it.setType == SetType.Warmup) == warmup }
        val history = routine.matchingSet(order, index)?.takeIf { (it.setType == SetType.Warmup) == warmup } ?: last
        val base = setEntrySuggestion(history, ui.exercise, order)
        val draft = draft(index)
        val ownLoad = base?.weightKg
        val reduced = when {
            !ui.isDeload || draft != null || warmup || !ui.exercise.hasDeloadLoad -> null
            ownLoad != null -> ui.exercise.deloadWeight(ownLoad, unit)
            // A row without its own load follows the (already reduced) row above, so an added set is never heavier.
            earlierWorkingWeight != null -> earlierWorkingWeight
            else -> ui.exercise.deloadWeight(
                ui.suggestedSets.filter { it.setType != SetType.Warmup }.mapNotNull { it.weightKg }.minOrNull(),
                unit,
            )
        }
        val hint = if (reduced != null) {
            base?.copy(weightKg = reduced) ?: RecordedSet(id = order, setType = type, reps = 0, weightKg = reduced)
        } else setEntryHint(base, draft)
        return SetGuidance(last, hint, draft != null || reduced != null, draft != null)
    }
}

/** Apply fills only blank weight and reps, so a recommendation never overwrites a manual entry. */
internal fun SetInputState.withProgressionDraft(draft: ProgressionDraft, unit: WeightUnit): SetInputState =
    if (completed) this else copy(
        weight = weight.ifBlank { draft.weightKg.kgToDisplay(unit) },
        weightKg = if (weight.isBlank()) draft.weightKg else weightKg,
        reps = reps.ifBlank { draft.reps.toString() },
    )

/** Copies last time's values into this row's inputs, keeping its order, type and completion. */
internal fun SetInputState.withPreviousValues(
    previous: RecordedSet,
    exercise: app.kinetic.workout.domain.model.Exercise,
    advancedTrackingMode: AdvancedTrackingMode,
    effectiveUnit: WeightUnit,
): SetInputState {
    val copied = previous.toSetInputState(exercise, advancedTrackingMode, effectiveUnit)
    return copy(
        weight = copied.weight,
        weightKg = copied.weightKg,
        reps = copied.reps,
        durationSeconds = copied.durationSeconds,
        rpe = copied.rpe.ifEmpty { rpe },
    )
}

private fun RecordedSet.toSetInputState(
    exercise: app.kinetic.workout.domain.model.Exercise,
    advancedTrackingMode: AdvancedTrackingMode,
    effectiveUnit: WeightUnit,
): SetInputState {
    val trackingType = exercise.trackingType
    val trackingValue = when (advancedTrackingMode) {
        AdvancedTrackingMode.RPE -> rpe?.let(::formatRpe) ?: ""
        AdvancedTrackingMode.RIR -> rpe?.let { AdvancedTrackingConversion.rpeToRir(it).toString() } ?: ""
        AdvancedTrackingMode.NONE -> ""
    }
    return SetInputState(
        setOrder = id.takeIf { it > 0 },
        setType = setType,
        weight = entryWeightKg(exercise)?.kgToDisplay(effectiveUnit).takeIf { trackingType == ExerciseTrackingType.WEIGHT_REPS } ?: "",
        weightKg = entryWeightKg(exercise).takeIf { trackingType == ExerciseTrackingType.WEIGHT_REPS },
        reps = reps.toString().takeIf { trackingType == ExerciseTrackingType.WEIGHT_REPS } ?: "",
        durationSeconds = duration?.inWholeSeconds?.takeIf { it > 0L }?.toString() ?: "",
        rpe = trackingValue.takeIf { trackingType == ExerciseTrackingType.WEIGHT_REPS } ?: "",
        completed = true,
        hasLoadSnapshot = exercise.load != ExerciseLoad.WEIGHT,
        performedWeightKg = weightKg.takeIf { exercise.load != ExerciseLoad.WEIGHT },
        bodyweightKg = bodyweightKg.takeIf { exercise.load != ExerciseLoad.WEIGHT },
    )
}

@Composable
fun ExerciseSection(
    exerciseUi: ExerciseInSessionUi,
    onLogSet: (exerciseOrder: Int, reps: Int, weightKg: Double?, setType: SetType, rpe: Double?) -> Unit,
    onSwapExercise: (exerciseOrder: Int) -> Unit,
    onAddExercise: () -> Unit,
    onUpdateNotes: (String) -> Unit,
    onWeightUnitSelected: ((WeightUnit) -> Unit)? = null,
    onClearWeightUnitOverride: (() -> Unit)? = null,
    unitSystem: WeightUnit,
    unitOverride: WeightUnit? = null,
    advancedTrackingMode: AdvancedTrackingMode = AdvancedTrackingMode.NONE,
    plateMathEnabled: Boolean = false,
    barWeightKg: Double = 20.0,
    plateDenominations: List<Double> = emptyList(),
    onExerciseClick: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onEditExerciseClick: (() -> Unit)? = null,
    onSetsChanged: (exerciseOrder: Int, sets: List<SetInputState>) -> Unit = { _, _ -> },
    onRemoveLoggedSet: ((exerciseOrder: Int, setOrder: Int, onResult: (Boolean) -> Unit) -> Unit)? = null,
    onUncheckLoggedSet: ((exerciseOrder: Int, setOrder: Int, onResult: (Boolean) -> Unit) -> Unit)? = null,
    onDiscardSetDraft: ((exerciseOrder: Int, setOrder: Int) -> Unit)? = null,
    retainedInputs: List<SetInputState>? = null,
    onRetainInputs: ((exerciseOrder: Int, inputs: List<SetInputState>) -> Unit)? = null,
    onLogSetAtOrder: ((
        exerciseOrder: Int,
        setOrder: Int,
        reps: Int,
        weightKg: Double?,
        setType: SetType,
        rpe: Double?,
        onResult: (Boolean) -> Unit,
    ) -> Unit)? = null,
    onDeleteExercise: ((exerciseOrder: Int) -> Unit)? = null,
    warmupPlan: app.kinetic.workout.domain.stats.WarmupPlan? = null,
    onOpenWarmupCalculator: ((nextSetOrder: Int) -> Unit)? = null,
    onApplyProgressionSuggestion: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onSupersetWithNext: (() -> Unit)? = null,
    onRemoveFromSuperset: (() -> Unit)? = null,
    recordDimensions: Map<Int, Set<PersonalRecordDimension>> = emptyMap(),
    activeWorkoutPresentation: Boolean = false,
    onInvalidCompletion: (String) -> Unit = {},
    retainedStructure: List<app.kinetic.workout.presentation.workout.WorkoutSetStructure>? = null,
    onStructureChanged: ((List<app.kinetic.workout.presentation.workout.WorkoutSetStructure>) -> Unit)? = null,
    notesDraft: String? = null,
    notesEditable: Boolean = true,
    onOpenRestTimer: (() -> Unit)? = null,
    restSeconds: Int? = null,
    modifier: Modifier = Modifier,
    onLogDurationAtOrder: ((
        exerciseOrder: Int,
        setOrder: Int,
        durationSeconds: Long,
        setType: SetType,
        onResult: (Boolean) -> Unit,
    ) -> Unit)? = null,
    onEditLoggedSet: ((exerciseOrder: Int, setOrder: Int, set: RecordedSet?) -> Unit)? = null,
    onEditLoggedSetDebounced: ((exerciseOrder: Int, setOrder: Int, set: RecordedSet?) -> Unit)? = null,
    onFlushNotes: (() -> Unit)? = null,
) {
    val exercise = exerciseUi.exercise
    val trackingType = exercise.exercise.trackingType
    val showWeight = exercise.exercise.load != ExerciseLoad.BODYWEIGHT
    val exerciseUnitOverride = unitOverride ?: exerciseUi.unitOverride ?: exercise.exercise.weightUnitOverride
    val effectiveUnit = exerciseUnitOverride ?: unitSystem
    val setInputs = rememberSaveable(
        exercise.sessionExerciseId,
        exercise.exercise.id,
        advancedTrackingMode,
        trackingType,
        saver = SetInputStateSaver,
    ) {
        mutableStateListOf<SetInputState>()
    }
    var inputUnit by rememberSaveable(exercise.sessionExerciseId, exercise.exercise.id) { mutableStateOf(effectiveUnit) }
    var removedOrders by rememberSaveable(exercise.sessionExerciseId, exercise.exercise.id) {
        mutableStateOf(if (retainedStructure == null) emptyList<Int>() else
            (exercise.plannedSetTargets.map { it.order } + exercise.sets.map { it.id })
                .filter { order -> retainedStructure.none { it.order == order } })
    }

    val initialNotes = notesDraft ?: exercise.notes ?: ""
    val notesState = rememberSaveable(exercise.sessionExerciseId, exercise.exercise.id) { mutableStateOf(initialNotes) }
    var notesText by notesState
    var notesSaved by rememberSaveable(exercise.sessionExerciseId, exercise.exercise.id) { mutableStateOf(initialNotes) }
    var activeGuidance by remember(exercise.sessionExerciseId, exercise.exercise.id) {
        mutableStateOf<GuidanceType?>(null)
    }
    var focusedWeightKey by remember(exercise.sessionExerciseId, exercise.exercise.id) { mutableStateOf<Any?>(null) }

    fun notifyRetained(structureChanged: Boolean) {
        val snapshot = setInputs.toList()
        onRetainInputs?.invoke(exercise.order, snapshot)
        if (structureChanged) {
            onStructureChanged?.invoke(
                snapshot.mapNotNull { input ->
                    input.setOrder?.let { app.kinetic.workout.presentation.workout.WorkoutSetStructure(it, input.setType) }
                },
            )
        }
    }

    if (setInputs.isEmpty()) {
        val initial = initialSetInputStates(exerciseUi, advancedTrackingMode, effectiveUnit)
        setInputs.addAll(retainedInputs?.takeIf { it.isNotEmpty() }?.map { input ->
            input.copy(weight = input.weightKg?.kgToDisplay(effectiveUnit) ?: input.weight)
        } ?: retainedStructure?.map { row ->
            initial.firstOrNull { it.setOrder == row.order }?.copy(setType = row.type)
                ?: SetInputState(setOrder = row.order, setType = row.type)
        } ?: initial)
    }
    val rowTypes = setInputs.map { it.setType }
    val guidance = remember(exerciseUi, effectiveUnit, rowTypes) { ExerciseGuidance(exerciseUi, effectiveUnit, rowTypes) }

    LaunchedEffect(exercise.sessionExerciseId, exercise.exercise.id, advancedTrackingMode, trackingType) {
        notifyRetained(structureChanged = true)
    }

    LaunchedEffect(exercise.sets, exerciseUi.warmupDrafts) {
        var inputsMutated = false
        var structureMutated = false
        setInputs.forEachIndexed { index, input ->
            exercise.sets.firstOrNull {
                exercise.exercise.load != ExerciseLoad.WEIGHT && input.completed && it.id == input.setOrder
            }?.let { logged ->
                val updated = input.copy(
                    hasLoadSnapshot = true,
                    performedWeightKg = logged.weightKg,
                    bodyweightKg = logged.bodyweightKg,
                )
                if (updated != input) {
                    setInputs[index] = updated
                    inputsMutated = true
                }
            }
        }
        val knownOrders = setInputs.mapNotNull { it.setOrder }.toSet() + removedOrders
        exercise.sets
            .filter { it.id > 0 && it.id !in knownOrders }
            .forEach {
                setInputs.add(it.toSetInputState(exercise.exercise, advancedTrackingMode, effectiveUnit))
                inputsMutated = true
                structureMutated = true
            }
        if (trackingType == ExerciseTrackingType.WEIGHT_REPS) {
            val ordersAfterLogged = setInputs.mapNotNull { it.setOrder }.toSet() + removedOrders
            exerciseUi.warmupDrafts
                .filter { it.id > 0 && it.id !in ordersAfterLogged }
                .forEach { draft ->
                    setInputs.add(
                        SetInputState(
                            setOrder = draft.id,
                            setType = SetType.Warmup,
                            weight = draft.weightKg?.kgToDisplay(effectiveUnit) ?: "",
                            weightKg = draft.weightKg,
                            reps = draft.reps.toString(),
                            completed = false,
                        ),
                    )
                    inputsMutated = true
                    structureMutated = true
                }
        }
        if (inputsMutated) notifyRetained(structureChanged = structureMutated)
    }

    LaunchedEffect(effectiveUnit) {
        if (effectiveUnit != inputUnit) {
            val previousUnit = inputUnit
            setInputs.forEachIndexed { index, input ->
                val weightKg = input.weightKg
                    ?: input.weight.toDoubleOrNull()?.displayWeightToKg(previousUnit)
                setInputs[index] = input.copy(
                    weight = weightKg?.kgToDisplay(effectiveUnit) ?: input.weight,
                    weightKg = weightKg,
                )
            }
            inputUnit = effectiveUnit
            notifyRetained(structureChanged = false)
        }
    }

    fun updateSetAt(index: Int, value: SetInputState, structureChanged: Boolean = false) {
        setInputs.update(index, value, exercise.order, onSetsChanged)
        notifyRetained(structureChanged = structureChanged)
    }

    fun uncheckSetLocally(setOrder: Int) {
        val currentIndex = setInputs.indexOfFirst { it.setOrder == setOrder }
        if (currentIndex >= 0) {
            updateSetAt(currentIndex, setInputs[currentIndex].copy(completed = false))
        }
    }

    fun removeSetLocally(setOrder: Int) {
        onDiscardSetDraft?.invoke(exercise.order, setOrder)
        removedOrders = (removedOrders + setOrder).distinct()
        val currentIndex = setInputs.indexOfFirst { it.setOrder == setOrder }
        if (currentIndex >= 0) setInputs.removeAt(currentIndex)
        if (setInputs.isEmpty()) {
            setInputs.add(SetInputState(setOrder = setOrder, setType = exercise.plannedSetTargets.firstOrNull { it.order == setOrder }?.setType ?: SetType.Normal))
        }
        onSetsChanged(exercise.order, setInputs.toList())
        notifyRetained(structureChanged = true)
    }

    fun saveNotes() {
        if (activeWorkoutPresentation) {
            onFlushNotes?.invoke() ?: onUpdateNotes(notesText)
            return
        }
        if (notesText != notesSaved) {
            onUpdateNotes(notesText)
            notesSaved = notesText
        }
    }

    fun applyProgressionSuggestion() {
        if (trackingType == ExerciseTrackingType.DURATION) return
        setInputs.forEachIndexed { index, current ->
            val draft = guidance.draft(index) ?: return@forEachIndexed
            setInputs[index] = current.withProgressionDraft(draft, effectiveUnit)
        }
        onSetsChanged(exercise.order, setInputs.toList())
        notifyRetained(structureChanged = true)
        onApplyProgressionSuggestion?.invoke()
    }

    val exerciseName: @Composable () -> Unit = {
        val nameModifier = when {
            onExerciseClick != null && onLongPress != null -> Modifier.combinedClickable(
                role = Role.Button,
                onClickLabel = "View exercise statistics",
                onClick = onExerciseClick,
                onLongClickLabel = "Reorder exercise",
                onLongClick = onLongPress,
            )
            onExerciseClick != null -> Modifier.clickable(
                role = Role.Button,
                onClickLabel = "View exercise statistics",
                onClick = onExerciseClick,
            )
            else -> Modifier
        }
        Box(modifier = nameModifier.fillMaxWidth().heightIn(min = 48.dp).testTag("exercise-name"), contentAlignment = Alignment.CenterStart) {
            Text(
                text = exercise.exercise.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (activeWorkoutPresentation) Int.MAX_VALUE else 2,
                overflow = if (activeWorkoutPresentation) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().testTag("exercise-name-text"),
            )
        }
    }

    val historicExerciseActions: @Composable () -> Unit = {
        if (onMoveUp != null || onMoveDown != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(if (activeWorkoutPresentation) 0.dp else 2.dp),
            ) {
                if (onMoveUp != null) {
                    IconButton(
                        onClick = onMoveUp,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Keyboard_arrow_up,
                            contentDescription = "Move up",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (onMoveDown != null) {
                    IconButton(
                        onClick = onMoveDown,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Keyboard_arrow_down,
                            contentDescription = "Move down",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        if (onEditExerciseClick != null) {
            IconButton(onClick = onEditExerciseClick) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Edit,
                    contentDescription = "Edit exercise",
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        IconButton(onClick = { onSwapExercise(exercise.order) }) {
            Icon(
                imageVector = MaterialSymbols.Outlined.Swap_horiz,
                contentDescription = stringResource(Res.string.swap_exercise_cd),
                modifier = Modifier.size(24.dp),
            )
        }
        if (onDeleteExercise != null) {
            IconButton(onClick = { onDeleteExercise(exercise.order) }) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Delete,
                    contentDescription = "Delete exercise",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }

    val activeExerciseActions: @Composable () -> Unit = {
        var expanded by remember { mutableStateOf(false) }
        val showWarmupMenuItem = trackingType == ExerciseTrackingType.WEIGHT_REPS &&
            warmupPlan != null &&
            onOpenWarmupCalculator != null &&
            exercise.sets.isEmpty() &&
            exerciseUi.warmupDrafts.isEmpty()
        Box(modifier = Modifier.testTag("exercise-action-dock")) {
            IconButton(onClick = { expanded = true }, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.More_vert,
                    contentDescription = "Exercise actions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                if (showWarmupMenuItem) {
                    DropdownMenuItem(
                        text = { Text("Warm-up sets") },
                        onClick = {
                            expanded = false
                            onOpenWarmupCalculator((setInputs.maxOfOrNull { it.setOrder ?: 0 } ?: 0) + 1)
                        },
                    )
                }
                onEditExerciseClick?.let { edit ->
                    DropdownMenuItem(text = { Text("Edit exercise") }, onClick = { expanded = false; edit() })
                }
                DropdownMenuItem(text = { Text("Replace exercise") }, onClick = { expanded = false; onSwapExercise(exercise.order) })
                onSupersetWithNext?.let { join ->
                    DropdownMenuItem(text = { Text("Superset with next") }, onClick = { expanded = false; join() })
                }
                onRemoveFromSuperset?.let { leave ->
                    DropdownMenuItem(text = { Text("Remove from superset") }, onClick = { expanded = false; leave() })
                }
                DropdownMenuItem(
                    text = { Text("Move up") },
                    enabled = onMoveUp != null,
                    onClick = { expanded = false; onMoveUp?.invoke() },
                )
                DropdownMenuItem(
                    text = { Text("Move down") },
                    enabled = onMoveDown != null,
                    onClick = { expanded = false; onMoveDown?.invoke() },
                )
                onDeleteExercise?.let { remove ->
                    DropdownMenuItem(text = { Text("Remove exercise", color = MaterialTheme.colorScheme.error) },
                        onClick = { expanded = false; remove(exercise.order) })
                }
            }
        }
    }

    val restAction: @Composable () -> Unit = {
        if (onOpenRestTimer != null) {
            val duration = (restSeconds ?: 0).toLong()
            val description = stringResource(Res.string.rest_timer, formatExerciseDuration(duration))
            Box(
                modifier = Modifier
                    .widthIn(min = 48.dp)
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription = description
                        role = Role.Button
                    }
                    .clickable(role = Role.Button, onClick = onOpenRestTimer),
                contentAlignment = Alignment.Center,
            ) {
                if (duration > 0L) {
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = formatRestPillDuration(duration),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Timer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().testTag("exercise-actions").padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) { exerciseName() }
            restAction()
            if (activeWorkoutPresentation) activeExerciseActions() else historicExerciseActions()
        }

        if (activeWorkoutPresentation) {
            ActiveExerciseNotesField(
                notesState = notesState,
                initialNotes = initialNotes,
                lastNotes = exerciseUi.lastSessionNotes,
                editable = notesEditable,
                onUpdateNotes = onUpdateNotes,
                onFlushNotes = onFlushNotes,
                onDone = { saveNotes() },
            )
        } else {
            InlineExerciseNotesField(
                value = notesText,
                onValueChange = { notesText = it },
                guidance = exerciseNotesGuidance(notesText, exerciseUi.lastSessionNotes),
                maxLines = 2,
                onDone = { saveNotes() },
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (trackingType == ExerciseTrackingType.WEIGHT_REPS && showWeight) {
            exerciseUi.progressionSuggestion?.let { recommendation ->
                ProgressionSuggestionCard(
                    recommendation = recommendation,
                    onApply = ::applyProgressionSuggestion,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                )
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stacked = useStackedSetLayout(maxWidth.value, LocalDensity.current.fontScale, advancedTrackingMode != AdvancedTrackingMode.NONE)
            Column(modifier = Modifier.fillMaxWidth()) {
        if (stacked) {
            FlowRow(modifier = Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { activeGuidance = GuidanceType.SET_TYPE }) { Text("Set types") }
                if (trackingType == ExerciseTrackingType.WEIGHT_REPS) {
                    var showUnit by remember { mutableStateOf(false) }
                    if (showWeight) TextButton(onClick = { showUnit = true }, enabled = onWeightUnitSelected != null,
                        modifier = Modifier.semantics {
                            contentDescription = "Weight unit, ${weightUnitLabelShort(effectiveUnit).uppercase()}. Select unit"
                        }) { Text(weightUnitLabelShort(effectiveUnit)) }
                    if (showUnit) WeightUnitBottomSheet(currentUnit = effectiveUnit, allowGlobal = onClearWeightUnitOverride != null,
                        usesGlobal = exerciseUnitOverride == null, onSelect = { onWeightUnitSelected?.invoke(it); showUnit = false },
                        onClearOverride = { onClearWeightUnitOverride?.invoke(); showUnit = false }, onDismiss = { showUnit = false })
                    if (advancedTrackingMode != AdvancedTrackingMode.NONE) TextButton(onClick = {
                        activeGuidance = if (advancedTrackingMode == AdvancedTrackingMode.RPE) GuidanceType.RPE else GuidanceType.RIR
                    }) { Text("${advancedTrackingMode.name} help") }
                }
            }
        } else {
            SetTableHeader(
                trackingType = trackingType,
                showWeight = showWeight,
                addedWeight = exercise.exercise.load == ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT,
                unitSystem = effectiveUnit,
                usesGlobalWeightUnit = exerciseUnitOverride == null,
                advancedTrackingMode = advancedTrackingMode,
                onWeightUnitSelected = onWeightUnitSelected,
                onClearWeightUnitOverride = onClearWeightUnitOverride,
                onShowTrackingGuidance = {
                    activeGuidance = when (advancedTrackingMode) {
                        AdvancedTrackingMode.RPE -> GuidanceType.RPE
                        AdvancedTrackingMode.RIR -> GuidanceType.RIR
                        AdvancedTrackingMode.NONE -> null
                    }
                },
                onShowSetGuidance = { activeGuidance = GuidanceType.SET_TYPE },
            )
        }

        var normalSetCount = 0
        var draftKeyCounter = 0
        setInputs.forEachIndexed { rowIndex, rowInput ->
            val rowGuidance = guidance.row(rowIndex)
            val ghosted = rowGuidance?.previous
            val suggested = rowGuidance?.hint
            if (rowInput.setType == SetType.Normal) normalSetCount++
            val normalSetNumber = normalSetCount.coerceAtLeast(1).toString()
            val displayLabel = when (rowInput.setType) {
                SetType.Normal -> normalSetNumber
                SetType.Warmup -> "W"
                SetType.Drop -> "D"
                SetType.Failure -> "F"
                SetType.PR -> "PR"
            }

            val ghostedTrackingValue = when (advancedTrackingMode) {
                AdvancedTrackingMode.RPE -> ghosted?.rpe?.let(::formatRpe)
                AdvancedTrackingMode.RIR -> ghosted?.rpe?.let { AdvancedTrackingConversion.rpeToRir(it).toString() }
                AdvancedTrackingMode.NONE -> null
            }
            val ghostedWeight = ghosted?.entryWeightKg(exercise.exercise)?.kgToDisplay(effectiveUnit)
            val ghostedReps = ghosted?.reps?.toString()
            val placeholderWeight = suggested?.weightKg?.kgToDisplay(effectiveUnit)
            val placeholderReps = suggested?.reps?.takeIf { it > 0 }?.toString()

            val recordKey = rowInput.setOrder ?: rowIndex + 1
            val achievedDimensions = recordDimensions[recordKey].orEmpty()
            val isPersonalRecord = trackingType == ExerciseTrackingType.WEIGHT_REPS && achievedDimensions.isNotEmpty()

            val rowKey: Any = rowInput.setOrder ?: "draft-${draftKeyCounter++}"
            fun currentInputIndex(): Int = if (rowKey is Int) {
                setInputs.indexOfFirst { it.setOrder == rowKey }
            } else {
                setInputs.indices.firstOrNull { setInputs.setInputRowKey(it) == rowKey } ?: -1
            }
            fun saveLoggedEdit(previous: SetInputState, input: SetInputState, debounce: Boolean = false) {
                val saveEdit = (if (debounce) onEditLoggedSetDebounced else null) ?: onEditLoggedSet ?: return
                val setOrder = input.setOrder ?: return
                if (!previous.completed || !input.completed || input.copy(durationTimer = previous.durationTimer) == previous) return
                val set = if (trackingType == ExerciseTrackingType.DURATION) {
                    resolveDurationSetCompletion(input, suggestion = null)?.let {
                        RecordedSet(id = setOrder, setType = input.setType, reps = 1, weightKg = null, duration = it.durationSeconds.seconds)
                    }
                } else {
                    resolveSetCompletion(input, null, effectiveUnit, advancedTrackingMode, load = exercise.exercise.load)?.let {
                        RecordedSet(id = setOrder, setType = input.setType, reps = it.reps, weightKg = it.weightKg, rpe = it.rpe)
                    }
                }
                saveEdit(exercise.order, setOrder, set)
            }
            fun updateInput(
                structureChanged: Boolean = false,
                debounceEdit: Boolean = false,
                transform: (SetInputState) -> SetInputState,
            ) {
                val currentIndex = currentInputIndex()
                val current = setInputs.getOrNull(currentIndex) ?: return
                val updated = transform(current)
                updateSetAt(currentIndex, updated, structureChanged = structureChanged)
                saveLoggedEdit(current, updated, debounce = debounceEdit)
            }
            key(rowKey) {
                // Keep callback creation in the same composition path as history and completion change.
                val copyPrevious = {
                    if (ghosted != null) {
                        updateInput { it.withPreviousValues(ghosted, exercise.exercise, advancedTrackingMode, effectiveUnit) }
                    }
                }
                SetRow(
                    modifier = Modifier.testTag("exercise-set-$rowKey"),
                    stacked = stacked,
                    trackingType = trackingType,
                    showWeight = showWeight,
                    weightLabel = if (exercise.exercise.load == ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT) "Added weight" else "Weight",
                    setType = rowInput.setType,
                    weight = rowInput.weight,
                    reps = rowInput.reps,
                    durationSeconds = rowInput.durationSeconds,
                    showDurationTimer = activeWorkoutPresentation,
                    durationTimer = rowInput.durationTimer,
                    onDurationTimerChange = { timer, seconds ->
                        updateInput { it.copy(durationTimer = timer, durationSeconds = seconds) }
                    },
                    trackingValue = rowInput.rpe,
                    completed = rowInput.completed,
                    ghostedWeight = ghostedWeight,
                    ghostedReps = ghostedReps,
                    ghostedDurationSeconds = ghosted?.duration?.inWholeSeconds?.takeIf { it > 0L }?.toString(),
                    ghostedTrackingValue = ghostedTrackingValue,
                    onPreviousClick = if (ghosted != null && !rowInput.completed) copyPrevious else null,
                    placeholderWeight = placeholderWeight,
                    placeholderReps = placeholderReps,
                    placeholderWeightSuggested = rowGuidance?.recommendWeight == true,
                    placeholderRepsSuggested = rowGuidance?.recommendReps == true,
                    placeholderDurationSeconds = suggested?.duration?.inWholeSeconds?.takeIf { it > 0L }?.toString(),
                    displayLabel = displayLabel,
                    regularSetLabel = normalSetNumber,
                    advancedTrackingMode = advancedTrackingMode,
                    isPersonalRecord = isPersonalRecord,
                    recordDimensions = achievedDimensions,
                    onWeightChange = {
                        updateInput(debounceEdit = true) { current ->
                            current.copy(
                                weight = it,
                                weightKg = it.toDoubleOrNull()?.displayWeightToKg(effectiveUnit),
                            )
                        }
                    },
                    onWeightFocusChange = { focused ->
                        focusedWeightKey = if (focused) {
                            rowKey
                        } else {
                            focusedWeightKey.takeUnless { it == rowKey }
                        }
                    },
                    onRepsChange = { value -> updateInput(debounceEdit = true) { it.copy(reps = value) } },
                    onDurationChange = {
                        val value = it
                        updateInput(debounceEdit = true) { current -> current.copy(durationSeconds = value) }
                    },
                    onTrackingValueChange = trackingChange@{ value ->
                        val index = currentInputIndex()
                        val inputState = setInputs.getOrNull(index) ?: return@trackingChange
                        val isValid = when (advancedTrackingMode) {
                            AdvancedTrackingMode.RPE -> value.isBlank() || value.toDoubleOrNull() != null
                            AdvancedTrackingMode.RIR -> value.isBlank() || value.toIntOrNull() != null
                            AdvancedTrackingMode.NONE -> true
                        }
                        if (isValid) {
                            val shouldTryAutoComplete = when (advancedTrackingMode) {
                                AdvancedTrackingMode.RPE -> value.isNotBlank() && value.toDoubleOrNull() != null && !inputState.completed
                                AdvancedTrackingMode.RIR -> value.isNotBlank() && value.toIntOrNull() != null && !inputState.completed
                                AdvancedTrackingMode.NONE -> false
                            }
                            val completion = if (shouldTryAutoComplete) {
                                resolveSetCompletion(
                                    input = inputState,
                                    suggestion = suggested,
                                    effectiveUnit = effectiveUnit,
                                    advancedTrackingMode = advancedTrackingMode,
                                    trackingValue = value,
                                    load = exercise.exercise.load,
                                )
                            } else {
                                null
                            }
                            val newState = completion?.input ?: inputState.copy(rpe = value)
                            updateSetAt(index, newState)
                            saveLoggedEdit(inputState, newState)
                            if (completion != null) {
                                val setOrder = inputState.setOrder ?: index + 1
                                if (onLogSetAtOrder != null) {
                                    onLogSetAtOrder(
                                        exercise.order,
                                        setOrder,
                                        completion.reps,
                                        completion.weightKg,
                                        inputState.setType,
                                        completion.rpe,
                                    ) { persisted ->
                                        if (!persisted) uncheckSetLocally(setOrder)
                                    }
                                } else {
                                    onLogSet(
                                        exercise.order,
                                        completion.reps,
                                        completion.weightKg,
                                        inputState.setType,
                                        completion.rpe,
                                    )
                                }
                            }
                        }
                    },
                    onSetTypeChange = { setType -> updateInput(structureChanged = true) { it.copy(setType = setType) } },
                    onCompletedChange = completionChange@{ checked ->
                        val index = currentInputIndex()
                        val inputState = setInputs.getOrNull(index) ?: return@completionChange
                        val setOrder = inputState.setOrder ?: index + 1
                        if (trackingType == ExerciseTrackingType.DURATION) {
                            if (checked) {
                                val completion = resolveDurationSetCompletion(
                                    input = inputState,
                                    suggestion = suggested,
                                )
                                if (completion == null) {
                                    onInvalidCompletion("Enter a duration")
                                } else {
                                    updateSetAt(index, completion.input)
                                    onLogDurationAtOrder?.invoke(
                                        exercise.order,
                                        setOrder,
                                        completion.durationSeconds,
                                        inputState.setType,
                                    ) { persisted ->
                                        if (!persisted) uncheckSetLocally(setOrder)
                                    }
                                }
                            } else if (inputState.completed && (onUncheckLoggedSet != null || onRemoveLoggedSet != null)) {
                                (onUncheckLoggedSet ?: onRemoveLoggedSet)?.invoke(exercise.order, setOrder) { removed ->
                                    if (removed) uncheckSetLocally(setOrder)
                                }
                            } else {
                                updateSetAt(index, inputState.copy(completed = false))
                            }
                        } else if (checked) {
                            val completion = resolveSetCompletion(
                                input = inputState,
                                suggestion = suggested,
                                effectiveUnit = effectiveUnit,
                                advancedTrackingMode = advancedTrackingMode,
                                load = exercise.exercise.load,
                                onInvalid = onInvalidCompletion,
                            )
                            if (completion != null) {
                                updateSetAt(index, completion.input)
                                if (onLogSetAtOrder != null) {
                                    onLogSetAtOrder(
                                        exercise.order,
                                        setOrder,
                                        completion.reps,
                                        completion.weightKg,
                                        inputState.setType,
                                        completion.rpe,
                                    ) { persisted ->
                                        if (!persisted) uncheckSetLocally(setOrder)
                                    }
                                } else {
                                    onLogSet(
                                        exercise.order,
                                        completion.reps,
                                        completion.weightKg,
                                        inputState.setType,
                                        completion.rpe,
                                    )
                                }
                            }
                        } else if (inputState.completed && (onUncheckLoggedSet != null || onRemoveLoggedSet != null)) {
                            (onUncheckLoggedSet ?: onRemoveLoggedSet)?.invoke(exercise.order, setOrder) { removed ->
                                if (removed) uncheckSetLocally(setOrder)
                            }
                        } else {
                            updateSetAt(index, inputState.copy(completed = false))
                        }
                    },
                    onDelete = delete@{
                        val index = currentInputIndex()
                        val removedInput = setInputs.getOrNull(index) ?: return@delete
                        if (removedInput.completed && onRemoveLoggedSet != null) {
                            val setOrder = removedInput.setOrder ?: index + 1
                            onRemoveLoggedSet(exercise.order, setOrder) { removed ->
                                if (removed) removeSetLocally(setOrder)
                            }
                        } else {
                            removeSetLocally(removedInput.setOrder ?: index + 1)
                        }
                    },
                )
            }
        }

                }
            }

        val focusedWeightKg = focusedWeightKey
            ?.let { focused -> setInputs.indices.firstOrNull { setInputs.setInputRowKey(it) == focused }?.let { setInputs[it] } }
            ?.weight
            ?.toDoubleOrNull()
            ?.displayWeightToKg(effectiveUnit)
        val canShowPlateMath = plateMathEnabled &&
            exercise.exercise.usesLoadableBar() &&
            focusedWeightKg != null &&
            focusedWeightKg > 0.0
        if (trackingType == ExerciseTrackingType.WEIGHT_REPS && showWeight && canShowPlateMath) {
            PlateMathCard(
                targetWeightKg = focusedWeightKg,
                barWeightKg = barWeightKg,
                denominations = plateDenominations,
                weightUnit = effectiveUnit,
                modifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp),
            )
        }

        AddSetButton(
            onClick = {
                val next = nextSetInputState(setInputs, exercise)
                removedOrders = removedOrders.filterNot { it == next.setOrder }
                setInputs.add(next)
                setInputs.sortBy { it.setOrder }
                onSetsChanged(exercise.order, setInputs.toList())
                notifyRetained(structureChanged = true)
            },
            modifier = Modifier.padding(horizontal = 16.dp).padding(top = 6.dp),
        )

        activeGuidance?.let { type ->
            GuidancePopup(
                title = when (type) {
                    GuidanceType.RPE -> "Intensity (RPE)"
                    GuidanceType.RIR -> "Intensity (RIR)"
                    GuidanceType.SET_TYPE -> "Set types"
                },
                onDismiss = { activeGuidance = null },
                content = {
                    when (type) {
                        GuidanceType.RPE -> RpeGuidance()
                        GuidanceType.RIR -> RirGuidance()
                        GuidanceType.SET_TYPE -> SetTypeGuidance()
                    }
                },
            )
        }
    }
}

internal fun List<RecordedSet>.matchingSet(setOrder: Int?, fallbackIndex: Int): RecordedSet? =
    if (setOrder != null && any { it.id > 0 }) {
        firstOrNull { it.id == setOrder }
    } else {
        getOrNull(fallbackIndex)
    }

internal fun List<SetInputState>.setInputRowKey(index: Int): Any =
    this[index].setOrder ?: "draft-${take(index).count { it.setOrder == null }}"

private enum class GuidanceType {
    RPE, RIR, SET_TYPE
}

private fun MutableList<SetInputState>.update(
    index: Int,
    value: SetInputState,
    exerciseOrder: Int,
    onSetsChanged: (exerciseOrder: Int, sets: List<SetInputState>) -> Unit,
) {
    this[index] = value
    onSetsChanged(exerciseOrder, toList())
}

@Composable
private fun ProgressionSuggestionCard(
    recommendation: ProgressionRecommendation,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f))
            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp)
            .testTag("progression-suggestion"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = recommendation.reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onApply, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                text = "Apply",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SetTableHeader(
    trackingType: ExerciseTrackingType,
    showWeight: Boolean,
    addedWeight: Boolean,
    unitSystem: WeightUnit,
    usesGlobalWeightUnit: Boolean,
    advancedTrackingMode: AdvancedTrackingMode = AdvancedTrackingMode.NONE,
    onWeightUnitSelected: ((WeightUnit) -> Unit)?,
    onClearWeightUnitOverride: (() -> Unit)?,
    onShowTrackingGuidance: () -> Unit,
    onShowSetGuidance: () -> Unit,
) {
    var unitSheetExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SetTableLayout.HorizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(SetTableLayout.ColumnSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .width(SetTableLayout.SetWidth)
                .heightIn(min = 48.dp)
                .semantics {
                    contentDescription = "Set type help"
                    role = Role.Button
                }
                .clickable { onShowSetGuidance() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(Res.string.set_column),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.sp,
                maxLines = 2,
                overflow = TextOverflow.Clip,
            )
        }
        Text(
            text = stringResource(Res.string.previous_column),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 0.sp,
            maxLines = 2,
            overflow = TextOverflow.Clip,
            modifier = Modifier.weight(SetTableLayout.PreviousWeight),
            textAlign = TextAlign.Center,
        )
        if (trackingType == ExerciseTrackingType.DURATION) {
            Text(
                text = "Time",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.sp,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.weight(SetTableLayout.DurationWeight),
                textAlign = TextAlign.Center,
            )
        } else {
            if (showWeight) Box(
                modifier = Modifier
                    .weight(SetTableLayout.WeightWeight)
                    .heightIn(min = 48.dp)
                    .then(
                        if (onWeightUnitSelected != null) {
                            Modifier
                                .semantics {
                                    contentDescription = "Weight unit, ${weightUnitLabelShort(unitSystem).uppercase()}. Select unit"
                                    role = Role.Button
                                }
                                .clickable(role = Role.Button) { unitSheetExpanded = true }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (addedWeight) "Added ${weightUnitLabelShort(unitSystem)}" else weightUnitLabelShort(unitSystem),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.Center,
                    )
                    if (onWeightUnitSelected != null) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Keyboard_arrow_down,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
                if (unitSheetExpanded) {
                    WeightUnitBottomSheet(
                        currentUnit = unitSystem,
                        allowGlobal = onClearWeightUnitOverride != null,
                        usesGlobal = usesGlobalWeightUnit,
                        onSelect = { unit ->
                            onWeightUnitSelected?.invoke(unit)
                            unitSheetExpanded = false
                        },
                        onClearOverride = {
                            onClearWeightUnitOverride?.invoke()
                            unitSheetExpanded = false
                        },
                        onDismiss = { unitSheetExpanded = false },
                    )
                }
            }
            Text(
                text = stringResource(Res.string.reps_column),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.sp,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.weight(SetTableLayout.RepsWeight),
                textAlign = TextAlign.Center,
            )
            if (advancedTrackingMode != AdvancedTrackingMode.NONE) {
                val trackingLabel = when (advancedTrackingMode) {
                    AdvancedTrackingMode.RPE -> stringResource(Res.string.rpe_column)
                    AdvancedTrackingMode.RIR -> "RIR"
                    AdvancedTrackingMode.NONE -> ""
                }
                Row(
                    modifier = Modifier
                        .weight(SetTableLayout.TrackingWeight)
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = "$trackingLabel help"
                            role = Role.Button
                        }
                        .clickable { onShowTrackingGuidance() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = trackingLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
        Box(
            modifier = Modifier.width(SetTableLayout.CompleteWidth),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "\u2713",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.sp,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private const val SECONDS_PER_MINUTE = 60L

private fun formatRestPillDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val minutes = safe / SECONDS_PER_MINUTE
    val remaining = safe % SECONDS_PER_MINUTE
    return "$minutes:${remaining.toString().padStart(2, '0')}"
}

@Composable
private fun WeightUnitBottomSheet(
    currentUnit: WeightUnit,
    allowGlobal: Boolean,
    usesGlobal: Boolean,
    onSelect: (WeightUnit) -> Unit,
    onClearOverride: () -> Unit,
    onDismiss: () -> Unit,
) {
    val globalChoice = if (allowGlobal) listOf(ChoiceBottomSheetOption<WeightUnit?>(null, "Use global")) else emptyList()
    ChoiceBottomSheet(
        title = "Weight unit",
        options = globalChoice + listOf(
            ChoiceBottomSheetOption(WeightUnit.KG, "Kilograms (KG)"),
            ChoiceBottomSheetOption(WeightUnit.LBS, "Pounds (LB)"),
        ),
        selected = if (allowGlobal && usesGlobal) null else currentUnit,
        onSelect = { unit ->
            if (unit == null) onClearOverride() else onSelect(unit)
        },
        onDismiss = onDismiss,
    )
}

private fun weightUnitLabelShort(weightUnit: WeightUnit): String = when (weightUnit) {
    WeightUnit.KG -> "kg"
    WeightUnit.LBS -> "lb"
}
