package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import app.kinetic.workout.presentation.assistant.AssistantSettingsUiState
import app.kinetic.workout.ui.components.GuidancePopup
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.screens.settings.SettingsDivider
import app.kinetic.workout.ui.screens.settings.SettingsRow
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Info

internal const val ASSISTANT_DATA_NOTICE =
    "Messages and the workout data the assistant reads are sent to the selected model provider."

@Composable
internal fun AssistantSettingsCard(
    state: AssistantSettingsUiState,
    onEnabledChange: (Boolean) -> Unit,
    onOpenChat: () -> Unit,
    onOpenModels: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showInfo by remember { mutableStateOf(false) }
    KineticCard(modifier = modifier) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Assistant",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = { showInfo = true }) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Info,
                        contentDescription = "About assistant data",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Switch(
                    checked = state.enabled,
                    onCheckedChange = onEnabledChange,
                    modifier = Modifier.semantics { contentDescription = "Assistant" },
                )
            }
            if (state.enabled) {
                SettingsDivider()
                SettingsRow(label = "Chat", value = "", onClick = onOpenChat)
                SettingsDivider()
                SettingsRow(label = "Providers", value = state.activeModelLabel ?: "None", onClick = onOpenModels)
            }
        }
    }

    if (showInfo) {
        GuidancePopup(
            title = "Assistant",
            content = {
                Text(
                    text = ASSISTANT_DATA_NOTICE,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            onDismiss = { showInfo = false },
        )
    }
}
