@file:OptIn(ExperimentalComposeUiApi::class)

package app.kinetic.workout.ui.screens.template

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ExerciseLoad
import app.kinetic.workout.domain.model.load
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.SupersetPosition
import app.kinetic.workout.domain.model.supersetPosition
import app.kinetic.workout.ui.components.SupersetFrame
import app.kinetic.workout.presentation.template.TemplateEditorScreenModel
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import app.kinetic.workout.ui.components.AddSetButton
import app.kinetic.workout.ui.components.CreateExerciseSheet
import app.kinetic.workout.ui.components.ChoiceBottomSheet
import app.kinetic.workout.ui.components.ChoiceBottomSheetOption
import app.kinetic.workout.ui.components.ExercisePickerSheet
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.KineticTopAppBar
import app.kinetic.workout.ui.components.RestTimerPickerDialog
import app.kinetic.workout.ui.components.SectionHeader
import app.kinetic.workout.ui.components.SetTypeBadge
import app.kinetic.workout.ui.components.SetTypeBottomSheet
import app.kinetic.workout.ui.components.KineticTextFieldDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Delete
import com.composables.icons.materialsymbols.outlined.Drag_indicator
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_down
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_up
import com.composables.icons.materialsymbols.outlined.More_vert
import com.composables.icons.materialsymbols.outlined.Save
import com.composables.icons.materialsymbols.outlined.Swap_horiz
import com.composables.icons.materialsymbols.outlined.Timer

