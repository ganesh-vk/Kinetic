package app.kinetic.workout.ui.screens.data.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp

private const val STACK_ACTION_FONT_SCALE = 1.3f

/** A single quiet surface for an analytics section, shared by Data and its report. */
@Composable
internal fun DataSection(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = DataVisualStyle.surface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val heading: @Composable (Modifier) -> Unit = { modifier ->
                Text(title, modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface)
            }
            if (action != null && LocalDensity.current.fontScale > STACK_ACTION_FONT_SCALE) {
                heading(Modifier)
                action()
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    heading(Modifier.weight(1f))
                    action?.invoke()
                }
            }
            content()
        }
    }
}

/** Keep chart labels legible at large font sizes without clipping their plot. */
@Composable
internal fun DataChartViewport(content: @Composable (Dp) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val chartWidth = maxOf(maxWidth, 240.dp * fontScale)
        Box(Modifier.horizontalScroll(rememberScrollState()).width(chartWidth)) {
            content(chartWidth)
        }
    }
}

/**
 * Plain labels with a soft accent pill on the selection; choices scroll instead of shrinking labels or targets.
 * [fillWidth] gives each choice an equal share of the width so the row spans the content edges.
 */
@Composable
internal fun <T> DataChoices(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    description: (T) -> String = { option -> options.first { it.first == option }.second },
    fillWidth: Boolean = false,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Whole-pixel cells so rounding never makes the row a pixel wider than the content.
        val cellWidth = with(LocalDensity.current) { (constraints.maxWidth / options.size.coerceAtLeast(1)).toDp() }
        val minWidth = if (fillWidth) maxOf(48.dp, cellWidth) else 48.dp
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup()) {
            options.forEach { (value, text) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier.widthIn(min = minWidth).heightIn(min = 48.dp)
                        .selectable(isSelected, role = Role.RadioButton) { onSelect(value) }
                        .semantics { contentDescription = "$label: ${description(value)}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = text,
                        modifier = Modifier.clip(CircleShape)
                            .background(if (isSelected) DataVisualStyle.selection else Color.Transparent)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .width(IntrinsicSize.Max),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
