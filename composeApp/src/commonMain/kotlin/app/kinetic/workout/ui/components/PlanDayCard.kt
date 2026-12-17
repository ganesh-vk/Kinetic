package app.kinetic.workout.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.WorkoutPlanDay
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.More_vert
import com.composables.icons.materialsymbols.outlined.Play_arrow

private const val WEEKDAY_ABBREVIATION_LENGTH = 3
@Composable
internal fun PlanDayCard(
    day: WorkoutPlanDay,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    isHighlighted: Boolean,
    scheduledWeekday: Int?,
    orderedWeekdays: List<Int>,
    onScheduledWeekdayChange: (Int) -> Unit,
) {
    var showWeekdayPicker by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val title = day.template?.name ?: day.label ?: "Workout ${day.dayNumber}"
    val weekday = scheduledWeekday?.let(::weekdayLabel)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).clip(MaterialTheme.shapes.small)
            .background(if (isHighlighted) colors.surfaceContainerHigh else colors.surfaceContainer)
            .clickable(role = Role.Button, onClickLabel = "Edit workout", onClick = onEdit)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(role = Role.Button, onClickLabel = "Change expected day: ${weekday ?: "unscheduled"}") {
                    showWeekdayPicker = true
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                weekday?.take(WEEKDAY_ABBREVIATION_LENGTH)?.uppercase() ?: "—",
                style = MaterialTheme.typography.labelMedium,
                color = if (isHighlighted) colors.primary else colors.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (isHighlighted) Text("Up next", style = MaterialTheme.typography.labelSmall, color = colors.primary)
            }
            day.template?.let { template ->
                val duration = template.estimatedDuration?.let { " · ~${it.inWholeMinutes} min" }.orEmpty()
                Text("${template.exercises.size} ex$duration", style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
        IconButton(onClick = onStart, modifier = Modifier.size(48.dp)) {
            Box(
                Modifier.size(36.dp).background(
                    if (isHighlighted) colors.primary else colors.surfaceContainerHighest,
                    CircleShape,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MaterialSymbols.Outlined.Play_arrow, contentDescription = "Start $title", modifier = Modifier.size(20.dp),
                    tint = if (isHighlighted) colors.onPrimary else colors.onSurface)
            }
        }
        Box {
            IconButton(onClick = { showOptions = true }, modifier = Modifier.size(48.dp)) {
                Icon(MaterialSymbols.Outlined.More_vert, contentDescription = "Options for $title")
            }
            DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                DropdownMenuItem(text = { Text("Remove") }, onClick = { showOptions = false; onRemove() })
            }
        }
    }
    if (showWeekdayPicker) {
        ChoiceBottomSheet(
            title = "Expected day",
            options = orderedWeekdays.map { ChoiceBottomSheetOption(it, weekdayLabel(it)) },
            selected = scheduledWeekday,
            onSelect = { selected ->
                showWeekdayPicker = false
                onScheduledWeekdayChange(selected)
            },
            onDismiss = { showWeekdayPicker = false },
        )
    }
}

private fun weekdayLabel(isoWeekday: Int): String = listOf(
    "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
).getOrElse(isoWeekday - 1) { "Unscheduled" }
