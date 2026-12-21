package app.kinetic.workout.ui.screens.assistant.visual

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.visual.VisualBlock
import app.kinetic.workout.core.display.toFixedDecimals
import app.kinetic.workout.domain.stats.RadarMuscle
import app.kinetic.workout.presentation.data.ProgressionPoint
import app.kinetic.workout.presentation.data.RadarMuscleDistribution
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.presentation.data.formatMuscleGroupName
import app.kinetic.workout.ui.components.BodyHeatmap
import app.kinetic.workout.ui.components.ChartValue
import app.kinetic.workout.ui.components.ProgressionLineChart
import app.kinetic.workout.ui.screens.data.components.BarChart
import app.kinetic.workout.ui.screens.data.components.ChartBar
import app.kinetic.workout.ui.screens.data.components.MonthCalendarGrid
import app.kinetic.workout.ui.screens.data.components.RadarChart
import kotlin.math.floor
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month

private const val THOUSAND = 1_000.0
private const val ZOOM_PADDING = 0.2
private const val MIN_PLOT_WIDTH = 240
private const val MIN_CALENDAR_WIDTH = 238

@Composable
internal fun ChartBlock(block: VisualBlock.Chart) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BlockLabel(if (block.unit.isBlank()) block.label else "${block.label} (${block.unit})", Modifier.weight(1f, fill = false))
            if (block.example) ExampleBadge()
        }
        val description = remember(block) { chartDescription(block) }
        if (block.bars) Bars(block, description) else Line(block, description)
    }
}

/** Marks made-up numbers so they are never mistaken for the user's own. */
@Composable
private fun ExampleBadge() {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Text(
            "Example",
            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun Line(block: VisualBlock.Chart, description: String) {
    val data = remember(block) {
        block.points.map { ProgressionPoint(Instant.DISTANT_PAST, it.value, it.label, it.detail ?: it.label, plainNumber(it.value)) }
    }
    val minimum = remember(block) { if (block.zoomed) zoomedMinimum(block.points.map { it.value }) else 0.0 }
    val fontScale = LocalDensity.current.fontScale
    ProgressionLineChart(
        data = data,
        unit = block.unit,
        axisMaxLabel = compactNumber(maxOf(block.points.maxOf { it.value }, minimum + 1.0)),
        minPlotWidth = if (fontScale > 1f) MIN_PLOT_WIDTH.dp * fontScale else 0.dp,
        useDataStyle = true,
        description = description,
        axisMinimum = minimum,
        axisMinLabel = compactNumber(minimum),
        showLatest = true,
    )
}

@Composable
private fun Bars(block: VisualBlock.Chart, description: String) {
    val bars = remember(block) {
        block.points.map { point ->
            val readout = ChartValue(point.detail ?: point.label, plainNumber(point.value), block.unit)
            ChartBar(point.value, readout, readout.description, highlighted = true)
        }
    }
    Spacer(Modifier.padding(top = 10.dp))
    BarChart(bars, ::compactNumber, description, showLatest = true) {
        // One label per bar would collide, so only the ends are named; tapping a bar names the rest.
        listOf(block.points.first().label, block.points.last().label).take(block.points.size).forEachIndexed { index, label ->
            if (index > 0) Spacer(Modifier.weight(1f))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A short summary; the previous and next point actions read out single values. */
internal fun chartDescription(block: VisualBlock.Chart): String {
    val unit = if (block.unit.isBlank()) "" else " ${block.unit}"
    val low = block.points.minBy { it.value }
    val high = block.points.maxBy { it.value }
    return buildString {
        if (block.example) append("Example. ")
        append("${block.label}. ${block.points.size} points")
        append(", from ${plainNumber(block.points.first().value)}$unit (${block.points.first().label})")
        append(" to ${plainNumber(block.points.last().value)}$unit (${block.points.last().label})")
        append(", lowest ${plainNumber(low.value)}, highest ${plainNumber(high.value)}")
    }
}

internal fun zoomedMinimum(values: List<Double>): Double =
    floor(values.min() - maxOf((values.max() - values.min()) * ZOOM_PADDING, 1.0)).coerceAtLeast(0.0)

private fun plainNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toFixedDecimals(2).trimEnd('0').trimEnd('.')

private fun compactNumber(value: Double): String =
    if (value >= THOUSAND) "${(value / THOUSAND).toFixedDecimals(1).removeSuffix(".0")}k" else value.toFixedDecimals(1).removeSuffix(".0")

@Composable
internal fun MusclesBlock(block: VisualBlock.Muscles) {
    val description = remember(block) {
        block.sets.entries.sortedByDescending { it.value }
            .joinToString(", ", prefix = "${block.label}: ") { (group, sets) -> "${formatMuscleGroupName(group)} ${plainNumber(sets)} sets" }
    }
    BodyHeatmap(heatScores = block.sets, modifier = Modifier.described(description), title = block.label)
}

@Composable
internal fun BalanceBlock(block: VisualBlock.Balance) {
    val muscles = remember(block) { RadarMuscle.entries.map { RadarMuscleDistribution(it, block.sets[it] ?: 0.0, 0.0) } }
    RadarChart(muscles, currentLabel = block.label, previousLabel = null)
}

@Composable
internal fun CalendarBlock(block: VisualBlock.Calendar) {
    val month = remember(block) { ReportMonth(block.year, Month(block.month)) }
    val dates = remember(block) { block.days.map { LocalDate(block.year, block.month, it) }.toSet() }
    LabelledValue(month.label(), if (dates.size == 1) "1 training day" else "${dates.size} training days")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxOf(maxWidth, MIN_CALENDAR_WIDTH.dp * LocalDensity.current.fontScale)
        Box(Modifier.horizontalScroll(rememberScrollState()).width(width)) { MonthCalendarGrid(month, dates, block.firstDay) }
    }
}
