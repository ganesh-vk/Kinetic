package app.kinetic.workout.ui.components

import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.jetbrains.compose.resources.stringResource
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.ok

private const val GUIDANCE_TEXT_WEIGHT = 4f

@Composable
fun GuidancePopup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(modifier = Modifier.height(16.dp))

                content()
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Text(
                        stringResource(Res.string.ok),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
fun SetTypeGuidance() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        GuidanceItem(
            label = "W",
            title = "Warm-up",
            desc = "Light sets to prepare for your working sets. Not counted towards PRs or volume stats usually.",
            color = paletteColor(PaletteSlot.Yellow),
        )
        GuidanceItem(
            label = "F",
            title = "Failure",
            desc = "A set taken to absolute muscular failure (0 reps in reserve).",
            color = paletteColor(PaletteSlot.Red),
        )
        GuidanceItem(
            label = "D",
            title = "Drop set",
            desc = "Reducing weight immediately after a set to continue reps.",
            color = paletteColor(PaletteSlot.Blue),
        )
    }
}

@Composable
fun RpeGuidance() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "RPE estimates effort by how many more reps you could do with good form.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(8.dp))

        RpeLevelItem("10", "Max effort", "0 reps left.", paletteColor(PaletteSlot.Red))
        RpeLevelItem("9", "Very hard", "1 rep left.", paletteColor(PaletteSlot.BrightRed))
        RpeLevelItem("8", "Hard", "2 reps left.", paletteColor(PaletteSlot.Yellow))
        RpeLevelItem("7", "Moderate", "3 reps left.", paletteColor(PaletteSlot.BrightGreen))
        RpeLevelItem("6", "Easy", "4+ reps left.", paletteColor(PaletteSlot.Green))

        Text(
            "Half points fall between levels: 8.5 means 1–2 reps left.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
fun RirGuidance() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "RIR (Reps In Reserve) measures how many more reps you could have done at the end of a set:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(8.dp))

        RpeLevelItem("0", "Max effort", "No reps left. Complete failure.", paletteColor(PaletteSlot.Red))
        RpeLevelItem("1", "Heavy", "1 rep left in the tank.", paletteColor(PaletteSlot.BrightRed))
        RpeLevelItem("2", "Challenging", "2 reps left.", paletteColor(PaletteSlot.Yellow))
        RpeLevelItem("3", "Moderate", "3 reps left.", paletteColor(PaletteSlot.BrightGreen))
        RpeLevelItem("4-5", "Light", "4-5 reps left. Conservative sets.", paletteColor(PaletteSlot.Green))

        Text(
             "RIR uses whole numbers.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun GuidanceItem(
    label: String,
    title: String,
    desc: String,
    color: Color,
) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(
            modifier = Modifier.size(32.dp),
            shape = CircleShape,
            color = color.copy(alpha = 0.15f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = label,
                    color = color,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RpeLevelItem(
    level: String,
    title: String,
    desc: String,
    color: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.08f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = level,
            color = color,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            modifier = Modifier.weight(1f),
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(GUIDANCE_TEXT_WEIGHT)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = color,
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
