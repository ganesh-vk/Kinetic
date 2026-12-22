package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.assistant.ExercisePreview
import app.kinetic.workout.assistant.RoutinePreview
import app.kinetic.workout.assistant.WorkoutPreview
import app.kinetic.workout.presentation.data.formatMuscleGroupName
import app.kinetic.workout.ui.components.BodyFigure
import app.kinetic.workout.ui.components.BodyHeatmapView
import app.kinetic.workout.ui.components.formatRestPillDuration

private const val MAX_STRIP_WEEKS = 26
private const val MIN_COLUMNS_WIDTH = 264

private val TextStyle.tabular: TextStyle get() = copy(fontFeatureSettings = "tnum")

/** Everything a new routine would save, with the muscles each workout trains. */
@Composable
internal fun RoutineApprovalContent(title: String?, name: String, routine: RoutinePreview) {
    RoutineHeader(title, name, routine)
    RoutineSchedule(routine)
    BoxWithConstraints {
        val stacked = maxWidth < MIN_COLUMNS_WIDTH.dp * LocalDensity.current.fontScale
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            routine.workouts.forEach { workout -> WorkoutItem(workout, stacked) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineHeader(title: String?, name: String, routine: RoutinePreview) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
            heading()
        },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            title?.let { Text(text = it, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant) }
            if (routine.becomesActive) {
                Text(text = "Becomes active", style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
            }
        }
        Text(text = name, style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
    }
    routine.description?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineSchedule(routine: RoutinePreview) {
    val scheme = MaterialTheme.colorScheme
    val every = routine.deloadEveryWeeks
    val deloads = when {
        every != null -> "Deload every ${weekCount(every)}"
        routine.deloadWeeks.isEmpty() -> null
        else -> "Deload week ${routine.deloadWeeks.sorted().joinToString()}"
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        routine.weeks?.takeIf { it <= MAX_STRIP_WEEKS }?.let { weeks ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (week in 1..weeks) {
                    val deload = week in routine.deloadWeeks || every != null && week % every == 0
                    Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(if (deload) scheme.tertiary else scheme.outline))
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = routine.weeks?.let(::weekCount) ?: "No end",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
                modifier = Modifier.padding(end = 16.dp),
            )
            deloads?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = scheme.tertiary) }
        }
    }
}

private fun weekCount(weeks: Int): String = if (weeks == 1) "1 week" else "$weeks weeks"

@Composable
private fun WorkoutItem(workout: WorkoutPreview, stacked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = scheme.surfaceContainerHigh) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WorkoutMuscles(workout, stacked)
            workout.description?.let {
                Text(text = it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (!stacked) ExerciseColumnLabels()
            workout.exercises.forEach { exercise -> ExerciseItem(exercise, stacked) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutMuscles(workout: WorkoutPreview, stacked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = if (stacked) Modifier.fillMaxWidth() else Modifier.weight(1f).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = workout.name,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                workout.muscleSets.entries.sortedByDescending { it.value }.forEach { (muscle, sets) ->
                    Text(
                        text = "${formatMuscleGroupName(muscle)} · ${if (sets == 1) "1 set" else "$sets sets"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
        workout.heatScores.values.maxOrNull()?.let { highest ->
            BodyHeatmapView.entries.forEach { view ->
                BodyFigure(
                    view = view,
                    heatScores = workout.heatScores,
                    maxScore = highest.coerceAtLeast(1.0),
                    showLabel = false,
                    modifier = Modifier.width(52.dp).height(92.dp),
                )
            }
        }
    }
}

/** Hidden from screen readers, which hear each value with its own label. */
@Composable
private fun ExerciseColumnLabels() {
    val style = MaterialTheme.typography.labelMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = Modifier.clearAndSetSemantics {}) {
        Text(text = "Exercise", style = style, color = color, modifier = Modifier.weight(1f))
        Text(text = "Sets", style = style, color = color)
        Text(text = "Rest", style = style, color = color, textAlign = TextAlign.End, modifier = Modifier.restColumn())
    }
}

@Composable
private fun ExerciseItem(exercise: ExercisePreview, stacked: Boolean) {
    val typography = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val rest = formatRestPillDuration(exercise.restSeconds)
    val spoken = listOfNotNull("${exercise.name}: ${exercise.sets}", "Rest ${exercise.restSeconds} s", exercise.extra).joinToString(" · ")
    Row(modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = exercise.name, style = typography.bodyMedium, color = scheme.onSurface)
            if (stacked) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(text = exercise.sets, style = typography.titleSmall.tabular, color = scheme.onSurface)
                    Text(text = "Rest $rest", style = typography.bodyMedium.tabular, color = scheme.onSurfaceVariant)
                }
            }
            exercise.extra?.let { Text(text = it, style = typography.bodySmall, color = scheme.onSurfaceVariant) }
        }
        if (!stacked) {
            Text(
                text = exercise.sets,
                style = typography.titleSmall.tabular,
                color = scheme.onSurface,
                modifier = Modifier.padding(start = 12.dp),
            )
            Text(
                text = rest,
                style = typography.bodyMedium.tabular,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.restColumn(),
            )
        }
    }
}

@Composable
private fun Modifier.restColumn(): Modifier = width(with(LocalDensity.current) { 44.sp.toDp() })
