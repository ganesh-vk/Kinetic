package app.kinetic.workout.ui.components

import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor
import app.kinetic.workout.ui.theme.paletteContentColor
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.presentation.workout.AdvancedTrackingConversion
import app.kinetic.workout.presentation.exercise.formatExerciseDuration
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Check
import com.composables.icons.materialsymbols.outlined.Play_arrow
import com.composables.icons.materialsymbols.outlined.Stop
import app.kinetic.workout.timer.timerClockMillis
import kotlinx.coroutines.delay
import androidx.compose.material3.TextButton

private const val SET_TIMER_TICK_MILLIS = 200L

@Composable
fun SetRow(
    setType: SetType,
    weight: String,
    reps: String,
    trackingValue: String,
    completed: Boolean,
    ghostedWeight: String?,
    ghostedReps: String?,
    ghostedTrackingValue: String?,
    placeholderWeight: String? = null,
    placeholderReps: String? = null,
    displayLabel: String,
    regularSetLabel: String = displayLabel,
    advancedTrackingMode: AdvancedTrackingMode = AdvancedTrackingMode.NONE,
    placeholderWeightSuggested: Boolean = false,
    placeholderRepsSuggested: Boolean = false,
    onPreviousClick: (() -> Unit)? = null,
    onWeightChange: (String) -> Unit,
    onWeightFocusChange: (Boolean) -> Unit = {},
    onRepsChange: (String) -> Unit,
    onTrackingValueChange: (String) -> Unit,
    onSetTypeChange: (SetType) -> Unit,
    onCompletedChange: (Boolean) -> Unit,
    onDelete: () -> Unit = {},
    modifier: Modifier = Modifier,
    trackingType: ExerciseTrackingType = ExerciseTrackingType.WEIGHT_REPS,
    durationSeconds: String = "",
    ghostedDurationSeconds: String? = null,
    placeholderDurationSeconds: String? = null,
    onDurationChange: (String) -> Unit = {},
    isPersonalRecord: Boolean = false,
    recordDimensions: Set<PersonalRecordDimension> = emptySet(),
    showWeight: Boolean = true,
    weightLabel: String = "Weight",
    showDurationTimer: Boolean = false,
    durationTimer: SetDurationTimer = SetDurationTimer(),
    onDurationTimerChange: (SetDurationTimer, String) -> Unit = { _, _ -> },
    durationTimerClock: () -> Long = ::timerClockMillis,
    stacked: Boolean? = null,
) {
    val latestDurationChange by rememberUpdatedState(onDurationChange)
    val latestDuration by rememberUpdatedState(durationSeconds)
    LaunchedEffect(durationTimer, completed, showDurationTimer, trackingType) {
        if (showDurationTimer && trackingType == ExerciseTrackingType.DURATION && !completed && durationTimer.running) {
            while (true) {
                val seconds = durationTimer.seconds(durationTimerClock())
                if (seconds != latestDuration) latestDurationChange(seconds)
                delay(SET_TIMER_TICK_MILLIS)
            }
        }
    }
    fun stopDurationTimer() {
        if (durationTimer.running) {
            val now = durationTimerClock()
            val stopped = durationTimer.stop(now)
            onDurationTimerChange(stopped, stopped.seconds(now))
        }
    }
    val completeSet: (Boolean) -> Unit = { checked ->
        stopDurationTimer()
        onCompletedChange(checked)
    }
    val durationInput: @Composable (Modifier) -> Unit = { fieldModifier ->
        Row(modifier = fieldModifier, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DurationField(value = durationSeconds, onValueChange = onDurationChange,
                contentDescription = "Duration input",
                placeholder = placeholderDurationSeconds?.toLongOrNull()?.let(::formatExerciseDuration) ?: "00:00",
                readOnly = showDurationTimer && durationTimer.running,
                completed = completed,
                modifier = Modifier.weight(1f))
            if (showDurationTimer) {
                IconButton(onClick = {
                    val now = durationTimerClock()
                    val timer = if (durationTimer.running) durationTimer.stop(now) else durationTimer.start(durationSeconds, now)
                    onDurationTimerChange(timer, timer.seconds(now))
                }, enabled = !completed, modifier = Modifier.size(48.dp)) {
                    Icon(imageVector = if (durationTimer.running) MaterialSymbols.Outlined.Stop else MaterialSymbols.Outlined.Play_arrow,
                        contentDescription = "${if (durationTimer.running) "Stop" else "Start"} set $regularSetLabel timer",
                        tint = if (completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    val renderRow: @Composable (Boolean, Modifier) -> Unit = { isStacked, rowModifier ->
        SetRowContent(
            stacked = isStacked,
            setType = setType,
            weight = weight,
            reps = reps,
            trackingValue = trackingValue,
            completed = completed,
            ghostedWeight = ghostedWeight,
            ghostedReps = ghostedReps,
            ghostedDurationSeconds = ghostedDurationSeconds,
            ghostedTrackingValue = ghostedTrackingValue,
            placeholderWeight = placeholderWeight,
            placeholderReps = placeholderReps,
            placeholderWeightSuggested = placeholderWeightSuggested,
            placeholderRepsSuggested = placeholderRepsSuggested,
            onPreviousClick = onPreviousClick,
            displayLabel = displayLabel,
            regularSetLabel = regularSetLabel,
            advancedTrackingMode = advancedTrackingMode,
            trackingType = trackingType,
            showWeight = showWeight,
            weightLabel = weightLabel,
            isPersonalRecord = isPersonalRecord,
            recordDimensions = recordDimensions,
            durationInput = durationInput,
            onWeightChange = onWeightChange,
            onWeightFocusChange = onWeightFocusChange,
            onRepsChange = onRepsChange,
            onTrackingValueChange = onTrackingValueChange,
            onSetTypeChange = onSetTypeChange,
            onCompleteSet = completeSet,
            onDelete = onDelete,
            modifier = rowModifier,
        )
    }
    if (stacked != null) {
        renderRow(stacked, modifier.fillMaxWidth())
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            val computedStacked = useStackedSetLayout(
                maxWidth.value,
                LocalDensity.current.fontScale,
                advancedTrackingMode != AdvancedTrackingMode.NONE,
            )
            renderRow(computedStacked, Modifier.fillMaxWidth())
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun SetRowContent(
    stacked: Boolean,
    setType: SetType,
    weight: String,
    reps: String,
    trackingValue: String,
    completed: Boolean,
    ghostedWeight: String?,
    ghostedReps: String?,
    ghostedDurationSeconds: String?,
    ghostedTrackingValue: String?,
    placeholderWeight: String?,
    placeholderReps: String?,
    placeholderWeightSuggested: Boolean,
    placeholderRepsSuggested: Boolean,
    onPreviousClick: (() -> Unit)?,
    displayLabel: String,
    regularSetLabel: String,
    advancedTrackingMode: AdvancedTrackingMode,
    trackingType: ExerciseTrackingType,
    showWeight: Boolean,
    weightLabel: String,
    isPersonalRecord: Boolean,
    recordDimensions: Set<PersonalRecordDimension>,
    durationInput: @Composable (Modifier) -> Unit,
    onWeightChange: (String) -> Unit,
    onWeightFocusChange: (Boolean) -> Unit,
    onRepsChange: (String) -> Unit,
    onTrackingValueChange: (String) -> Unit,
    onSetTypeChange: (SetType) -> Unit,
    onCompleteSet: (Boolean) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val inputs: @Composable (Modifier) -> Unit = { inputModifier ->
        if (trackingType == ExerciseTrackingType.DURATION) {
            Column(modifier = inputModifier) {
                if (stacked) Text("Time", style = MaterialTheme.typography.labelSmall)
                durationInput(Modifier.fillMaxWidth())
            }
        } else {
            Column(modifier = inputModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val weightInput: @Composable (Modifier) -> Unit = { fieldModifier ->
                    Column(modifier = fieldModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(weightLabel, style = MaterialTheme.typography.labelSmall)
                        NumberField(value = weight, onValueChange = onWeightChange, onFocusChange = onWeightFocusChange,
                            contentDescription = "$weightLabel input", placeholder = placeholderWeight,
                            placeholderSuggested = placeholderWeightSuggested, completed = completed)
                    }
                }
                val repsInput: @Composable (Modifier) -> Unit = { fieldModifier ->
                    Column(modifier = fieldModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Reps", style = MaterialTheme.typography.labelSmall)
                        NumberField(value = reps, onValueChange = onRepsChange, contentDescription = "Reps input", placeholder = placeholderReps,
                            placeholderSuggested = placeholderRepsSuggested, allowDecimal = false, completed = completed)
                    }
                }
                if (LocalDensity.current.fontScale <= 1f) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showWeight) weightInput(Modifier.weight(1f))
                        repsInput(Modifier.weight(1f))
                    }
                } else {
                    if (showWeight) weightInput(Modifier.fillMaxWidth())
                    repsInput(Modifier.fillMaxWidth())
                }
                when (advancedTrackingMode) {
                    AdvancedTrackingMode.RPE -> RpePicker(value = trackingValue, onValueChange = onTrackingValueChange, completed = completed, modifier = Modifier.fillMaxWidth())
                    AdvancedTrackingMode.RIR -> RirPicker(value = trackingValue, onValueChange = onTrackingValueChange, completed = completed, modifier = Modifier.fillMaxWidth())
                    AdvancedTrackingMode.NONE -> {}
                }
            }
        }
    }
    val completedRowBackground = if (completed) {
        paletteColor(PaletteSlot.Green).copy(alpha = 0.11f)
    } else {
        Color.Transparent
    }
    if (stacked) {
        Column(
            modifier = modifier
                .background(completedRowBackground)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SetTypePicker(setType, displayLabel, regularSetLabel, isPersonalRecord, onSetTypeChange, onDelete, recordDimensions)
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Previous", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PreviousValue(ghostedWeight, ghostedReps, ghostedDurationSeconds, ghostedTrackingValue, trackingType, advancedTrackingMode,
                        showWeight = showWeight, onClick = onPreviousClick)
                }
                CompleteButton(completed = completed, onClick = { onCompleteSet(!completed) })
            }
            inputs(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = modifier
                .background(completedRowBackground)
                .padding(horizontal = SetTableLayout.HorizontalPadding, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(SetTableLayout.ColumnSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.width(SetTableLayout.SetWidth),
                contentAlignment = Alignment.Center,
            ) {
                SetTypePicker(
                    setType = setType,
                    displayLabel = displayLabel,
                    regularSetLabel = regularSetLabel,
                    isPersonalRecord = isPersonalRecord,
                    onSetTypeChange = onSetTypeChange,
                    onDelete = onDelete,
                    recordDimensions = recordDimensions,
                )
            }
            PreviousValue(
                weight = ghostedWeight,
                reps = ghostedReps,
                durationSeconds = ghostedDurationSeconds,
                trackingValue = ghostedTrackingValue,
                trackingType = trackingType,
                advancedTrackingMode = advancedTrackingMode,
                modifier = Modifier.weight(SetTableLayout.PreviousWeight),
                showWeight = showWeight,
                onClick = onPreviousClick,
            )
            if (trackingType == ExerciseTrackingType.DURATION) {
                durationInput(Modifier.weight(SetTableLayout.DurationWeight))
            } else {
                if (showWeight) NumberField(
                    value = weight,
                    onValueChange = onWeightChange,
                    onFocusChange = onWeightFocusChange,
                    contentDescription = "$weightLabel input",
                    placeholder = placeholderWeight,
                    placeholderSuggested = placeholderWeightSuggested,
                    completed = completed,
                    modifier = Modifier.weight(SetTableLayout.WeightWeight),
                )
                NumberField(
                    value = reps,
                    onValueChange = onRepsChange,
                    contentDescription = "Reps input",
                    placeholder = placeholderReps,
                    placeholderSuggested = placeholderRepsSuggested,
                    allowDecimal = false,
                    completed = completed,
                    modifier = Modifier.weight(SetTableLayout.RepsWeight),
                )
                if (advancedTrackingMode != AdvancedTrackingMode.NONE) {
                    when (advancedTrackingMode) {
                        AdvancedTrackingMode.RPE -> RpePicker(
                            value = trackingValue,
                            onValueChange = onTrackingValueChange,
                            completed = completed,
                            modifier = Modifier.weight(SetTableLayout.TrackingWeight),
                        )
                        AdvancedTrackingMode.RIR -> RirPicker(
                            value = trackingValue,
                            onValueChange = onTrackingValueChange,
                            completed = completed,
                            modifier = Modifier.weight(SetTableLayout.TrackingWeight),
                        )
                        AdvancedTrackingMode.NONE -> {}
                    }
                }
            }
            Box(
                modifier = Modifier.width(SetTableLayout.CompleteWidth),
                contentAlignment = Alignment.Center,
            ) {
                CompleteButton(completed = completed, onClick = { onCompleteSet(!completed) })
            }
        }
    }
}

@Composable
private fun SetTypePicker(
    setType: SetType,
    displayLabel: String,
    regularSetLabel: String,
    isPersonalRecord: Boolean = false,
    onSetTypeChange: (SetType) -> Unit,
    onDelete: () -> Unit,
    recordDimensions: Set<PersonalRecordDimension> = emptySet(),
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTypeLabel = when (setType) {
        SetType.Normal -> "Normal"
        else -> setType.fullLabel(regularSetLabel)
    }
    val prDescription = if (isPersonalRecord) ", Personal record" else ""
    Box(
        modifier = Modifier
            .width(SetTableLayout.SetWidth)
            .height(48.dp)
            .semantics {
                contentDescription = "Set $regularSetLabel, type $selectedTypeLabel$prDescription"
                role = Role.Button
            }
            .clickable(role = Role.Button) { expanded = true },
        contentAlignment = Alignment.Center,
    ) {
        SetTypeBadge(
            setType = setType,
            onClick = { expanded = true },
            modifier = Modifier.size(30.dp),
            displayLabel = displayLabel,
            isPersonalRecord = isPersonalRecord,
        )
        if (expanded) {
            SetTypeBottomSheet(
                currentType = setType,
                regularSetLabel = regularSetLabel,
                onSelect = { option ->
                    onSetTypeChange(option)
                    expanded = false
                },
                onDismiss = { expanded = false },
                onDelete = { expanded = false; onDelete() },
                recordDimensions = recordDimensions,
            )
        }
    }
}

@Composable
internal fun SetTypeBottomSheet(
    currentType: SetType,
    regularSetLabel: String,
    onSelect: (SetType) -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    recordDimensions: Set<PersonalRecordDimension> = emptySet(),
) {
    ChoiceBottomSheet(
        title = "Set type",
        options = listOf(SetType.Normal, SetType.Warmup, SetType.Drop, SetType.Failure).map { option ->
            ChoiceBottomSheetOption(
                value = option,
                label = if (option == SetType.Normal) "Normal" else option.fullLabel(regularSetLabel),
                color = option.menuColor(),
            )
        },
        selected = currentType,
        onSelect = onSelect,
        onDismiss = onDismiss,
        footer = {
            if (recordDimensions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text("Personal record", style = MaterialTheme.typography.titleSmall)
                    personalRecordLabels(recordDimensions).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            onDelete?.let { remove ->
                TextButton(onClick = remove, modifier = Modifier.fillMaxWidth()) {
                    Text("Remove set", color = MaterialTheme.colorScheme.error)
                }
            }
        },
    )
}

internal fun personalRecordLabels(dimensions: Set<PersonalRecordDimension>): List<String> =
    PersonalRecordDimension.entries.filter { it in dimensions }.map {
        when (it) {
            PersonalRecordDimension.WEIGHT -> "Highest weight"
            PersonalRecordDimension.ESTIMATED_ONE_REP_MAX -> "Highest estimated 1RM"
            PersonalRecordDimension.SET_VOLUME -> "Highest set volume"
        }
    }

private const val MAX_DURATION_DIGITS = 4
private const val SECONDS_PER_MINUTE = 60L

internal fun formatDurationDigits(digits: String): String {
    if (digits.isEmpty()) return ""
    val padded = digits.padStart(MAX_DURATION_DIGITS, '0')
    return "${padded.dropLast(2)}:${padded.takeLast(2)}"
}

internal fun durationDigitsToSeconds(digits: String): String {
    if (digits.isEmpty()) return ""
    val padded = digits.padStart(MAX_DURATION_DIGITS, '0')
    val minutes = padded.dropLast(2).toLongOrNull() ?: 0L
    val seconds = padded.takeLast(2).toLongOrNull() ?: 0L
    val total = minutes * SECONDS_PER_MINUTE + seconds
    return total.toString()
}

internal fun secondsToDurationDigits(secondsString: String): String {
    val total = secondsString.toLongOrNull() ?: return ""
    if (total <= 0L) return ""
    val minutes = total / SECONDS_PER_MINUTE
    val seconds = total % SECONDS_PER_MINUTE
    val paddedSec = seconds.toString().padStart(2, '0')
    return if (minutes > 0L) {
        "$minutes$paddedSec"
    } else {
        seconds.toString()
    }
}

@Composable
private fun DurationField(
    value: String,
    onValueChange: (String) -> Unit,
    contentDescription: String,
    placeholder: String = "00:00",
    readOnly: Boolean = false,
    completed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var rawDigits by remember {
        mutableStateOf(secondsToDurationDigits(value))
    }
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        val currentSeconds = durationDigitsToSeconds(rawDigits)
        if (currentSeconds != value) {
            rawDigits = secondsToDurationDigits(value)
        }
    }

    val displayText = formatDurationDigits(rawDigits)

    var fieldValue by remember {
        mutableStateOf(TextFieldValue(displayText, TextRange(displayText.length)))
    }

    LaunchedEffect(displayText) {
        if (fieldValue.text != displayText) {
            fieldValue = TextFieldValue(displayText, TextRange(displayText.length))
        }
    }

    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val bodyMedium = MaterialTheme.typography.bodyMedium
    val cursorBrush = remember(onSurfaceColor) { SolidColor(onSurfaceColor) }
    val fieldTextStyle = remember(bodyMedium, onSurfaceColor) {
        bodyMedium.copy(
            fontSize = 14.sp,
            fontFeatureSettings = "tnum",
            fontWeight = FontWeight.Medium,
            color = onSurfaceColor,
            textAlign = TextAlign.Center,
        )
    }
    val cellBackground = when {
        isFocused -> MaterialTheme.colorScheme.surfaceContainerHighest
        completed -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainer
    }

    Box(
        modifier = modifier.heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            cursorBrush = cursorBrush,
            value = fieldValue,
            onValueChange = { newValue ->
                val newDigits = if (!fieldValue.selection.collapsed) {
                    newValue.text.filter { it.isDigit() }.trimStart('0').takeLast(MAX_DURATION_DIGITS)
                } else if (newValue.text.length < fieldValue.text.length) {
                    if (rawDigits.isNotEmpty()) rawDigits.dropLast(1) else ""
                } else {
                    val addedChar = newValue.text.lastOrNull { it.isDigit() }
                    if (addedChar != null) {
                        if (rawDigits.isEmpty()) {
                            if (addedChar == '0') "" else addedChar.toString()
                        } else if (rawDigits.length < MAX_DURATION_DIGITS) {
                            rawDigits + addedChar
                        } else {
                            rawDigits
                        }
                    } else {
                        rawDigits
                    }
                }
                if (newDigits != rawDigits) {
                    rawDigits = newDigits
                    val newFormatted = formatDurationDigits(newDigits)
                    fieldValue = TextFieldValue(newFormatted, TextRange(newFormatted.length))
                    onValueChange(durationDigitsToSeconds(newDigits))
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { this.contentDescription = contentDescription }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                        } while (event.changes.any { it.pressed })
                        fieldValue = fieldValue.copy(selection = TextRange(fieldValue.text.length))
                    }
                }
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) {
                        fieldValue = fieldValue.copy(selection = TextRange(fieldValue.text.length))
                    }
                },
            textStyle = fieldTextStyle,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            readOnly = readOnly,
            decorationBox = { innerTextField ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(cellBackground)
                            .padding(vertical = 4.dp),
                    ) {
                        if (!isFocused && displayText.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                textAlign = TextAlign.Center,
                            )
                        }
                        innerTextField()
                    }
                }
            },
        )
    }
}

