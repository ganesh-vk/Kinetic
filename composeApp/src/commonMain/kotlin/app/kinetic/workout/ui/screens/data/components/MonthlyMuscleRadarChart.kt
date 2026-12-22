@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.screens.data.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.toFixedDecimals
import app.kinetic.workout.presentation.data.MainMuscleGroupSets
import app.kinetic.workout.domain.stats.RadarMuscle
import app.kinetic.workout.presentation.data.RadarMuscleDistribution
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.ui.components.ChartSelectedValue
import app.kinetic.workout.ui.components.ChartValue
import app.kinetic.workout.ui.components.chartPointSelection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin


private const val AXIS_COUNT = 6
private const val RING_COUNT = 4

// Standard hexagon angles matching Hevy:
// Back (-120°), Chest (-60°), Core (0°), Shoulders (60°), Arms (120°), Legs (180°)
private val RADAR_ORDER = listOf(
    RadarMuscle.CORE,
    RadarMuscle.SHOULDERS,
    RadarMuscle.ARMS,
    RadarMuscle.LEGS,
    RadarMuscle.BACK,
    RadarMuscle.CHEST,
)

private val RADAR_ANGLES = listOf(
    0.0 * PI / 180.0,
    60.0 * PI / 180.0,
    120.0 * PI / 180.0,
    180.0 * PI / 180.0,
    240.0 * PI / 180.0,
    300.0 * PI / 180.0,
)

@Composable
fun MonthlyMuscleRadarChartSection(
    currentMonth: ReportMonth,
    radarMuscles: List<RadarMuscleDistribution>,
    mainMuscleGroups: List<MainMuscleGroupSets>,
    modifier: Modifier = Modifier,
) {
    DataSection(title = "Muscle distribution", modifier = modifier) {
        val previousColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
        val currentColor = MaterialTheme.colorScheme.primary
        RadarChart(radarMuscles, currentMonth.label(), currentMonth.previous().label())
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                currentMonth.previous().label() to previousColor,
                currentMonth.label() to currentColor,
            ).forEachIndexed { index, (label, color) ->
                val previous = index == 0
                Row(Modifier.clearAndSetSemantics {
                    contentDescription = "$label, ${if (previous) "previous month, dashed" else "current month, solid"} series"
                }, verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.width(20.dp).height(8.dp)) {
                        drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2),
                            strokeWidth = 2.dp.toPx(), pathEffect = if (previous) {
                                PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                            } else null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (mainMuscleGroups.isNotEmpty()) {
            MainMuscleGroupsBreakdown(mainMuscleGroups)
        }
    }
}

