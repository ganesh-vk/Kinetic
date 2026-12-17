package app.kinetic.workout.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.TextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MechanicsType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.ExerciseLoad
import app.kinetic.workout.domain.model.load
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Arrow_back
import com.composables.icons.materialsymbols.outlined.Chevron_right
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.jetbrains.compose.resources.stringResource
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.create_exercise_title
import kinetic.composeapp.generated.resources.edit_exercise_title
import kinetic.composeapp.generated.resources.save
import kinetic.composeapp.generated.resources.exercise_name_label
import kinetic.composeapp.generated.resources.exercise_name_placeholder
import kinetic.composeapp.generated.resources.exercise_description_label
import kinetic.composeapp.generated.resources.exercise_description_placeholder
import kinetic.composeapp.generated.resources.default_rest_seconds_label
import kinetic.composeapp.generated.resources.category_label
import kinetic.composeapp.generated.resources.clear
import kinetic.composeapp.generated.resources.equipment_label
import kinetic.composeapp.generated.resources.primary_muscle_label
import kinetic.composeapp.generated.resources.secondary_muscle_label
import kinetic.composeapp.generated.resources.mechanics_type_label
import kinetic.composeapp.generated.resources.force_type_label
import kinetic.composeapp.generated.resources.select
import kinetic.composeapp.generated.resources.optional
import kinetic.composeapp.generated.resources.exercise_name_required
import kinetic.composeapp.generated.resources.default_rest_seconds_invalid
import kinetic.composeapp.generated.resources.validation_error
import kinetic.composeapp.generated.resources.ok
import kinetic.composeapp.generated.resources.cancel
import kinetic.composeapp.generated.resources.done

private fun <T : Enum<T>> enumDisplayName(value: T): String =
    value.name.lowercase().replaceFirstChar(Char::titlecase).replace("_", " ")

internal data class ExerciseFormDefaults(
    val selectedEquipment: Set<Equipment>,
    val primaryMuscleGroup: MuscleGroup?,
    val secondaryMuscleGroups: Set<MuscleGroup>,
    val mechanicsType: MechanicsType?,
    val forceType: ForceType?,
    val weightUnitOverride: WeightUnit?,
    val trackingType: ExerciseTrackingType = ExerciseTrackingType.WEIGHT_REPS,
)

internal fun exerciseFormDefaults(initialExercise: Exercise?): ExerciseFormDefaults =
    ExerciseFormDefaults(
        trackingType = initialExercise?.trackingType ?: ExerciseTrackingType.WEIGHT_REPS,
        selectedEquipment = initialExercise?.equipment ?: emptySet(),
        primaryMuscleGroup = initialExercise?.primaryMuscleGroup,
        secondaryMuscleGroups = initialExercise?.secondaryMuscleGroups ?: emptySet(),
        mechanicsType = initialExercise?.mechanicsType,
        forceType = initialExercise?.forceType,
        weightUnitOverride = initialExercise?.weightUnitOverride,
    )

@Suppress("LongParameterList")
internal fun exerciseFromForm(
    base: Exercise,
    name: String,
    description: String,
    defaultRestSeconds: Int,
    category: ExerciseCategory,
    selectedEquipment: Set<Equipment>,
    primaryMuscleGroup: MuscleGroup?,
    secondaryMuscleGroups: Set<MuscleGroup>,
    mechanicsType: MechanicsType?,
    forceType: ForceType?,
    updatedAt: Instant,
    weightUnitOverride: WeightUnit? = base.weightUnitOverride,
    trackingType: ExerciseTrackingType = base.trackingType,
): Exercise = base.copy(
    name = name.trim(),
    description = description.trim().ifBlank { null },
    defaultRestSeconds = defaultRestSeconds,
    category = category,
    equipment = selectedEquipment,
    primaryMuscleGroup = primaryMuscleGroup,
    secondaryMuscleGroups = secondaryMuscleGroups,
    mechanicsType = mechanicsType,
    forceType = forceType,
    weightUnitOverride = weightUnitOverride.takeUnless { trackingType == ExerciseTrackingType.DURATION },
    updatedAt = updatedAt,
    trackingType = trackingType,
)

