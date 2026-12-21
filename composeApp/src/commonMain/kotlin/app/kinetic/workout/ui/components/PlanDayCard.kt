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

@Composable
internal fun PlanDayCard(
    day: WorkoutPlanDay,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    isHighlighted: Boolean,
) {
    var showOptions by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val title = day.template?.name ?: day.label ?: "Workout ${day.dayNumber}"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).clip(MaterialTheme.shapes.small)
            .background(if (isHighlighted) colors.surfaceContainerHigh else colors.surfaceContainer)
            .clickable(role = Role.Button, onClickLabel = "Edit workout", onClick = onEdit)
            .padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
}