/** Accepts locale decimal commas as the one stored decimal point; null rejects the edit. */
internal fun numberFieldInput(text: String, allowDecimal: Boolean): String? {
    val normalized = if (allowDecimal) text.replace(',', '.') else text
    return normalized.takeIf { value ->
        value.all { it.isDigit() || (allowDecimal && it == '.') } && value.count { it == '.' } <= 1
    }
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit = {},
    contentDescription: String,
    placeholder: String? = null,
    placeholderSuggested: Boolean = false,
    suffix: String? = null,
    allowDecimal: Boolean = true,
    completed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var fieldValue by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    var isFocused by remember { mutableStateOf(false) }
    // Hints stay faint; an explicit recommendation uses the accent at hint emphasis.
    val placeholderColor = if (placeholderSuggested) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    }
    val placeholderWeight = if (placeholderSuggested) FontWeight.SemiBold else FontWeight.Medium

    LaunchedEffect(value) {
        if (fieldValue.text != value) {
            fieldValue = TextFieldValue(value, TextRange(value.length))
        }
    }

    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val bodyMedium = MaterialTheme.typography.bodyMedium
    val cursorBrush = remember(onSurfaceColor) { SolidColor(onSurfaceColor) }
    val fieldTextStyle = remember(bodyMedium, onSurfaceColor) {
        bodyMedium.copy(
            fontSize = 14.sp,
            fontFeatureSettings = "tnum",
            fontWeight = FontWeight.Medium,
            color = onSurfaceColor,
            textAlign = TextAlign.Center,
        )
    }
    val cellBackground = when {
        isFocused -> MaterialTheme.colorScheme.surfaceContainerHighest
        completed -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainer
    }

    Box(
        modifier = modifier.heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            cursorBrush = cursorBrush,
            value = fieldValue,
            onValueChange = { newValue ->
                numberFieldInput(newValue.text, allowDecimal)?.let { text ->
                    fieldValue = newValue.copy(text = text)
                    onValueChange(text)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { this.contentDescription = contentDescription }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                        } while (event.changes.any { it.pressed })
                        fieldValue = fieldValue.copy(selection = TextRange(fieldValue.text.length))
                    }
                }
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) {
                        fieldValue = fieldValue.copy(selection = TextRange(fieldValue.text.length))
                    }
                    onFocusChange(it.isFocused)
                },
            textStyle = fieldTextStyle,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            decorationBox = { innerTextField ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    if (suffix == null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(cellBackground)
                                .padding(vertical = 4.dp),
                        ) {
                            if (!isFocused && value.isEmpty() && placeholder != null) {
                                Text(
                                    text = placeholder,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = placeholderWeight,
                                    color = placeholderColor,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            innerTextField()
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(cellBackground)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (!isFocused && value.isEmpty() && placeholder != null) {
                                    Text(
                                        text = placeholder,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = placeholderWeight,
                                        color = placeholderColor,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                innerTextField()
                            }
                            Text(
                                text = suffix,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun PreviousValue(
    weight: String?,
    reps: String?,
    durationSeconds: String?,
    trackingValue: String?,
    trackingType: ExerciseTrackingType,
    advancedTrackingMode: AdvancedTrackingMode,
    modifier: Modifier = Modifier,
    showWeight: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val previousText = if (trackingType == ExerciseTrackingType.DURATION && durationSeconds != null) {
        durationSeconds.toLongOrNull()?.let(::formatExerciseDuration) ?: "—"
    } else if ((!showWeight || weight != null) && reps != null) {
        buildString {
            if (showWeight) {
                append(weight)
                append(" × ")
            }
            append(reps)
            if (trackingValue != null && advancedTrackingMode != AdvancedTrackingMode.NONE) {
                when (advancedTrackingMode) {
                    AdvancedTrackingMode.RPE -> append("\n@ ${trackingValue.toDoubleOrNull()?.let(::formatRpe) ?: trackingValue} rpe")
                    AdvancedTrackingMode.RIR -> append("\n@ $trackingValue rir")
                    AdvancedTrackingMode.NONE -> {}
                }
            }
        }
    } else {
        "—"
    }
    val text: @Composable (Modifier) -> Unit = { textModifier ->
        Text(
            text = previousText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = textModifier,
        )
    }
    if (onClick == null || previousText == "—") {
        text(modifier)
    } else {
        Box(
            modifier = modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = "Use previous", onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            text(Modifier)
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun RpePicker(
    value: String,
    onValueChange: (String) -> Unit,
    completed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val rpe = value.toDoubleOrNull()
    val displayValue = rpe?.let(::formatRpe) ?: value
    val color = rpeColor(rpe)

    Box(
        modifier = modifier
            .height(48.dp)
            .semantics {
                contentDescription = "RPE ${displayValue.ifBlank { "not set" }}. Select RPE"
                role = Role.Button
            }
            .clickable(role = Role.Button) { expanded = true },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (completed) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer)
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = displayValue.ifBlank { "–" },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = if (rpe == null) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f) else color,
                textAlign = TextAlign.Center,
            )
        }
        if (expanded) {
            RpeBottomSheet(
                currentValue = rpe,
                onSelect = { selected ->
                    onValueChange(formatRpe(selected))
                    expanded = false
                },
                onDismiss = { expanded = false }
            )
        }
    }
}

// Opens already expanded: a sheet still sliding up moves its options away from the first tap.
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun rememberExpandedSheetState(): SheetState {
    val density = LocalDensity.current
    return remember(density) {
        SheetState(skipPartiallyExpanded = true, density = density, initialValue = SheetValue.Expanded)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun RpeBottomSheet(
    currentValue: Double?,
    onSelect: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedRpe by remember { mutableStateOf(currentValue ?: 8.0) }
    val rpeOptions = listOf(6.0, 7.0, 7.5, 8.0, 8.5, 9.0, 9.5, 10.0)
    val listState = rememberLazyListState()

    val effortLabel = when {
        selectedRpe >= 10.0 -> "Max effort"
        selectedRpe >= 9.5 -> "Max effort"
        selectedRpe >= 9.0 -> "Very hard"
        selectedRpe >= 8.5 -> "Very hard"
        selectedRpe >= 8.0 -> "Hard"
        selectedRpe >= 7.5 -> "Challenging"
        selectedRpe >= 7.0 -> "Moderate"
        selectedRpe >= 6.5 -> "Light"
        else -> "Easy"
    }

    val repsLabel = when {
        selectedRpe >= 10.0 -> "0 reps possible"
        selectedRpe >= 9.5 -> "Maybe 1 more rep possible"
        selectedRpe >= 9.0 -> "Definitely 1 more rep possible"
        selectedRpe >= 8.5 -> "Could have maybe done 2 more reps"
        selectedRpe >= 8.0 -> "Definitely 2 more reps possible"
        selectedRpe >= 7.5 -> "Maybe 3 more reps possible"
        selectedRpe >= 7.0 -> "Definitely 3 more reps possible"
        selectedRpe >= 6.5 -> "Maybe 4 more reps possible"
        else -> "4+ more reps possible"
    }

    val displayValue = formatRpe(selectedRpe)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedSheetState(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Set RPE",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = displayValue,
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = effortLabel,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = rpeColor(selectedRpe)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = repsLabel,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(32.dp))

            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                items(rpeOptions) { rpeValue ->
                    val isSelected = rpeValue == selectedRpe
                    val pillLabel = formatRpe(rpeValue)
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .height(48.dp)
                            .semantics {
                                contentDescription = "RPE $pillLabel"
                                role = Role.RadioButton
                                selected = isSelected
                            }
                            .clickable(role = Role.RadioButton) { selectedRpe = rpeValue },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) rpeColor(rpeValue)
                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = pillLabel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) paletteContentColor(rpeColor(rpeValue))
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = { onSelect(selectedRpe) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = paletteColor(PaletteSlot.Green)
                )
            ) {
                Text(
                    text = "Done \u2713",
                    style = MaterialTheme.typography.labelLarge,
                    color = paletteContentColor(paletteColor(PaletteSlot.Green))
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun RirPicker(
    value: String,
    onValueChange: (String) -> Unit,
    completed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val rir = value.toIntOrNull()
    val rpeEquivalent = rir?.let { AdvancedTrackingConversion.rirToRpe(it) }
    val color = rpeColor(rpeEquivalent)

    Box(
        modifier = modifier
            .height(48.dp)
            .semantics {
                contentDescription = "RIR ${value.ifBlank { "not set" }}. Select RIR"
                role = Role.Button
            }
            .clickable(role = Role.Button) { expanded = true },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (completed) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer)
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = value.ifBlank { "–" },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = if (rir == null) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f) else color,
                textAlign = TextAlign.Center,
            )
        }
        if (expanded) {
            RirBottomSheet(
                currentValue = rir,
                onSelect = { selected ->
                    onValueChange(selected.toString())
                    expanded = false
                },
                onDismiss = { expanded = false }
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun RirBottomSheet(
    currentValue: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedRir by remember { mutableStateOf(currentValue ?: 2) }
    val rirOptions = (0..5).toList()
    val listState = rememberLazyListState()

    val effortLabel = when (selectedRir) {
        0 -> "Max effort"
        1 -> "Very hard"
        2 -> "Hard"
        3 -> "Challenging"
        4 -> "Moderate"
        5 -> "Light"
        else -> "Easy"
    }

    val repsLabel = when (selectedRir) {
        0 -> "0 reps left - failure"
        1 -> "1 rep left"
        2 -> "2 reps left"
        3 -> "3 reps left"
        4 -> "4 reps left"
        5 -> "5 reps left"
        else -> "5+ reps left"
    }

    val rpeEquivalent = AdvancedTrackingConversion.rirToRpe(selectedRir)
    val displayRpe = formatRpe(rpeEquivalent)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedSheetState(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Set RIR",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = selectedRir.toString(),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = effortLabel,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = rpeColor(rpeEquivalent)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = repsLabel,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "= RPE $displayRpe",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(32.dp))

            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                items(rirOptions) { rirValue ->
                    val isSelected = rirValue == selectedRir
                    val rpeForColor = AdvancedTrackingConversion.rirToRpe(rirValue)
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .height(48.dp)
                            .semantics {
                                contentDescription = "RIR $rirValue"
                                role = Role.RadioButton
                                selected = isSelected
                            }
                            .clickable(role = Role.RadioButton) { selectedRir = rirValue },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) rpeColor(rpeForColor)
                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = rirValue.toString(),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) paletteContentColor(rpeColor(rpeForColor))
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = { onSelect(selectedRir) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = paletteColor(PaletteSlot.Green)
                )
            ) {
                Text(
                    text = "Done \u2713",
                    style = MaterialTheme.typography.labelLarge,
                    color = paletteContentColor(paletteColor(PaletteSlot.Green))
                )
            }
        }
    }
}

@Composable
private fun CompleteButton(
    completed: Boolean,
    onClick: () -> Unit,
) {
    val completedColor = paletteColor(PaletteSlot.Green)
    Box(
        modifier = Modifier
            .size(SetTableLayout.CompleteWidth)
            .semantics {
                contentDescription = if (completed) "Mark set incomplete" else "Mark set complete"
            }
            .toggleable(
                value = completed,
                role = Role.Checkbox,
                onValueChange = { onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (completed) completedColor
                    else MaterialTheme.colorScheme.surfaceContainer,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MaterialSymbols.OutlinedFilled.Check,
                contentDescription = null,
                tint = if (completed) paletteContentColor(completedColor)
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun rpeColor(rpe: Double?): Color = when {
    rpe == null -> MaterialTheme.colorScheme.onSurfaceVariant
    rpe >= 9.5 -> paletteColor(PaletteSlot.Red)
    rpe >= 8.5 -> paletteColor(PaletteSlot.BrightRed)
    rpe >= 7.5 -> paletteColor(PaletteSlot.Yellow)
    rpe >= 6.5 -> paletteColor(PaletteSlot.BrightGreen)
    else -> paletteColor(PaletteSlot.Green)
}

private fun SetType.fullLabel(normalLabel: String): String = when (this) {
    SetType.Normal -> normalLabel
    SetType.Warmup -> "Warm-up"
    SetType.Drop -> "Drop set"
    SetType.Failure -> "Failure"
    SetType.PR -> "PR"
}

@Composable
private fun SetType.menuColor(): Color = when (this) {
    SetType.Warmup -> paletteColor(PaletteSlot.Yellow)
    SetType.Drop -> paletteColor(PaletteSlot.Blue)
    SetType.Failure -> paletteColor(PaletteSlot.Red)
    SetType.Normal -> MaterialTheme.colorScheme.onSurfaceVariant
    SetType.PR -> paletteColor(PaletteSlot.Green)
}
