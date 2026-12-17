package app.kinetic.workout.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.WorkoutPlan

@Composable
fun PlanCompletionDialog(
    plan: WorkoutPlan,
    isBusy: Boolean,
    onRepeat: () -> Unit,
    onExtend: (Int) -> Unit,
    onArchive: () -> Unit,
    onChooseAnother: () -> Unit,
    onDismiss: () -> Unit,
) {
    var extensionInput by remember(plan.id) { mutableStateOf("4") }
    val extensionWeeks = extensionInput.toIntOrNull()?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text("Plan complete") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = plan.name,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onRepeat,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Repeat from today")
                }
                TextField(
                    value = extensionInput,
                    onValueChange = { value -> extensionInput = value.filter(Char::isDigit) },
                    label = { Text("Add weeks") },
                    enabled = !isBusy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.dialogColors(),
                )
                TextButton(
                    onClick = { extensionWeeks?.let(onExtend) },
                    enabled = !isBusy && extensionWeeks != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Extend duration")
                }
                TextButton(
                    onClick = onChooseAnother,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Choose another plan")
                }
                TextButton(
                    onClick = onArchive,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Archive plan", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("Not now")
            }
        },
        modifier = Modifier.padding(vertical = 8.dp),
    )
}
