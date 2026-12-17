package app.kinetic.workout.ui.components

import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.searchExercises
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Search
import com.composables.icons.materialsymbols.outlinedfilled.Close
import org.jetbrains.compose.resources.stringResource
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.add_exercise_title
import kinetic.composeapp.generated.resources.close
import kinetic.composeapp.generated.resources.search_exercises
import kinetic.composeapp.generated.resources.clear_search
import kinetic.composeapp.generated.resources.no_exercises_found
import kinetic.composeapp.generated.resources.create_new_exercise
import kinetic.composeapp.generated.resources.filter_all
import kinetic.composeapp.generated.resources.filter_chest
import kinetic.composeapp.generated.resources.filter_back
import kinetic.composeapp.generated.resources.filter_lats
import kinetic.composeapp.generated.resources.filter_shoulders
import kinetic.composeapp.generated.resources.filter_biceps
import kinetic.composeapp.generated.resources.filter_triceps
import kinetic.composeapp.generated.resources.filter_quads
import kinetic.composeapp.generated.resources.filter_hamstrings
import kinetic.composeapp.generated.resources.filter_glutes
import kinetic.composeapp.generated.resources.filter_calves
import kinetic.composeapp.generated.resources.filter_abs
import kinetic.composeapp.generated.resources.filter_full_body
import kinetic.composeapp.generated.resources.filter_adductors
import kinetic.composeapp.generated.resources.filter_hip_flexors
import kinetic.composeapp.generated.resources.filter_tibialis_anterior

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerSheet(
    exercises: List<Exercise>,
    onDismiss: () -> Unit,
    onExerciseSelected: (String) -> Unit,
    onCreateExercise: () -> Unit,
    replacing: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var selectedMuscleGroup by remember { mutableStateOf<MuscleGroup?>(null) }

    val showChips = searchQuery.isBlank()

    // Search and filter logic
    val filtered = remember(searchQuery, selectedMuscleGroup, exercises) {
        filterPickerExercises(exercises, searchQuery, selectedMuscleGroup)
    }
    val grouped = remember(filtered) { filtered.groupBy { it.primaryMuscleGroup } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (replacing) "Replace exercise" else stringResource(Res.string.add_exercise_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = MaterialSymbols.OutlinedFilled.Close,
                        contentDescription = stringResource(Res.string.close),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Search Bar
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(Res.string.search_exercises), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                leadingIcon = {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = MaterialSymbols.OutlinedFilled.Close,
                                contentDescription = stringResource(Res.string.clear_search),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = KineticTextFieldDefaults.shape,
                colors = KineticTextFieldDefaults.colors(),
            )

            Spacer(Modifier.height(12.dp))

            // Muscle Group Chips (Hidden when searching)
            if (showChips) {
                val chips = listOf(
                    null to stringResource(Res.string.filter_all),
                    MuscleGroup.CHEST to stringResource(Res.string.filter_chest),
                    MuscleGroup.BACK to stringResource(Res.string.filter_back),
                    MuscleGroup.LATS to stringResource(Res.string.filter_lats),
                    MuscleGroup.SHOULDERS to stringResource(Res.string.filter_shoulders),
                    MuscleGroup.BICEPS to stringResource(Res.string.filter_biceps),
                    MuscleGroup.TRICEPS to stringResource(Res.string.filter_triceps),
                    MuscleGroup.QUADS to stringResource(Res.string.filter_quads),
                    MuscleGroup.HAMSTRINGS to stringResource(Res.string.filter_hamstrings),
                    MuscleGroup.GLUTES to stringResource(Res.string.filter_glutes),
                    MuscleGroup.CALVES to stringResource(Res.string.filter_calves),
                    MuscleGroup.ABS to stringResource(Res.string.filter_abs),
                    MuscleGroup.FULL_BODY to stringResource(Res.string.filter_full_body),
                    MuscleGroup.ADDUCTORS to stringResource(Res.string.filter_adductors),
                    MuscleGroup.HIP_FLEXORS to stringResource(Res.string.filter_hip_flexors),
                    MuscleGroup.TIBIALIS_ANTERIOR to stringResource(Res.string.filter_tibialis_anterior),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    chips.forEach { (muscle, label) ->
                        val isSelected = selectedMuscleGroup == muscle
                        FilterChipCustom(
                            text = label,
                            selected = isSelected,
                            onClick = { selectedMuscleGroup = muscle }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            // Exercise List
            Box(modifier = Modifier.weight(1f)) {
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(Res.string.no_exercises_found),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (selectedMuscleGroup == null && searchQuery.isBlank()) {
                            // Grouped by Muscle Group when "All" and not searching
                            grouped.forEach { (muscleGroup, groupExercises) ->
                                item(key = "header-${muscleGroup?.name ?: "OTHER"}", contentType = "header") {
                                    val groupHeader = (muscleGroup?.name ?: "OTHER")
                                        .lowercase().replace('_', ' ').replaceFirstChar(Char::titlecase)
                                    Text(
                                        text = groupHeader,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                                items(groupExercises, key = { it.id }, contentType = { "exercise" }) { exercise ->
                                    ExerciseRow(
                                        exercise = exercise,
                                        onClick = {
                                            onExerciseSelected(exercise.id)
                                            onDismiss()
                                        }
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                                        modifier = Modifier.padding(start = 48.dp)
                                    )
                                }
                            }
                        } else {
                            // Flat list when filtered
                            items(filtered, key = { it.id }, contentType = { "exercise" }) { exercise ->
                                ExerciseRow(
                                    exercise = exercise,
                                    onClick = {
                                        onExerciseSelected(exercise.id)
                                        onDismiss()
                                    }
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                                    modifier = Modifier.padding(start = 48.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Section: Create New Exercise
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onCreateExercise)
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(Res.string.create_new_exercise),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FilterChipCustom(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val backgroundColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val textColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ExerciseRow(
    exercise: Exercise,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExerciseMuscleIllustration(exercise.primaryMuscleGroup)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                exercise.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            exercisePickerSubtitle(exercise)?.let { equipmentText ->
                Text(
                    equipmentText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = MaterialSymbols.Outlined.Chevron_right,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

// Muscle chips are hidden while searching, so a search covers every exercise.
internal fun filterPickerExercises(
    exercises: List<Exercise>,
    searchQuery: String,
    selectedMuscleGroup: MuscleGroup?,
): List<Exercise> {
    val list = if (selectedMuscleGroup != null && searchQuery.isBlank()) {
        exercises.filter { it.primaryMuscleGroup == selectedMuscleGroup }
    } else {
        exercises
    }
    return searchExercises(list, searchQuery)
}

internal fun exercisePickerSubtitle(exercise: Exercise): String? =
    exercise.equipment
        .asSequence()
        .filterNot { it == Equipment.NONE }
        .map { it.name.lowercase().replace('_', ' ').replaceFirstChar(Char::titlecase) }
        .firstOrNull { equipment -> !exercise.name.contains(equipment, ignoreCase = true) }

@Composable
internal fun getMuscleGroupColor(muscle: MuscleGroup?): Color {
    return when (muscle) {
        MuscleGroup.CHEST -> paletteColor(PaletteSlot.Red)
        MuscleGroup.BACK, MuscleGroup.LATS -> paletteColor(PaletteSlot.Blue)
        MuscleGroup.SHOULDERS -> paletteColor(PaletteSlot.Yellow)
        MuscleGroup.BICEPS -> paletteColor(PaletteSlot.Green)
        MuscleGroup.TRICEPS -> paletteColor(PaletteSlot.BrightYellow)
        MuscleGroup.QUADS -> paletteColor(PaletteSlot.Magenta)
        MuscleGroup.HAMSTRINGS -> paletteColor(PaletteSlot.Cyan)
        MuscleGroup.GLUTES -> paletteColor(PaletteSlot.BrightBlue)
        MuscleGroup.CALVES -> paletteColor(PaletteSlot.BrightMagenta)
        MuscleGroup.ADDUCTORS -> paletteColor(PaletteSlot.Magenta)
        MuscleGroup.HIP_FLEXORS -> paletteColor(PaletteSlot.BrightBlue)
        MuscleGroup.TIBIALIS_ANTERIOR -> paletteColor(PaletteSlot.BrightMagenta)
        MuscleGroup.ABS -> paletteColor(PaletteSlot.BrightCyan)
        MuscleGroup.FULL_BODY -> paletteColor(PaletteSlot.Yellow)
        else -> paletteColor(PaletteSlot.BrightBlack)
    }
}
