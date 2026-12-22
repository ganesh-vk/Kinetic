package app.kinetic.workout.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import app.kinetic.workout.core.display.toFixedDecimals
import app.kinetic.workout.presentation.data.ProgressionPoint
import app.kinetic.workout.ui.screens.data.components.DataVisualStyle
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
fun ProgressionLineChart(
    data: List<ProgressionPoint>,
    modifier: Modifier = Modifier,
    unit: String = "",
    axisMaxLabel: String? = null,
    minPlotWidth: Dp = 0.dp,
    useDataStyle: Boolean = false,
    description: String? = null,
    axisMinimum: Double = 0.0,
    axisMinLabel: String = "0",
    showLatest: Boolean = false,
) {
    var selectedIndex by remember(data, unit) { mutableStateOf<Int?>(null) }
    if (data.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(180.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "No data yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val gridColor = if (useDataStyle) DataVisualStyle.grid else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val plotHeight = if (useDataStyle) 200.dp else 160.dp
    val inset = with(LocalDensity.current) { 8.dp.toPx() }
    val zone = TimeZone.currentSystemDefault()
    val geometry = remember(data, inset, axisMinimum) { LineChartGeometry(data.map { it.value }, inset, axisMinimum) }
    val dates = remember(data, zone) { data.map { it.date.toLocalDateTime(zone).date } }
    val readouts = remember(data, dates, unit) {
        data.mapIndexed { index, point -> ChartValue(point.detail ?: chartReadoutDate(dates[index]), point.valueText ?: point.value.toFixedDecimals(1), unit) }
    }
    val labels = remember(readouts, dates) {
        readouts.mapIndexed { index, point -> "${data[index].detail ?: dates[index]}: ${point.value}" + if (unit.isBlank()) "" else " $unit" }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        ChartSelectedValue(readouts, selectedIndex ?: data.lastIndex.takeIf { showLatest }, color = primaryColor)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Column(Modifier.horizontalScroll(rememberScrollState()).width(maxOf(maxWidth, minPlotWidth))) {
                Row(Modifier.fillMaxWidth()) {
                    if (axisMaxLabel != null) {
                        Column(Modifier.width(44.dp * LocalDensity.current.fontScale).height(plotHeight)
                            .padding(vertical = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(axisMaxLabel, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(axisMinLabel, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Box(
                        modifier = Modifier.weight(1f).height(plotHeight),
                    ) {
                        Canvas(
                            modifier = Modifier.fillMaxWidth().fillMaxHeight()
                                .chartPointSelection(labels, selectedIndex, { selectedIndex = it }, description, geometry::points),
                        ) {
                            val topInset = inset
                            val plotLeft = inset
                            val plotRight = size.width - inset
                            val chartWidth = (plotRight - plotLeft).coerceAtLeast(0f)
                            val chartHeight = (size.height - inset * 2).coerceAtLeast(0f)
                            val yBase = topInset + chartHeight
                            val coordinates = geometry.points(size)
                            val dash = if (useDataStyle)
                                PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx())) else null

                            val gridLines = 3
                            for (i in 0..gridLines) {
                                val y = yBase - (chartHeight * i / gridLines)
                                drawLine(
                                    color = gridColor,
                                    start = Offset(plotLeft, y),
                                    end = Offset(plotRight, y),
                                    strokeWidth = 1f,
                                    pathEffect = dash,
                                )
                                if (useDataStyle) {
                                    val x = plotLeft + chartWidth * i / gridLines
                                    drawLine(gridColor, Offset(x, topInset), Offset(x, yBase),
                                        strokeWidth = 1f, pathEffect = dash)
                                }
                            }

                            if (data.size >= 2) {
                                drawPath(
                                    path = geometry.area,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(primaryColor.copy(alpha = if (useDataStyle) 0.25f else 0.12f),
                                            primaryColor.copy(alpha = 0f)),
                                        startY = if (useDataStyle) topInset else 0f,
                                        endY = yBase,
                                    ),
                                )

                                drawPath(
                                    path = geometry.line,
                                    color = primaryColor,
                                    style = Stroke(width = (if (useDataStyle) 3.dp else 2.dp).toPx(),
                                        cap = StrokeCap.Round, join = if (useDataStyle) StrokeJoin.Round else StrokeJoin.Miter),
                                )
                                if (!useDataStyle) {
                                    coordinates.forEach { coordinate ->
                                        drawCircle(color = primaryColor, radius = 2.5.dp.toPx(), center = coordinate)
                                    }
                                }
                            } else if (!useDataStyle) {
                                drawCircle(
                                    color = primaryColor,
                                    radius = 4.dp.toPx(),
                                    center = coordinates.single(),
                                )
                            }
                            val highlightedIndex = selectedIndex ?: if (useDataStyle) data.lastIndex else null
                            highlightedIndex?.let { index ->
                                val coordinate = coordinates[index]
                                if (selectedIndex != null) {
                                    drawLine(primaryColor.copy(alpha = 0.25f), Offset(coordinate.x, topInset),
                                        Offset(coordinate.x, yBase), strokeWidth = 1.dp.toPx())
                                }
                                drawCircle(primaryColor.copy(alpha = 0.2f), 8.dp.toPx(), coordinate)
                                drawCircle(primaryColor, 4.dp.toPx(), coordinate)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 20.dp)
                        .padding(start = if (axisMaxLabel == null) 8.dp else 44.dp * LocalDensity.current.fontScale + 8.dp,
                            end = 8.dp),
                    horizontalArrangement = if (data.size > 1) Arrangement.SpaceBetween else Arrangement.Center,
                ) {
                    data.forEachIndexed { index, point ->
                        if (index == 0 || index == data.lastIndex || index == data.lastIndex / 2) {
                            Text(
                                text = point.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
