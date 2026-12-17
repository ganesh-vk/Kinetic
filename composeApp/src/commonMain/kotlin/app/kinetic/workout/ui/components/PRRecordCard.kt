package app.kinetic.workout.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.presentation.PersonalRecord
import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Trophy
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Record tile: record type, figure, exercise and lifted set. */
@Composable
fun PRRecordTile(
    record: PersonalRecord,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val unit = weightUnitLabel(record.weightUnit ?: weightUnit)
    val displayUnit = record.weightUnit ?: weightUnit
    val trophy = paletteColor(PaletteSlot.Yellow)
    // Headline the most intuitive record this set broke.
    val (label, figureKg) = when {
        PersonalRecordDimension.WEIGHT in record.dimensions -> "Heaviest" to record.weightKg
        PersonalRecordDimension.ESTIMATED_ONE_REP_MAX in record.dimensions && record.estimatedOneRepMaxKg != null ->
            "Est. 1RM" to record.estimatedOneRepMaxKg
        record.setVolumeKg != null -> "Set volume" to record.setVolumeKg
        else -> "Record" to record.weightKg
    }
    Column(
        modifier = modifier
            .width(168.dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClickLabel = "View exercise statistics", onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(trophy.copy(alpha = 0.16f))
                .padding(start = 6.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(MaterialSymbols.OutlinedFilled.Trophy, contentDescription = null, tint = trophy, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${figureKg.kgToDisplay(displayUnit)} $unit",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = record.exerciseName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${record.weightKg.kgToDisplay(displayUnit)} $unit × ${record.reps} · ${formatRecordDate(record.date, short = true)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** [short] drops the year, for tight layouts. */
internal fun formatRecordDate(
    instant: Instant,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    short: Boolean = false,
): String {
    val date = instant.toLocalDateTime(timeZone).date
    val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val dayMonth = "${date.dayOfMonth} ${monthNames[date.monthNumber - 1]}"
    return if (short) dayMonth else "$dayMonth ${date.year}"
}
