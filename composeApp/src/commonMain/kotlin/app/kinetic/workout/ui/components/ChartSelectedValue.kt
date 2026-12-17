package app.kinetic.workout.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate

private const val MONTH_ABBREVIATION_LENGTH = 3
private val DURATION_UNITS = Regex("\\d+(h|min)")

internal data class ChartValue(val context: String, val value: String, val unit: String = "") {
    val description: String get() = "$context: $value" + if (unit.isBlank()) "" else " $unit"
}

internal fun chartReadoutDate(date: LocalDate): String =
    "${date.month.name.take(MONTH_ABBREVIATION_LENGTH).lowercase().replaceFirstChar(Char::uppercase)} " +
        "${date.dayOfMonth}, ${date.year}"

/** Reserve the tallest readout at the current width/font scale so inspecting points never moves the plot. */
@Composable
internal fun ChartSelectedValue(
    values: List<ChartValue>,
    selectedIndex: Int?,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    if (values.isEmpty()) return
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val contextStyle = MaterialTheme.typography.labelMedium
    val valueStyle = MaterialTheme.typography.headlineSmall
    val unitStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val displayValues = remember(values, unitStyle) {
        values.map { point ->
            buildAnnotatedString {
                append(point.value)
                DURATION_UNITS.findAll(point.value).forEach { match ->
                    val unit = match.groupValues[1]
                    addStyle(unitStyle.toSpanStyle(), match.range.last + 1 - unit.length, match.range.last + 1)
                }
                if (point.unit.isNotBlank()) withStyle(unitStyle.toSpanStyle()) { append(" ${point.unit}") }
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        val paddingPx = with(density) { 12.dp.roundToPx() }
        val spacingPx = with(density) { 4.dp.roundToPx() }
        val textWidth = (constraints.maxWidth - paddingPx * 2).coerceAtLeast(1)
        val height = remember(values, displayValues, textWidth, contextStyle, valueStyle, density) {
            val textConstraints = Constraints(maxWidth = textWidth)
            val textHeight = values.indices.maxOf { index ->
                measurer.measure(values[index].context, contextStyle, constraints = textConstraints).size.height +
                    measurer.measure(displayValues[index], valueStyle, constraints = textConstraints).size.height
            }
            with(density) { (textHeight + paddingPx * 2 + spacingPx).toDp() }
        }
        val selected = selectedIndex?.takeIf { it in values.indices }
        val index = selected ?: values.lastIndex
        Surface(
            modifier = Modifier.fillMaxWidth().heightIn(min = height).alpha(if (selected == null) 0f else 1f)
                .clearAndSetSemantics {
                    if (selected != null) {
                        contentDescription = values[index].description
                        liveRegion = LiveRegionMode.Polite
                    }
                },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(values[index].context, style = contextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(displayValues[index], style = valueStyle, color = color)
            }
        }
    }
}