/** Set counts per muscle area; a null [previousLabel] leaves out the comparison series. */
@Composable
internal fun RadarChart(
    radarMuscles: List<RadarMuscleDistribution>,
    currentLabel: String,
    previousLabel: String?,
) {
    val radarMap = radarMuscles.associateBy { it.muscle }
    val maxCurrent = radarMuscles.maxOfOrNull { it.currentMonthSets } ?: 0.0
    val maxPrevious = radarMuscles.maxOfOrNull { it.previousMonthSets } ?: 0.0
    val maxValue = max(max(maxCurrent, maxPrevious), 1.0)
    val previousColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    val gridColor = DataVisualStyle.grid
    val currentMonthColor = MaterialTheme.colorScheme.primary

    val fontScale = LocalDensity.current.fontScale
    var selectedIndex by remember(radarMuscles, currentLabel) { mutableStateOf<Int?>(null) }
    val values = (if (previousLabel == null) listOf(false) else listOf(false, true)).flatMap { previous ->
        RADAR_ORDER.map { muscle ->
            val item = radarMap[muscle]
            if (previous) item?.previousMonthSets ?: 0.0 else item?.currentMonthSets ?: 0.0
        }
    }
    val labels = values.mapIndexed { index, value ->
        "${if (index < AXIS_COUNT) currentLabel else previousLabel}, ${RADAR_ORDER[index % AXIS_COUNT].label}: ${formatSetsCount(value)} sets"
    }
    val density = LocalDensity.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChartSelectedValue(values.mapIndexed { index, value ->
            ChartValue("${if (index < AXIS_COUNT) currentLabel else previousLabel} · ${RADAR_ORDER[index % AXIS_COUNT].label}", formatSetsCount(value), "sets")
        }, selectedIndex ?: values.indices.maxByOrNull { values[it] }.takeIf { previousLabel == null }, color = if ((selectedIndex ?: 0) < AXIS_COUNT) currentMonthColor
            else MaterialTheme.colorScheme.onSurfaceVariant)
        Text("0–${formatSetsCount(maxValue)} sets", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        DataChartViewport { chartWidth ->
            Box(
                modifier = Modifier.fillMaxWidth().height(240.dp * fontScale),
                contentAlignment = Alignment.Center,
            ) {
                val radius = ((chartWidth - 100.dp * fontScale) / 2).coerceIn(36.dp * fontScale, 80.dp * fontScale)
                val sideOffset = radius + 24.dp * fontScale
                val cornerOffset = radius * 0.7f + 12.dp * fontScale
                val verticalOffset = radius + 20.dp * fontScale
                Canvas(modifier = Modifier.fillMaxWidth().height(240.dp * fontScale)
                    .chartPointSelection(labels, selectedIndex, { selectedIndex = it }) { size ->
                        radarCoordinates(values, size, with(density) { radius.toPx() }, maxValue)
                    }) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val rPx = radius.toPx()
                    drawRadarWeb(center, rPx, gridColor)
                    val prevValues = RADAR_ORDER.map { radarMap[it]?.previousMonthSets ?: 0.0 }
                    drawPolygon(center, rPx, prevValues, maxValue, previousColor, hasFill = false)
                    val currValues = RADAR_ORDER.map { radarMap[it]?.currentMonthSets ?: 0.0 }
                    drawPolygon(center, rPx, currValues, maxValue, currentMonthColor, hasFill = true)
                    radarCoordinates(values, size, rPx, maxValue).forEachIndexed { index, point ->
                        drawCircle(if (index < AXIS_COUNT) currentMonthColor else previousColor, 2.5.dp.toPx(), point)
                    }
                    selectedIndex?.let { index ->
                        val point = radarCoordinates(values, size, rPx, maxValue)[index]
                        val color = if (index < AXIS_COUNT) currentMonthColor else previousColor
                        drawCircle(color.copy(alpha = 0.2f), 8.dp.toPx(), point)
                        drawCircle(color, 4.dp.toPx(), point)
                    }
                }
                listOf(
                    Triple("Back", -cornerOffset, -verticalOffset),
                    Triple("Chest", cornerOffset, -verticalOffset),
                    Triple("Core", sideOffset, 0.dp),
                    Triple("Shoulders", cornerOffset, verticalOffset),
                    Triple("Arms", -cornerOffset, verticalOffset),
                    Triple("Legs", -sideOffset, 0.dp),
                ).forEach { (label, x, y) ->
                    Text(label, Modifier.offset(x = x, y = y), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun radarCoordinates(values: List<Double>, size: Size, radius: Float, maxValue: Double): List<Offset> =
    values.mapIndexed { index, value ->
        val angle = RADAR_ANGLES[index % AXIS_COUNT]
        val r = radius * (value / maxValue).toFloat().coerceIn(0f, 1f)
        Offset(size.width / 2 + r * cos(angle).toFloat(), size.height / 2 + r * sin(angle).toFloat())
    }

private fun DrawScope.drawRadarWeb(center: Offset, maxRadius: Float, gridColor: Color) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))
    // Draw concentric polygon rings
    for (ring in 1..RING_COUNT) {
        val r = maxRadius * (ring.toFloat() / RING_COUNT)
        val path = Path()
        for (i in 0 until AXIS_COUNT) {
            val angle = RADAR_ANGLES[i]
            val x = center.x + r * cos(angle).toFloat()
            val y = center.y + r * sin(angle).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, gridColor, style = Stroke(1.dp.toPx(), pathEffect = dash))
    }

    // Draw radial lines from center
    for (i in 0 until AXIS_COUNT) {
        val angle = RADAR_ANGLES[i]
        val x = center.x + maxRadius * cos(angle).toFloat()
        val y = center.y + maxRadius * sin(angle).toFloat()
        drawLine(gridColor, center, Offset(x, y), strokeWidth = 1.dp.toPx(), pathEffect = dash)
    }
}

private fun DrawScope.drawPolygon(
    center: Offset,
    maxRadius: Float,
    values: List<Double>,
    maxValue: Double,
    color: Color,
    hasFill: Boolean,
) {
    if (values.all { it <= 0.0 }) return
    val path = Path()
    for (i in 0 until AXIS_COUNT) {
        val fraction = (values[i] / maxValue).toFloat().coerceIn(0f, 1f)
        val r = maxRadius * fraction
        val angle = RADAR_ANGLES[i]
        val x = center.x + r * cos(angle).toFloat()
        val y = center.y + r * sin(angle).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()

    if (hasFill) {
        drawPath(path, color.copy(alpha = 0.14f))
    }
    drawPath(path, color, style = Stroke(if (hasFill) 2.dp.toPx() else 1.5.dp.toPx(),
        pathEffect = if (hasFill) null else PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))))
}

@Composable
private fun MainMuscleGroupsBreakdown(
    mainMuscleGroups: List<MainMuscleGroupSets>,
) {
    val maxSets = max(mainMuscleGroups.maxOfOrNull { it.sets } ?: 1.0, 1.0)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Main muscle groups",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Muscle",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Sets",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        mainMuscleGroups.forEach { item ->
            val fraction = (item.sets / maxSets).toFloat().coerceIn(0.04f, 1f)
            Column(Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = "${item.name}: ${formatSetsCount(item.sets)} sets"
            }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatSetsCount(item.sets),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(DataVisualStyle.track)) {
                    Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

private fun formatSetsCount(sets: Double): String {
    return if (sets == sets.toLong().toDouble()) {
        sets.toLong().toString()
    } else {
        sets.toFixedDecimals(1)
    }
}
