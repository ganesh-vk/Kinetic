@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.screens.data.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.toFixedDecimals
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.data.MonthlyReportMetric
import app.kinetic.workout.presentation.data.MonthlyTrendPoint
import app.kinetic.workout.ui.components.ChartSelectedValue
import app.kinetic.workout.ui.components.ChartValue
import app.kinetic.workout.ui.components.chartPointSelection
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow

@Composable
fun MonthlyBarChartSection(
    monthLabel: String,
    currentValueText: String,
    deltaText: String?,
    points: List<MonthlyTrendPoint>,
    selectedMetric: MonthlyReportMetric,
    weightUnit: WeightUnit,
    onSelectMetric: (MonthlyReportMetric) -> Unit,
    modifier: Modifier = Modifier,
    deltaSign: Int = 0,
) {
    DataSection(title = monthLabel, modifier = modifier) {
        DataChoices(
            label = "Report metric",
            options = MonthlyReportMetric.entries.map { it to it.label },
            selected = selectedMetric,
            onSelect = onSelectMetric,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = currentValueText,
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = "${selectedMetric.label}: $currentValueText"
                },
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!deltaText.isNullOrBlank()) {
                Text(
                    text = deltaText,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "Change from previous month: $deltaText"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = DataVisualStyle.deltaColor(deltaSign),
                )
            }
        }

        // 12-Month Bar Chart
        if (points.isNotEmpty()) {
            BarChartCanvas(
                points = points,
                selectedMetric = selectedMetric,
                weightUnit = weightUnit,
            )
        }
    }
}

/** One bar: [readout] shows when it is selected and [label] is its spoken form. */
internal data class ChartBar(val value: Double, val readout: ChartValue, val label: String, val highlighted: Boolean = false)

