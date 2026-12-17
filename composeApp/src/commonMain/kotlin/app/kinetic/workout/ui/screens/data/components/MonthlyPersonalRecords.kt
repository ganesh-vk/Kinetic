@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.screens.data.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordAchievement
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.presentation.data.ExercisePersonalRecordGroup
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Chevron_right


@Composable
fun MonthlyPersonalRecords(
    exercisePRGroups: List<ExercisePersonalRecordGroup>,
    totalPRCount: Int,
    weightUnit: WeightUnit,
    onNavigateToExerciseStats: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    DataSection(title = "Personal records", modifier = modifier) {
        Text(
            text = buildAnnotatedString {
                append(totalPRCount.toString())
                withStyle(MaterialTheme.typography.bodyMedium.toSpanStyle().copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )) {
                    append(" new PRs")
                }
            },
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (exercisePRGroups.isEmpty()) {
            Text(
                text = "No new personal records this month",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                exercisePRGroups.forEachIndexed { index, group ->
                    if (index > 0) {
                        HorizontalDivider(color = DataVisualStyle.grid)
                    }
                    ExercisePRItem(
                        group = group,
                        weightUnit = weightUnit,
                        onClick = { onNavigateToExerciseStats(group.exerciseId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExercisePRItem(
    group: ExercisePersonalRecordGroup,
    weightUnit: WeightUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = group.exerciseName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            group.primaryMuscleGroup?.let { muscle ->
                val muscleName = muscle.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                Text(
                    text = muscleName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val dimensions = group.achievements.flatMap { it.dimensions }.toSet()
            dimensions.forEach { dim ->
                val value = formatDimensionValue(dim, group.achievements, weightUnit)
                if (value != null) {
                    RecordDimension(dim, value)
                }
            }
        }

        Icon(
            imageVector = MaterialSymbols.Outlined.Chevron_right,
            contentDescription = "View exercise details",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun RecordDimension(dimension: PersonalRecordDimension, value: String) {
    val label = when (dimension) {
        PersonalRecordDimension.WEIGHT -> "Weight"
        PersonalRecordDimension.ESTIMATED_ONE_REP_MAX -> "1RM"
        PersonalRecordDimension.SET_VOLUME -> "Volume"
    }
    FlowRow(
        // Not a merge boundary, so the value stays part of the clickable record row.
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = "$label: $value"
        },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun formatDimensionValue(
    dimension: PersonalRecordDimension,
    achievements: List<PersonalRecordAchievement>,
    weightUnit: WeightUnit,
): String? {
    val unit = weightUnitLabel(weightUnit)
    return when (dimension) {
        PersonalRecordDimension.WEIGHT -> {
            val maxWeight = achievements.filter { PersonalRecordDimension.WEIGHT in it.dimensions }
                .mapNotNull { it.set.weightKg }
                .maxOrNull() ?: return null
            val display = maxWeight.kgToDisplay(weightUnit)
            "$display $unit"
        }
        PersonalRecordDimension.ESTIMATED_ONE_REP_MAX -> {
            val max1rm = achievements.filter { PersonalRecordDimension.ESTIMATED_ONE_REP_MAX in it.dimensions }
                .mapNotNull { it.estimatedOneRepMaxKg }
                .maxOrNull() ?: return null
            val display = max1rm.kgToDisplay(weightUnit)
            "$display $unit"
        }
        PersonalRecordDimension.SET_VOLUME -> {
            val maxVol = achievements.filter { PersonalRecordDimension.SET_VOLUME in it.dimensions }
                .map { it.setVolumeKg }
                .maxOrNull() ?: return null
            val display = maxVol.kgToDisplay(weightUnit)
            "$display $unit"
        }
    }
}