/** True when saving [edited] would store something different from what the form opened with. */
internal fun exerciseFormChanged(initialExercise: Exercise?, edited: Exercise): Boolean {
    val base = initialExercise ?: Exercise(id = edited.id, name = "", createdAt = edited.createdAt)
    val original = exerciseFromForm(
        base = base,
        name = base.name,
        description = base.description.orEmpty(),
        defaultRestSeconds = base.defaultRestSeconds,
        category = base.category,
        selectedEquipment = base.equipment,
        primaryMuscleGroup = base.primaryMuscleGroup,
        secondaryMuscleGroups = base.secondaryMuscleGroups,
        mechanicsType = base.mechanicsType,
        forceType = base.forceType,
        updatedAt = edited.updatedAt,
    )
    return edited != original
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalUuidApi::class)
@Composable
fun CreateExerciseSheet(
    onDismiss: () -> Unit,
    onSaved: (Exercise) -> Unit,
) {
    ExerciseFormSheet(
        title = stringResource(Res.string.create_exercise_title),
        initialExercise = null,
        onDismiss = onDismiss,
        onSaved = onSaved,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditExerciseSheet(
    exercise: Exercise,
    onDismiss: () -> Unit,
    onSaved: (Exercise) -> Unit,
) {
    ExerciseFormSheet(
        title = stringResource(Res.string.edit_exercise_title),
        initialExercise = exercise,
        onDismiss = onDismiss,
        onSaved = onSaved,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalUuidApi::class)
@Composable
private fun ExerciseFormSheet(
    title: String,
    initialExercise: Exercise?,
    onDismiss: () -> Unit,
    onSaved: (Exercise) -> Unit,
) {
    var showExitConfirmation by remember { mutableStateOf(false) }
    val formDefaults = exerciseFormDefaults(initialExercise)

    var name by remember { mutableStateOf(initialExercise?.name ?: "") }
    var description by remember { mutableStateOf(initialExercise?.description.orEmpty()) }
    var defaultRestSeconds by remember { mutableStateOf((initialExercise?.defaultRestSeconds ?: 90).toString()) }
    var category by remember { mutableStateOf(initialExercise?.category ?: ExerciseCategory.STRENGTH) }
    val selectedEquipment = remember {
        mutableStateListOf<Equipment>().apply { addAll(formDefaults.selectedEquipment) }
    }
    var primaryMuscle by remember { mutableStateOf(formDefaults.primaryMuscleGroup) }
    val secondaryMuscles = remember {
        mutableStateListOf<MuscleGroup>().apply {
            addAll(formDefaults.secondaryMuscleGroups)
        }
    }
    var mechanicsType by remember { mutableStateOf(formDefaults.mechanicsType) }
    var forceType by remember { mutableStateOf(formDefaults.forceType) }
    var trackingType by remember { mutableStateOf(formDefaults.trackingType) }
    var weightUnitOverride by remember { mutableStateOf(formDefaults.weightUnitOverride) }
    var showError by remember { mutableStateOf<String?>(null) }
    val bodyweightOnly = (initialExercise ?: Exercise("", name))
        .copy(equipment = selectedEquipment.toSet(), trackingType = trackingType).load == ExerciseLoad.BODYWEIGHT

    fun buildExercise(): Exercise {
        val now = Clock.System.now()
        val base = initialExercise ?: Exercise(id = Uuid.random().toString(), name = "", createdAt = now)
        return exerciseFromForm(
            base = base,
            name = name,
            description = description,
            defaultRestSeconds = defaultRestSeconds.toInt(),
            category = category,
            selectedEquipment = selectedEquipment.toSet(),
            primaryMuscleGroup = primaryMuscle,
            secondaryMuscleGroups = secondaryMuscles.toSet(),
            mechanicsType = mechanicsType,
            forceType = forceType,
            updatedAt = now,
            weightUnitOverride = weightUnitOverride,
            trackingType = trackingType,
        )
    }

    // An unparseable rest value cannot match the saved number, so it counts as a change.
    fun hasChanges(): Boolean =
        defaultRestSeconds.toIntOrNull()?.let { exerciseFormChanged(initialExercise, buildExercise()) } ?: true

    val currentHasChanges by rememberUpdatedState(::hasChanges)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            // Swipe-down, scrim taps and system back all ask to hide the sheet; hold it while edits are unsaved.
            if (target == SheetValue.Hidden && currentHasChanges()) {
                showExitConfirmation = true
                false
            } else {
                true
            }
        },
    )

    fun requestDismiss() {
        if (hasChanges()) showExitConfirmation = true else onDismiss()
    }

    val nameRequiredError = stringResource(Res.string.exercise_name_required)
    val invalidDefaultRestError = stringResource(Res.string.default_rest_seconds_invalid)

    fun handleSave() {
        if (name.isBlank()) {
            showError = nameRequiredError
            return
        }
        if (defaultRestSeconds.toIntOrNull() == null) {
            showError = invalidDefaultRestError
            return
        }
        onSaved(buildExercise())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { requestDismiss() }) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Arrow_back,
                        contentDescription = "Back",
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { handleSave() }) {
                    Text(stringResource(Res.string.save), fontWeight = FontWeight.SemiBold)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(16.dp))

                TextField(
                    value = name,
                    onValueChange = { name = it; showError = null },
                    label = { Text(stringResource(Res.string.exercise_name_label)) },
                    placeholder = { Text(stringResource(Res.string.exercise_name_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.colors(),
                )

                Spacer(Modifier.height(12.dp))

                TextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(Res.string.exercise_description_label)) },
                    placeholder = { Text(stringResource(Res.string.exercise_description_placeholder)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.colors(),
                )

                Spacer(Modifier.height(12.dp))

                TextField(
                    value = defaultRestSeconds,
                    onValueChange = { defaultRestSeconds = it.filter(Char::isDigit); showError = null },
                    label = { Text(stringResource(Res.string.default_rest_seconds_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.colors(),
                )

                Spacer(Modifier.height(8.dp))

                EnumPickerRow(
                    label = stringResource(Res.string.category_label),
                    value = enumDisplayName(category),
                    options = ExerciseCategory.entries.toList(),
                    displayMapper = ::enumDisplayName,
                    selected = category,
                    onSelected = { category = it },
                )

                MultiSelectPickerRow(
                    label = stringResource(Res.string.equipment_label),
                    selectedValues = selectedEquipment.toSet(),
                    options = Equipment.entries.toList(),
                    displayMapper = ::enumDisplayName,
                    onValuesChanged = {
                        selectedEquipment.clear()
                        selectedEquipment.addAll(it)
                    },
                )

                if (primaryMuscle != null || secondaryMuscles.isNotEmpty()) {
                    ExerciseMuscleMap(primaryMuscle, secondaryMuscles.toSet(), Modifier.fillMaxWidth().height(148.dp))
                }
                EnumPickerRow(
                    label = stringResource(Res.string.primary_muscle_label),
                    value = primaryMuscle?.let(::enumDisplayName) ?: stringResource(Res.string.select),
                    options = MuscleGroupPickerOrder,
                    displayMapper = ::enumDisplayName,
                    selected = primaryMuscle,
                    onSelected = { primaryMuscle = it },
                    onClear = { primaryMuscle = null },
                )

                MultiSelectPickerRow(
                    label = stringResource(Res.string.secondary_muscle_label),
                    hint = stringResource(Res.string.optional),
                    selectedValues = secondaryMuscles.toSet(),
                    options = MuscleGroupPickerOrder,
                    displayMapper = ::enumDisplayName,
                    onValuesChanged = {
                        secondaryMuscles.clear()
                        secondaryMuscles.addAll(it)
                    },
                )

                EnumPickerRow(
                    label = stringResource(Res.string.mechanics_type_label),
                    value = mechanicsType?.let(::enumDisplayName) ?: stringResource(Res.string.select),
                    options = MechanicsType.entries.toList(),
                    displayMapper = ::enumDisplayName,
                    selected = mechanicsType,
                    onSelected = { mechanicsType = it },
                    onClear = { mechanicsType = null },
                )

                EnumPickerRow(
                    label = stringResource(Res.string.force_type_label),
                    value = forceType?.let(::enumDisplayName) ?: stringResource(Res.string.select),
                    options = ForceType.entries.toList(),
                    displayMapper = ::enumDisplayName,
                    selected = forceType,
                    onSelected = { forceType = it },
                    onClear = { forceType = null },
                )

                EnumPickerRow(
                    label = "Tracking",
                    value = when (trackingType) {
                        ExerciseTrackingType.WEIGHT_REPS -> if (bodyweightOnly) "Reps" else "Weight & reps"
                        ExerciseTrackingType.DURATION -> "Duration"
                    },
                    options = ExerciseTrackingType.entries.toList(),
                    displayMapper = { type ->
                        when (type) {
                            ExerciseTrackingType.WEIGHT_REPS -> if (bodyweightOnly) "Reps" else "Weight & reps"
                            ExerciseTrackingType.DURATION -> "Duration"
                        }
                    },
                    selected = trackingType,
                    onSelected = {
                        trackingType = it
                        if (it == ExerciseTrackingType.DURATION) weightUnitOverride = null
                    },
                )

                if (trackingType == ExerciseTrackingType.WEIGHT_REPS && !bodyweightOnly) {
                    EnumPickerRow(
                        label = "Weight unit",
                        value = weightUnitOverride?.let(::weightUnitLabel) ?: "Use global",
                        options = WeightUnit.entries.toList(),
                        displayMapper = ::weightUnitLabel,
                        selected = weightUnitOverride,
                        onSelected = { weightUnitOverride = it },
                        onClear = { weightUnitOverride = null },
                        clearLabel = "Use global",
                    )
                }

                Spacer(Modifier.height(32.dp))
            }
        }
    }

    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text("Save changes?") },
            text = { Text("Discarding will lose your unsaved changes.") },
            confirmButton = {
                TextButton(onClick = { showExitConfirmation = false; handleSave() }) { Text(stringResource(Res.string.save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showExitConfirmation = false; onDismiss() }) { Text("Discard") }
                    TextButton(onClick = { showExitConfirmation = false }) { Text(stringResource(Res.string.cancel)) }
                }
            },
        )
    }

    if (showError != null) {
        AlertDialog(
            onDismissRequest = { showError = null },
            title = { Text(stringResource(Res.string.validation_error)) },
            text = { Text(showError ?: "") },
            confirmButton = {
                TextButton(onClick = { showError = null }) { Text(stringResource(Res.string.ok)) }
            },
        )
    }
}

