package app.kinetic.workout.ui.components

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.TextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.preferences.DayOfWeek
import app.kinetic.workout.notification.normalizeWorkoutReminderTime

@Composable
fun WorkoutReminderTimeDialog(
    initialTime: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var time by remember(initialTime) { mutableStateOf(initialTime) }
    val normalizedTime = normalizeWorkoutReminderTime(time)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reminder time") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = time,
                    onValueChange = { time = it },
                    label = { Text("24-hour time") },
                    placeholder = { Text("09:00") },
                    singleLine = true,
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.dialogColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (time.isNotBlank() && normalizedTime == null) {
                    Text(
                        text = "Use HH:MM, from 00:00 to 23:59.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { normalizedTime?.let(onConfirm) },
                enabled = normalizedTime != null,
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutReminderDaysDialog(
    initialDays: Set<DayOfWeek>,
    onDismiss: () -> Unit,
    onConfirm: (Set<DayOfWeek>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedDays by remember(initialDays) { mutableStateOf(initialDays) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = modifier.fillMaxWidth().heightIn(max = 560.dp)
                .navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text("Reminder days", style = MaterialTheme.typography.titleLarge)
            Column(
                modifier = Modifier.weight(1f, fill = false).heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                DayOfWeek.entries.forEach { day ->
                    val selected = day in selectedDays
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = selected, role = Role.Checkbox) {
                                if (selected) {
                                    if (selectedDays.size > 1) selectedDays -= day
                                } else {
                                    selectedDays += day
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = selected,
                            onCheckedChange = null,
                            enabled = true,
                        )
                        Text(day.displayName())
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                Button(
                    onClick = { onConfirm(selectedDays) },
                    enabled = selectedDays.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Save")
                }
            }
        }
    }
}

private fun DayOfWeek.displayName(): String = name.lowercase().replaceFirstChar(Char::titlecase)
