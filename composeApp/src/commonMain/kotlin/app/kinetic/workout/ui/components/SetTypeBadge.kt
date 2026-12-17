@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.components

import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.domain.model.SetType

@Composable
fun SetTypeBadge(
    setType: SetType,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    displayLabel: String? = null,
    isPersonalRecord: Boolean = false,
) {
    val label = if (isPersonalRecord) {
        "🏆"
    } else {
        displayLabel ?: when (setType) {
            SetType.Warmup -> "W"
            SetType.Normal -> "N"
            SetType.Drop -> "D"
            SetType.Failure -> "F"
            SetType.PR -> "PR"
        }
    }

    val textColor = if (isPersonalRecord) {
        paletteColor(PaletteSlot.Yellow)
    } else {
        when (setType) {
            SetType.Warmup -> paletteColor(PaletteSlot.Yellow)
            SetType.Normal -> MaterialTheme.colorScheme.onSurfaceVariant
            SetType.Drop -> paletteColor(PaletteSlot.Blue)
            SetType.Failure -> paletteColor(PaletteSlot.Red)
            SetType.PR -> paletteColor(PaletteSlot.Green)
        }
    }

    Box(
        modifier = modifier
            .width(32.dp)
            .heightIn(min = 32.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = if (isPersonalRecord) 14.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = textColor,
        )
    }
}
