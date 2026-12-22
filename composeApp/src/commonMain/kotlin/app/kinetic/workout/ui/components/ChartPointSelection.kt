package app.kinetic.workout.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

internal fun nearestChartPoint(tap: Offset, points: List<Offset>, tolerance: Float): Int? {
    val index = points.indices.minByOrNull { (points[it] - tap).getDistanceSquared() } ?: return null
    return index.takeIf { (points[it] - tap).getDistanceSquared() <= tolerance * tolerance }
}

@Suppress("LongParameterList")
internal fun lineChartCoordinates(
    values: List<Double>, fractions: List<Float>, size: Size,
    left: Float, rightInset: Float, verticalInset: Float, min: Double, max: Double,
): List<Offset> {
    val width = (size.width - rightInset - left).coerceAtLeast(0f)
    val height = (size.height - verticalInset * 2).coerceAtLeast(0f)
    return values.mapIndexed { index, value ->
        Offset(left + width * fractions[index],
            size.height - verticalInset - ((value - min) / (max - min)).toFloat() * height)
    }
}

@Suppress("MagicNumber")
internal fun evenlySpacedChartFractions(count: Int): List<Float> =
    (0 until count).map { if (count == 1) 0.5f else it.toFloat() / (count - 1) }

/** One chart's latest layout, shared by drawing and hit testing on the UI thread. */
internal class LineChartGeometry(private val values: List<Double>, private val inset: Float, private val minimum: Double = 0.0) {
    val maximum = (values.maxOrNull() ?: minimum).coerceAtLeast(minimum + 1.0)
    private val fractions = evenlySpacedChartFractions(values.size)
    private var lastSize: Size? = null
    private var coordinates = emptyList<Offset>()
    val line = Path()
    val area = Path()

    fun points(size: Size): List<Offset> {
        if (size == lastSize) return coordinates
        coordinates = lineChartCoordinates(values, fractions, size, inset, inset, inset, minimum, maximum)
        line.reset()
        area.reset()
        val bottom = size.height - inset
        coordinates.forEachIndexed { index, point ->
            if (index == 0) {
                line.moveTo(point.x, point.y)
                area.moveTo(point.x, bottom)
            } else {
                line.lineTo(point.x, point.y)
            }
            area.lineTo(point.x, point.y)
        }
        area.lineTo(size.width - inset, bottom)
        area.close()
        lastSize = size
        return coordinates
    }
}

internal fun Modifier.chartPointSelection(
    labels: List<String>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    description: String? = null,
    coordinates: (Size) -> List<Offset>,
): Modifier = composed {
    var chartSize by remember { mutableStateOf(IntSize.Zero) }
    val select by rememberUpdatedState(onSelect)
    val summary = description ?: remember(labels) { labels.joinToString(", ") }
    val tolerance = with(LocalDensity.current) { 24.dp.toPx() }
    val points = coordinates(Size(chartSize.width.toFloat(), chartSize.height.toFloat()))
    onSizeChanged { chartSize = it }
        .pointerInput(points, labels, tolerance) {
            detectTapGestures { tap -> nearestChartPoint(tap, points, tolerance)?.let { select(it) } }
        }
        .pointerInput(points, labels, tolerance) {
            detectHorizontalDragGestures { change, _ ->
                nearestChartPoint(change.position, points, tolerance)?.let {
                    change.consume()
                    select(it)
                }
            }
        }
        .semantics {
            contentDescription = summary
            customActions = if (labels.isEmpty()) emptyList() else listOf(
                CustomAccessibilityAction("Previous point") {
                    select(((selectedIndex ?: labels.size) - 1).coerceIn(0, labels.lastIndex)); true
                },
                CustomAccessibilityAction("Next point") {
                    select(((selectedIndex ?: -1) + 1).coerceIn(0, labels.lastIndex)); true
                },
            )
        }
}
