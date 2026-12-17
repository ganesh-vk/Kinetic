package app.kinetic.workout.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.SupersetPosition

private val BAR_WIDTH = 3.dp
private val BAR_START = 6.5.dp

/**
 * Links a superset's list items with a thin accent bar in the 16 dp start gutter. The bar extends
 * through [itemSpacing] below every member but the last, so the group reads as one bracket.
 */
@Composable
fun SupersetFrame(
    position: SupersetPosition?,
    itemSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val color = MaterialTheme.colorScheme.primary
    val bracket = if (position == null) {
        Modifier
    } else {
        Modifier.testTag("superset-bracket").drawBehind {
            val width = BAR_WIDTH.toPx()
            val height = size.height + if (position == SupersetPosition.LAST) 0f else itemSpacing.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(BAR_START.toPx(), 0f),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2),
            )
        }
    }
    Column(modifier = modifier.fillMaxWidth().then(bracket)) {
        if (position == SupersetPosition.FIRST) {
            Text(
                text = "Superset",
                style = MaterialTheme.typography.labelMedium,
                color = color,
                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
            )
        }
        content()
    }
}