@Composable
private fun BarChartCanvas(
    points: List<MonthlyTrendPoint>,
    selectedMetric: MonthlyReportMetric,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier,
) {
    val bars = remember(points, selectedMetric, weightUnit) {
        points.map { pt ->
            ChartBar(
                value = when (selectedMetric) {
                    MonthlyReportMetric.WORKOUTS -> pt.workouts.toDouble()
                    MonthlyReportMetric.DURATION -> ((pt.durationSeconds ?: 0L).toDouble() / 3600.0)
                    MonthlyReportMetric.VOLUME -> if (weightUnit == WeightUnit.LBS) pt.volumeKg * 2.20462 else pt.volumeKg
                    MonthlyReportMetric.SETS -> pt.totalSets.toDouble()
                },
                readout = monthlyPointReadout(pt, selectedMetric, weightUnit),
                label = "${pt.month.label()}: ${monthlyPointValue(pt, selectedMetric, weightUnit)}" + when (selectedMetric) {
                    MonthlyReportMetric.WORKOUTS -> " workouts"
                    MonthlyReportMetric.SETS -> " sets"
                    else -> ""
                },
                highlighted = pt.isSelected,
            )
        }
    }
    BarChart(
        bars = bars,
        axisTick = { formatMonthlyAxisTick(it, selectedMetric) },
        description = monthlyTrendDescription(points, selectedMetric, weightUnit),
        modifier = modifier,
    ) {
        points.forEach { pt ->
            Text(
                text = pt.initial,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (pt.isSelected) FontWeight.Medium else FontWeight.Normal,
                color = if (pt.isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Bars on a zero-based axis with tap-to-inspect values; [axisLabels] fill the row under the plot. */
@Composable
internal fun BarChart(
    bars: List<ChartBar>,
    axisTick: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
    showLatest: Boolean = false,
    axisLabels: @Composable RowScope.() -> Unit,
) {
    val values = remember(bars) { bars.map { it.value } }
    val ceilMax = computeNiceMax(max(values.maxOrNull() ?: 1.0, 1.0))
    val unselectedBarColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    val selectedBarColor = MaterialTheme.colorScheme.primary
    val gridColor = DataVisualStyle.grid
    val axisWidth = 40.dp * LocalDensity.current.fontScale
    val chartHeight = 130.dp * LocalDensity.current.fontScale
    var inspectedIndex by remember(bars) { mutableStateOf<Int?>(null) }
    val density = LocalDensity.current
    ChartSelectedValue(remember(bars) { bars.map { it.readout } }, inspectedIndex ?: bars.lastIndex.takeIf { showLatest }, color = selectedBarColor)
    DataChartViewport {
        Column(modifier = modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(chartHeight)) {
                Column(
                    modifier = Modifier.width(axisWidth).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    listOf(axisTick(ceilMax), axisTick(ceilMax / 2.0), "0").forEach { tick ->
                        Text(
                            text = tick,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                androidx.compose.foundation.Canvas(Modifier.weight(1f).height(chartHeight)
                    .chartPointSelection(remember(bars) { bars.map { it.label } }, inspectedIndex, { inspectedIndex = it },
                        description = description) { size ->
                        monthlyBarCoordinates(values, size, ceilMax,
                            with(density) { 4.dp.toPx() }, with(density) { 2.dp.toPx() })
                    }) {
                    drawChartGridAndBars(
                        values = values,
                        bars = bars,
                        ceilMax = ceilMax,
                        selectedBarColor = selectedBarColor,
                        unselectedBarColor = unselectedBarColor,
                        gridColor = gridColor,
                        inspectedIndex = inspectedIndex,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = axisWidth + 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                content = axisLabels,
            )
        }
    }
}

internal fun monthlyTrendDescription(
    points: List<MonthlyTrendPoint>,
    metric: MonthlyReportMetric,
    weightUnit: WeightUnit,
): String = "${metric.label}, monthly trend. " + points.joinToString(", ") { point ->
    "${point.month.label()}: ${monthlyPointValue(point, metric, weightUnit)}"
}

private fun monthlyPointValue(point: MonthlyTrendPoint, metric: MonthlyReportMetric, weightUnit: WeightUnit): String =
    when (metric) {
        MonthlyReportMetric.WORKOUTS -> point.workouts.toString()
        MonthlyReportMetric.DURATION -> point.durationSeconds?.let(::formatReportDuration) ?: "—"
        MonthlyReportMetric.VOLUME -> "${point.volumeKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}"
        MonthlyReportMetric.SETS -> point.totalSets.toString()
    }

internal fun monthlyPointReadout(
    point: MonthlyTrendPoint,
    metric: MonthlyReportMetric,
    weightUnit: WeightUnit,
): ChartValue = when (metric) {
    MonthlyReportMetric.WORKOUTS -> ChartValue(point.month.label(), point.workouts.toString(), "workouts")
    MonthlyReportMetric.SETS -> ChartValue(point.month.label(), point.totalSets.toString(), "sets")
    MonthlyReportMetric.VOLUME -> ChartValue(point.month.label(), point.volumeKg.kgToDisplay(weightUnit),
        weightUnitLabel(weightUnit))
    MonthlyReportMetric.DURATION -> ChartValue(point.month.label(), monthlyPointValue(point, metric, weightUnit))
}

private fun DrawScope.drawChartGridAndBars(
    values: List<Double>,
    bars: List<ChartBar>,
    ceilMax: Double,
    selectedBarColor: Color,
    unselectedBarColor: Color,
    gridColor: Color,
    inspectedIndex: Int?,
) {
    val plotWidth = size.width
    val inset = 4.dp.toPx()
    val plotHeight = size.height - 2 * inset
    val count = bars.size
    val slotWidth = plotWidth / count
    val barWidth = (slotWidth * 0.55f).coerceIn(4.dp.toPx(), 20.dp.toPx())
    // Horizontal grid lines
    val yZero = inset + plotHeight
    val yHalf = inset + plotHeight / 2f
    val yTop = inset
    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))

    listOf(yTop, yHalf, yZero).forEach { y ->
        drawLine(gridColor, Offset(0f, y), Offset(plotWidth, y), strokeWidth = 1.dp.toPx(), pathEffect = dash)
    }

    // Bars
    monthlyBarCoordinates(values, size, ceilMax, inset, 2.dp.toPx()).forEachIndexed { index, point ->
        val barHeight = yZero - point.y
        val xCenter = point.x
        val xLeft = xCenter - barWidth / 2f
        val yBarTop = point.y

        val barColor = if (bars[index].highlighted) selectedBarColor else unselectedBarColor

        drawRoundRect(
            color = barColor,
            topLeft = Offset(xLeft, yBarTop),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
        )
        if (index == inspectedIndex) {
            drawCircle(selectedBarColor, 4.dp.toPx(), Offset(xCenter, yBarTop))
        }
    }
}

private fun monthlyBarCoordinates(
    values: List<Double>,
    size: Size,
    ceilMax: Double,
    inset: Float,
    minBarHeight: Float,
): List<Offset> {
    val plotHeight = size.height - 2 * inset
    return values.mapIndexed { index, value ->
        val barHeight = if (value > 0.0) max((value / ceilMax).toFloat().coerceIn(0f, 1f) * plotHeight,
            minBarHeight) else 0f
        Offset(size.width / values.size * (index + 0.5f), inset + plotHeight - barHeight)
    }
}

private fun computeNiceMax(maxVal: Double): Double {
    return when {
        maxVal <= 5.0 -> 5.0
        maxVal <= 10.0 -> 10.0
        maxVal <= 20.0 -> 20.0
        maxVal <= 50.0 -> 50.0
        maxVal <= 100.0 -> 100.0
        else -> {
            val magnitude = 10.0.pow(kotlin.math.floor(kotlin.math.log10(maxVal)))
            ceil(maxVal / magnitude) * magnitude
        }
    }
}

internal fun formatMonthlyAxisTick(value: Double, metric: MonthlyReportMetric): String {
    fun number(tick: Double) = if (tick == tick.toLong().toDouble()) tick.toLong().toString()
        else tick.toFixedDecimals(1)
    return when (metric) {
        MonthlyReportMetric.VOLUME -> if (value >= 1_000.0) "${number(value / 1000)}k" else number(value)
        MonthlyReportMetric.DURATION -> "${number(value)}h"
        else -> number(value)
    }
}
