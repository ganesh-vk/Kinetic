package app.kinetic.workout.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.preferences.RestDurationSource
import app.kinetic.workout.presentation.settings.SettingsScreenModel
import app.kinetic.workout.presentation.settings.SettingsUiState
import app.kinetic.workout.ui.components.ChoiceBottomSheet
import app.kinetic.workout.ui.components.ChoiceBottomSheetOption
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.RestTimerPickerDialog
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Arrow_back
import com.composables.icons.materialsymbols.outlined.Chevron_right

private const val SECONDS_PER_MINUTE = 60

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RestTimerSettingsScreen(
    state: SettingsUiState,
    screenModel: SettingsScreenModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDurationPicker by remember { mutableStateOf(false) }
    var showRestSourceSheet by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Rest timer") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Arrow_back,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                KineticCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        RestTimerSettingRow(
                            label = "Manual timer duration",
                            value = formatDuration(state.defaultRestTimeSeconds),
                            onClick = { showDurationPicker = true },
                        )
                        RestTimerDivider()
                        RestTimerSettingRow(
                            label = "Rest duration",
                            value = state.restDurationSource.displayName(),
                            onClick = { showRestSourceSheet = true },
                        )
                        RestTimerDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Auto-start stopwatch", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
                            Switch(
                                checked = state.autoStartStopwatch,
                                onCheckedChange = screenModel::updateAutoStartStopwatch,
                                modifier = Modifier.semantics { contentDescription = "Auto-start stopwatch" },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDurationPicker) {
        RestTimerPickerDialog(
            title = "Manual timer duration",
            initialSeconds = state.defaultRestTimeSeconds,
            onDismiss = { showDurationPicker = false },
            onConfirm = { seconds ->
                screenModel.updateDefaultRestTime(seconds)
                showDurationPicker = false
            },
        )
    }

    if (showRestSourceSheet) {
        ChoiceBottomSheet(
            title = "Rest duration",
            options = RestDurationSource.entries.map { ChoiceBottomSheetOption(it, it.displayName()) },
            selected = state.restDurationSource,
            onSelect = {
                screenModel.updateRestDurationSource(it)
                showRestSourceSheet = false
            },
            onDismiss = { showRestSourceSheet = false },
        )
    }
}

private fun RestDurationSource.displayName(): String = when (this) {
    RestDurationSource.EXERCISE -> "Per exercise"
    RestDurationSource.TEMPLATE -> "Per template"
}

@Composable
private fun RestTimerSettingRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            imageVector = MaterialSymbols.Outlined.Chevron_right,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun RestTimerDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .heightIn(min = 1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
    )
}

private fun formatDuration(totalSeconds: Int): String {
    val minutes = totalSeconds / SECONDS_PER_MINUTE
    val seconds = totalSeconds % SECONDS_PER_MINUTE
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
}
