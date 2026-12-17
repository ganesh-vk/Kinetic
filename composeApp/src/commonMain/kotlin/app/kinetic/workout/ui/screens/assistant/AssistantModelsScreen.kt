package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.ProviderSummary
import app.kinetic.workout.presentation.assistant.AssistantSettingsScreenModel
import app.kinetic.workout.presentation.assistant.modelCountLabel
import app.kinetic.workout.presentation.assistant.routeHost
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.KineticTopAppBar
import app.kinetic.workout.ui.components.SectionHeader
import app.kinetic.workout.ui.screens.settings.SettingsDivider
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlined.Chevron_right

@Composable
fun AssistantModelsScreen(
    screenModel: AssistantSettingsScreenModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()
    var showAddProvider by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ProviderSummary?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        KineticTopAppBar(title = "Providers", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { SectionHeader(title = "Providers") }
            item {
                ProvidersCard(
                    providers = state.providers,
                    onEdit = { provider ->
                        screenModel.clearCatalog()
                        editingProvider = provider
                    },
                    onAdd = {
                        screenModel.clearCatalog()
                        showAddProvider = true
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        }
    }

    if (showAddProvider || editingProvider != null) {
        ProviderSheet(
            state = state,
            editingProvider = editingProvider,
            onFetchCatalog = screenModel::fetchCatalog,
            onFetchExistingCatalog = screenModel::fetchCatalogForProvider,
            onClearCatalog = screenModel::clearCatalog,
            onClearError = screenModel::clearSaveProviderError,
            onSaveProvider = { id, preset, name, baseUrl, apiKey, models ->
                screenModel.saveProvider(id, preset, name, baseUrl, apiKey, models) {
                    showAddProvider = false
                    editingProvider = null
                }
            },
            onRemoveProvider = { id ->
                screenModel.removeProvider(id)
                editingProvider = null
            },
            onDismiss = {
                showAddProvider = false
                editingProvider = null
            },
        )
    }
}

@Composable
private fun ProvidersCard(
    providers: List<ProviderSummary>,
    onEdit: (ProviderSummary) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KineticCard(modifier = modifier) {
        Column {
            providers.forEach { provider ->
                ProviderRow(provider = provider, onClick = { onEdit(provider) })
                SettingsDivider()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onAdd)
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = "Add provider",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun ProviderRow(provider: ProviderSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = provider.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${routeHost(provider.baseUrl)} · ${modelCountLabel(provider.models.size)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = MaterialSymbols.Outlined.Chevron_right,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
