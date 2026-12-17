package app.kinetic.workout.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.domain.calculateBodyHeatScores
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.WorkoutSession

private const val LONG_STAT_VALUE_LENGTH = 7
private const val MEDIUM_STAT_VALUE_LENGTH = 5

@Composable
fun WorkoutSummaryBar(
    session: WorkoutSession,
    duration: String,
    volume: String,
    totalSets: Int,
    collapsed: Boolean,
    onHeatmapClick: () -> Unit,
    modifier: Modifier = Modifier,
    durationContent: (@Composable (Modifier) -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxWidth().animateContentSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (collapsed) 64.dp else 112.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (durationContent != null) {
                durationContent(Modifier.weight(1f))
            } else {
                SummaryStatItem("Duration", duration, collapsed, Modifier.weight(1f))
            }
            SummaryDivider()
            SummaryStatItem("Volume", volume, collapsed, Modifier.weight(1f))
            if (!collapsed) {
                SummaryDivider()
                SummaryStatItem(
                    label = "Sets",
                    value = totalSets.toString(),
                    collapsed = false,
                    modifier = Modifier.weight(1f),
                )
            }
            SummaryDivider()
            CompactBodyHeatmap(
                session = session,
                modifier = (if (collapsed) Modifier.weight(1f) else Modifier.width(76.dp))
                    .height(if (collapsed) 48.dp else 96.dp)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Open muscle heatmap details",
                        onClick = onHeatmapClick,
                    ),
            )
        }
    }
}

@Composable
private fun SummaryDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(32.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    )
}

@Composable
internal fun SummaryStatItem(
    label: String,
    value: String,
    collapsed: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(2.dp))
        val itemFontSize = when {
            collapsed -> 13.sp
            value.length >= LONG_STAT_VALUE_LENGTH -> 12.sp
            value.length >= MEDIUM_STAT_VALUE_LENGTH -> 14.sp
            else -> 16.sp
        }
        Text(
            text = value,
            fontSize = itemFontSize,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutMuscleDetailsSheet(
    session: WorkoutSession,
    onDismiss: () -> Unit,
    heatmapTitle: String = "Active muscles",
) {
    val setCounts = remember(session) {
        calculateBodyHeatScores(listOf(session))
            .entries
            .sortedWith(compareByDescending<Map.Entry<MuscleGroup, Double>> { it.value }.thenBy { it.key.name })
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Muscle activity",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            BodyHeatmap(session = session, title = heatmapTitle)
            Text(
                text = "Sets by muscle",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (setCounts.isEmpty()) {
                Text(
                    text = "Log sets to see muscle totals",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                val maxSets = setCounts.maxOf { it.value }.coerceAtLeast(1.0)
                setCounts.forEach { (muscle, sets) ->
                    MuscleSetBar(
                        muscle = muscle,
                        sets = sets,
                        fraction = (sets / maxSets).toFloat(),
                    )
                }
            }
        }
    }
}

@Composable
private fun MuscleSetBar(
    muscle: MuscleGroup,
    sets: Double,
    fraction: Float,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = muscle.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (sets == 1.0) "1 set" else "${sets.toString().removeSuffix(".0")} sets",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .background(
                    MaterialTheme.colorScheme.surfaceContainerHighest,
                    RoundedCornerShape(4.dp),
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(8.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
            )
        }
    }
}