@Composable
fun TemplateEditorScreen(
    screenModel: TemplateEditorScreenModel,
    templateId: String? = null,
    onBack: () -> Unit = {},
    onNavigateToExerciseReorder: () -> Unit = {},
    modifier: Modifier = Modifier,
    onSaved: suspend (String) -> Boolean = { true },
) {
    val state by screenModel.state.collectAsState()
    var showExercisePicker by remember { mutableStateOf(false) }
    var showCreateExercise by remember { mutableStateOf(false) }
    var createExerciseSwapIndex by remember { mutableStateOf<Int?>(null) }
    var showExitConfirmation by remember { mutableStateOf(false) }
    val lazyListState = rememberLazyListState()
    val exercises = state.exercises
    val exerciseKeys = state.exerciseKeys

    LaunchedEffect(templateId) {
        screenModel.load(templateId)
    }

    fun requestBack() {
        if (state.isSaving) {
            return
        } else if (state.isDirty) {
            showExitConfirmation = true
        } else {
            onBack()
        }
    }

    BackHandler(
        enabled = !state.isLoading,
        onBack = ::requestBack,
    )

    if (state.errorMessage != null) {
        AlertDialog(
            onDismissRequest = { screenModel.clearError() },
            confirmButton = {
                TextButton(onClick = { screenModel.clearError() }) { Text("OK") }
            },
            title = { Text("Error") },
            text = { Text(state.errorMessage!!) }
        )
    }

    if (state.isLoading) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        KineticTopAppBar(
            title = if (templateId != null) "Edit workout" else "New workout",
            onBack = ::requestBack,
            actions = {
                if (exercises.size > 1) {
                    IconButton(onClick = onNavigateToExerciseReorder) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Drag_indicator,
                            contentDescription = "Reorder exercises",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = {
                        screenModel.saveAndAwait {
                            val savedTemplateId = screenModel.state.value.templateId
                            if (savedTemplateId == null || !onSaved(savedTemplateId)) {
                                false
                            } else {
                                onBack()
                                true
                            }
                        }
                    },
                    enabled = !state.isSaving
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Save", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        )

        LazyColumn(
            state = lazyListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextField(
                        value = state.name,
                        onValueChange = { screenModel.updateName(it) },
                        placeholder = { Text("Workout name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = KineticTextFieldDefaults.shape,
                        textStyle = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        colors = KineticTextFieldDefaults.colors(),
                    )

                    TextField(
                        value = state.description,
                        onValueChange = { screenModel.updateDescription(it) },
                        placeholder = { Text("Description (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3,
                        shape = KineticTextFieldDefaults.shape,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        colors = KineticTextFieldDefaults.colors(),
                    )
                }
            }

            item {
                SectionHeader(
                    title = "Exercises",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            itemsIndexed(
                items = exercises,
                key = { index, _ -> exerciseKeys[index] }
            ) { index, exerciseInTemplate ->
                val position = supersetPosition(exercises.map { it.supersetGroup }, index)
                SupersetFrame(position, itemSpacing = 8.dp) {
                    TemplateExerciseCard(
                        exerciseInTemplate = exerciseInTemplate,
                        index = index,
                        totalExercises = exercises.size,
                        showRest = state.restPerTemplate,
                        onLongPress = onNavigateToExerciseReorder,
                        onRemove = { screenModel.removeExercise(index) },
                        onSwap = { screenModel.setShowSwapPickerForIndex(index) },
                        onMoveUp = { screenModel.moveExerciseUp(index) },
                        onMoveDown = { screenModel.moveExerciseDown(index) },
                        onEditRestTimer = { screenModel.setShowRestTimerDialog(index to exerciseInTemplate.restBetweenSets.inWholeSeconds.toInt()) },
                        onAddSet = { screenModel.addSet(index) },
                        onRemoveSet = { setIndex -> screenModel.removeSet(index, setIndex) },
                        onUpdateSetType = { setIndex, setType -> screenModel.updateSetType(index, setIndex, setType) },
                        onUpdateSetReps = { setIndex, reps -> screenModel.updateSetReps(index, setIndex, reps) },
                        onUpdateProgressionType = { type -> screenModel.updateProgressionType(index, type) },
                        onUpdateProgression = { min, max, increment, percentage ->
                            screenModel.updateProgression(index, min, max, increment, percentage)
                        },
                        onSupersetWithNext = if (index < exercises.lastIndex &&
                            position != SupersetPosition.FIRST && position != SupersetPosition.MIDDLE
                        ) {
                            { screenModel.supersetWithNext(index) }
                        } else {
                            null
                        },
                        onRemoveFromSuperset = if (position != null) {
                            { screenModel.removeFromSuperset(index) }
                        } else {
                            null
                        },
                    )
                }
            }

            item {
                FilledTonalButton(
                    onClick = { showExercisePicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Add exercise",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }

    if (showExercisePicker) {
        ExercisePickerSheet(
            exercises = state.allExercises,
            onDismiss = { showExercisePicker = false },
            onExerciseSelected = { exerciseId ->
                val exercise = state.allExercises.firstOrNull { it.id == exerciseId }
                if (exercise != null) {
                    screenModel.addExercise(exercise)
                }
                showExercisePicker = false
            },
            onCreateExercise = {
                showExercisePicker = false
                createExerciseSwapIndex = null
                showCreateExercise = true
            }
        )
    }

    val swapIndex = state.showSwapPickerForIndex
    if (swapIndex != null) {
        ExercisePickerSheet(
            replacing = true,
            exercises = state.allExercises,
            onDismiss = { screenModel.setShowSwapPickerForIndex(null) },
            onExerciseSelected = { exerciseId ->
                val exercise = state.allExercises.firstOrNull { it.id == exerciseId }
                if (exercise != null) {
                    screenModel.swapExercise(swapIndex, exercise)
                }
                screenModel.setShowSwapPickerForIndex(null)
            },
            onCreateExercise = {
                screenModel.setShowSwapPickerForIndex(null)
                createExerciseSwapIndex = swapIndex
                showCreateExercise = true
            }
        )
    }

    if (showCreateExercise) {
        CreateExerciseSheet(
            onDismiss = {
                showCreateExercise = false
                createExerciseSwapIndex = null
            },
            onSaved = { exercise ->
                screenModel.createExercise(exercise, createExerciseSwapIndex)
                showCreateExercise = false
                createExerciseSwapIndex = null
            },
        )
    }

    val restTimerDialog = state.showRestTimerDialog
    if (restTimerDialog != null) {
        RestTimerPickerDialog(
            initialSeconds = restTimerDialog.second,
            onDismiss = { screenModel.setShowRestTimerDialog(null) },
            onConfirm = { seconds ->
                screenModel.updateRestTimer(restTimerDialog.first, seconds)
                screenModel.setShowRestTimerDialog(null)
            },
        )
    }

    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text("Discard changes?") },
            text = { Text("Your unsaved changes will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    showExitConfirmation = false
                    onBack()
                }) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirmation = false }) {
                    Text("Keep editing")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TemplateExerciseCard(
    exerciseInTemplate: ExerciseInTemplate,
    index: Int,
    totalExercises: Int,
    showRest: Boolean,
    onLongPress: () -> Unit,
    onRemove: () -> Unit,
    onSwap: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEditRestTimer: () -> Unit,
    onAddSet: () -> Unit,
    onRemoveSet: (setIndex: Int) -> Unit,
    onUpdateSetType: (setIndex: Int, setType: SetType) -> Unit,
    onUpdateSetReps: (setIndex: Int, reps: Int?) -> Unit,
    onUpdateProgressionType: (ProgressionType) -> Unit,
    onUpdateProgression: (minReps: Int?, maxReps: Int?, incrementKg: Double?, percentage: Double?) -> Unit,
    onSupersetWithNext: (() -> Unit)? = null,
    onRemoveFromSuperset: (() -> Unit)? = null,
) {
    KineticCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            // Header row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {},
                        onLongClick = onLongPress,
                    ),
            ) {
                Text(
                    text = exerciseInTemplate.exercise.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (showRest && exerciseInTemplate.restBetweenSets.inWholeSeconds > 0) {
                    Text(
                        text = "Rest ${exerciseInTemplate.restBetweenSets.inWholeSeconds}s",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (totalExercises > 1) {
                        IconButton(
                            onClick = onMoveUp,
                            enabled = index > 0,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Outlined.Keyboard_arrow_up,
                                contentDescription = "Move up",
                                tint = MaterialTheme.colorScheme.outline.copy(alpha = if (index > 0) 0.5f else 0.15f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onMoveDown,
                            enabled = index < totalExercises - 1,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Outlined.Keyboard_arrow_down,
                                contentDescription = "Move down",
                                tint = MaterialTheme.colorScheme.outline.copy(alpha = if (index < totalExercises - 1) 0.5f else 0.15f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (showRest) {
                        IconButton(
                            onClick = onEditRestTimer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Outlined.Timer,
                                contentDescription = "Set rest timer",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onSwap,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Swap_horiz,
                            contentDescription = "Swap exercise",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (onSupersetWithNext != null || onRemoveFromSuperset != null) {
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { expanded = true }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = MaterialSymbols.Outlined.More_vert,
                                    contentDescription = "Exercise actions",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                onSupersetWithNext?.let { join ->
                                    DropdownMenuItem(text = { Text("Superset with next") }, onClick = { expanded = false; join() })
                                }
                                onRemoveFromSuperset?.let { leave ->
                                    DropdownMenuItem(text = { Text("Remove from superset") }, onClick = { expanded = false; leave() })
                                }
                            }
                        }
                    }
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Close,
                            contentDescription = "Remove",
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

                Spacer(modifier = Modifier.height(8.dp))

                // Set column headers - must match set row layout exactly
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 32.dp)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Set",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(48.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Reps",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Spacer(modifier = Modifier.width(48.dp))
                }

                // Set rows
                exerciseInTemplate.setTargets.forEachIndexed { setIndex, setTarget ->
                    val normalSetNumber = exerciseInTemplate.setTargets
                        .take(setIndex + 1)
                        .count { it.setType == SetType.Normal }
                    val displayLabel = when (setTarget.setType) {
                        SetType.Normal -> normalSetNumber.toString()
                        SetType.Warmup -> "W"
                        SetType.Drop -> "D"
                        SetType.Failure -> "F"
                        SetType.PR -> "PR"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        var typeExpanded by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .height(48.dp)
                                .semantics {
                                    contentDescription = "Set $displayLabel, select type"
                                    role = Role.Button
                                }
                                .clickable { typeExpanded = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            SetTypeBadge(
                                setType = setTarget.setType,
                                onClick = { typeExpanded = true },
                                displayLabel = displayLabel,
                            )
                        }
                        if (typeExpanded) {
                            SetTypeBottomSheet(
                                currentType = setTarget.setType,
                                regularSetLabel = displayLabel,
                                onSelect = { option ->
                                    onUpdateSetType(setIndex, option)
                                    typeExpanded = false
                                },
                                onDismiss = { typeExpanded = false },
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            val repsText = setTarget.targetReps?.toString() ?: ""
                            var localReps by remember(repsText) { mutableStateOf(repsText) }
                            BasicTextField(
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface),
                                value = localReps,
                                onValueChange = { newValue ->
                                    if (newValue.isEmpty() || newValue.all { it.isDigit() }) {
                                        localReps = newValue
                                        onUpdateSetReps(setIndex, newValue.toIntOrNull())
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                decorationBox = { innerTextField ->
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        innerTextField()
                                    }
                                },
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = { onRemoveSet(setIndex) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Outlined.Delete,
                                contentDescription = "Delete set",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                AddSetButton(
                    onClick = onAddSet,
                    modifier = Modifier.padding(top = 4.dp),
                )

                if (exerciseInTemplate.exercise.load != ExerciseLoad.BODYWEIGHT) ProgressionControls(
                    exercise = exerciseInTemplate,
                    onTypeChanged = onUpdateProgressionType,
                    onValuesChanged = onUpdateProgression,
                )
            }
        }
    }

@Composable
private fun ProgressionControls(
    exercise: ExerciseInTemplate,
    onTypeChanged: (ProgressionType) -> Unit,
    onValuesChanged: (minReps: Int?, maxReps: Int?, incrementKg: Double?, percentage: Double?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .testTag("progression-controls"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Progression",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Box {
                TextButton(
                    onClick = { expanded = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = when (exercise.progressionType) {
                            ProgressionType.NONE -> "None"
                            ProgressionType.DOUBLE_PROGRESSION -> "Double"
                            ProgressionType.PERCENTAGE -> "Percent"
                        },
                        fontSize = 12.sp,
                    )
                }
                if (expanded) {
                    ChoiceBottomSheet(
                        title = "Progression",
                        options = ProgressionType.entries.map { type ->
                            ChoiceBottomSheetOption(type, when (type) {
                                ProgressionType.NONE -> "None"
                                ProgressionType.DOUBLE_PROGRESSION -> "Double progression"
                                ProgressionType.PERCENTAGE -> "Percentage"
                            })
                        },
                        selected = exercise.progressionType,
                        onSelect = { type -> onTypeChanged(type); expanded = false },
                        onDismiss = { expanded = false },
                    )
                }
            }
        }

        when (exercise.progressionType) {
            ProgressionType.NONE -> Unit
            ProgressionType.DOUBLE_PROGRESSION -> {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProgressionNumberField(
                        label = "Min reps",
                        value = exercise.progressionMinReps?.toString().orEmpty(),
                        onValueChange = { value -> onValuesChanged(value.toIntOrNull()?.takeIf { it > 0 }, null, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    ProgressionNumberField(
                        label = "Max reps",
                        value = exercise.progressionMaxReps?.toString().orEmpty(),
                        onValueChange = { value -> onValuesChanged(null, value.toIntOrNull()?.takeIf { it > 0 }, null, null) },
                        modifier = Modifier.weight(1f),
                    )
                    ProgressionNumberField(
                        label = "Step kg",
                        value = exercise.progressionIncrementKg?.toString().orEmpty(),
                        onValueChange = { value -> onValuesChanged(null, null, value.toDoubleOrNull()?.takeIf { it > 0.0 }, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            ProgressionType.PERCENTAGE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProgressionNumberField(
                        label = "Percent",
                        value = exercise.progressionPercentage?.toString().orEmpty(),
                        onValueChange = { value -> onValuesChanged(null, null, null, value.toDoubleOrNull()?.takeIf { it > 0.0 }) },
                        modifier = Modifier.weight(1f),
                    )
                    ProgressionNumberField(
                        label = "Step kg",
                        value = exercise.progressionIncrementKg?.toString().orEmpty(),
                        onValueChange = { value -> onValuesChanged(null, null, value.toDoubleOrNull()?.takeIf { it > 0.0 }, null) },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ProgressionNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var localValue by remember(value) { mutableStateOf(value) }
    BasicTextField(
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface),
        value = localValue,
        onValueChange = { newValue ->
            if (newValue.isEmpty() || newValue.all { it.isDigit() || it == '.' }) {
                localValue = newValue
                onValueChange(newValue)
            }
        },
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        ),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        decorationBox = { innerTextField ->
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                    innerTextField()
                }
            }
        },
    )
}
