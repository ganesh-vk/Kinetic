@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.screens.data.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.data.MonthlyChange
import app.kinetic.workout.presentation.data.MonthlyProgressReport
import app.kinetic.workout.ui.screens.data.formatCompactVolume
import kotlin.math.abs
import kotlin.math.sign

@Composable
fun MonthlySummaryCards(
    report: MonthlyProgressReport,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier,
) {
    DataSection(title = "Summary", modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stack = maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                SummaryRow(stack, listOf(
                    SummaryMetric("Workouts", report.workoutCount.toString(), formatCountDelta(report.previousWorkouts),
                        report.previousWorkouts.deltaSign()),
                    SummaryMetric("Duration", report.durationSeconds?.let(::formatReportDuration) ?: "—",
                        formatDurationDelta(report.previousDurationSeconds), report.previousDurationSeconds.deltaSign()),
                ))
                SummaryRow(stack, listOf(
                    SummaryMetric("Volume", "${formatSummaryVolume(report.volumeKg, weightUnit)} ${weightUnitLabel(weightUnit)}",
                        formatVolumeDelta(report.previousVolume, weightUnit),
                        report.previousVolume.deltaSign(VOLUME_DELTA_MIN_KG)),
                    SummaryMetric("Sets", report.totalSets.toString(), formatCountDelta(report.previousSets),
                        report.previousSets.deltaSign()),
                ))
            }
        }
    }
}

private data class SummaryMetric(val title: String, val value: String, val delta: String?, val deltaSign: Int)

@Composable
private fun SummaryRow(stack: Boolean, metrics: List<SummaryMetric>) {
    if (stack) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            metrics.forEach { (title, value, delta, sign) -> SummaryCard(title, value, delta, sign, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            metrics.forEach { (title, value, delta, sign) -> SummaryCard(title, value, delta, sign, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun SummaryCard(
    title: String,
    value: String,
    delta: String?,
    deltaSign: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "$title: $value" + (delta?.let { ", change from previous month: $it" } ?: "")
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!delta.isNullOrBlank()) {
            Text(
                text = delta,
                style = MaterialTheme.typography.bodySmall,
                color = DataVisualStyle.deltaColor(deltaSign),
            )
        }
    }
}

internal fun formatReportDuration(seconds: Long): String {
    if (seconds <= 0L) return "0min"
    val totalMinutes = seconds / 60 + if (seconds % 60 >= 30) 1 else 0
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}min"
        hours > 0 -> "${hours}h"
        else -> "${minutes}min"
    }
}

internal fun formatCountDelta(change: MonthlyChange?): String? {
    if (change == null) return null
    val diff = (change.current - change.previous).toInt()
    if (diff == 0) return "—"
    val arrow = if (diff > 0) "↑" else "↓"
    return "$arrow ${abs(diff)}"
}

internal fun formatDurationDelta(change: MonthlyChange?): String? {
    if (change == null) return null
    val diffSeconds = (change.current - change.previous).toLong()
    if (diffSeconds == 0L) return "—"
    val arrow = if (diffSeconds > 0) "↑" else "↓"
    val magnitude = abs(change.current - change.previous).toLong()
    return "$arrow ${formatReportDuration(magnitude)}"
}

/** Matches the formatters' "—" cut-off: counts and seconds change in whole units, volume below [VOLUME_DELTA_MIN_KG]. */
internal fun MonthlyChange?.deltaSign(minMagnitude: Double = 1.0): Int {
    if (this == null) return 0
    val change = current - previous
    return if (abs(change) < minMagnitude) 0 else change.sign.toInt()
}

internal const val VOLUME_DELTA_MIN_KG = 0.1

internal fun formatVolumeDelta(change: MonthlyChange?, weightUnit: WeightUnit): String? {
    if (change == null) return null
    val diffKg = change.current - change.previous
    if (abs(diffKg) < VOLUME_DELTA_MIN_KG) return "—"
    val arrow = if (diffKg > 0) "↑" else "↓"
    val formatted = formatSummaryVolume(abs(diffKg), weightUnit)
    val unit = weightUnitLabel(weightUnit).lowercase()
    return "$arrow $formatted $unit"
}

internal fun formatSummaryVolume(kg: Double, weightUnit: WeightUnit): String {
    return formatCompactVolume(kg, weightUnit)
}