@Composable
private fun <T> EnumPickerRow(
    label: String,
    value: String,
    options: List<T>,
    displayMapper: (T) -> String,
    selected: T?,
    onSelected: (T) -> Unit,
    hint: String? = null,
    onClear: (() -> Unit)? = null,
    clearLabel: String? = null,
) {
    var showPicker by remember { mutableStateOf(false) }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showPicker = true }
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (hint != null) {
                    Text(
                        hint,
                        modifier = Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    value,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
                Icon(
                    imageVector = MaterialSymbols.Outlined.Chevron_right,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp).size(20.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.1f))
    }

    if (showPicker) {
        val pickerOptions: List<ChoiceBottomSheetOption<T?>> = buildList {
            if (onClear != null) {
                add(ChoiceBottomSheetOption(null, clearLabel ?: stringResource(Res.string.clear)))
            }
            options.forEach { option ->
                add(ChoiceBottomSheetOption(option, displayMapper(option)))
            }
        }
        ChoiceBottomSheet(
            title = label,
            options = pickerOptions,
            selected = selected,
            onSelect = { option ->
                if (option == null) onClear?.invoke() else onSelected(option)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun <T : Enum<T>> MultiSelectPickerRow(
    label: String,
    hint: String? = null,
    selectedValues: Set<T>,
    options: List<T>,
    displayMapper: (T) -> String,
    onValuesChanged: (Set<T>) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }

    val displayValue = if (selectedValues.isEmpty()) {
        stringResource(Res.string.select)
    } else {
        selectedValues.joinToString { displayMapper(it) }
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showPicker = true }
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (hint != null) {
                    Text(
                        hint,
                        modifier = Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    displayValue,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
                Icon(
                    imageVector = MaterialSymbols.Outlined.Chevron_right,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp).size(20.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.1f))
    }

    if (showPicker) {
        MultiSelectSheet(
            title = label,
            options = options,
            displayMapper = displayMapper,
            selectedValues = selectedValues,
            onConfirm = { onValuesChanged(it); showPicker = false },
            onDismiss = { showPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> MultiSelectSheet(
    title: String,
    options: List<T>,
    displayMapper: (T) -> String,
    selectedValues: Set<T>,
    onConfirm: (Set<T>) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pendingSelections = remember {
        mutableStateListOf<T>().apply { addAll(selectedValues) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = modifier.fillMaxWidth().heightIn(max = 560.dp)
                .navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier.weight(1f, fill = false).heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                options.forEach { option ->
                    val isChecked = option in pendingSelections
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = isChecked, role = Role.Checkbox) {
                                if (isChecked) pendingSelections.remove(option) else pendingSelections.add(option)
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = null,
                        )
                        Text(
                            displayMapper(option),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.cancel))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onConfirm(pendingSelections.toSet()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.done))
                }
            }
        }
    }
}

/** Related muscles sit together (back with lats, traps and lower back); enum order is storage order. */
internal val MuscleGroupPickerOrder = listOf(
    MuscleGroup.CHEST,
    MuscleGroup.BACK,
    MuscleGroup.LATS,
    MuscleGroup.TRAPS,
    MuscleGroup.LOWER_BACK,
    MuscleGroup.SHOULDERS,
    MuscleGroup.BICEPS,
    MuscleGroup.TRICEPS,
    MuscleGroup.FOREARMS,
    MuscleGroup.ABS,
    MuscleGroup.OBLIQUES,
    MuscleGroup.HIP_FLEXORS,
    MuscleGroup.GLUTES,
    MuscleGroup.QUADS,
    MuscleGroup.HAMSTRINGS,
    MuscleGroup.ADDUCTORS,
    MuscleGroup.CALVES,
    MuscleGroup.TIBIALIS_ANTERIOR,
    MuscleGroup.FULL_BODY,
)
