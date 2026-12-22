package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.ModelOption
import app.kinetic.workout.assistant.ProviderPreset
import app.kinetic.workout.assistant.ProviderSummary
import app.kinetic.workout.presentation.assistant.AssistantSettingsUiState
import app.kinetic.workout.presentation.assistant.canFetchCatalog
import app.kinetic.workout.presentation.assistant.canSaveProvider
import app.kinetic.workout.presentation.assistant.routeHost
import app.kinetic.workout.ui.components.DeleteSheet
import app.kinetic.workout.ui.screens.settings.SettingsDivider
import app.kinetic.workout.ui.screens.settings.settingsTextFieldColors
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Arrow_back
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Search

private const val MAX_VISIBLE_CATALOG_MODELS = 50

private sealed interface ProviderSheetStep {
    data object PickProvider : ProviderSheetStep
    data class Configure(val preset: ProviderPreset?) : ProviderSheetStep
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProviderSheet(
    state: AssistantSettingsUiState,
    editingProvider: ProviderSummary?,
    onFetchCatalog: (baseUrl: String, apiKey: String) -> Unit,
    onFetchExistingCatalog: (providerId: String) -> Unit,
    onClearCatalog: () -> Unit,
    onClearError: () -> Unit,
    onSaveProvider: (
        id: String?,
        preset: ProviderPreset?,
        name: String,
        baseUrl: String,
        apiKey: String?,
        models: List<ModelOption>,
    ) -> Unit,
    onRemoveProvider: (id: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var step by remember(editingProvider?.id) {
        mutableStateOf<ProviderSheetStep>(
            if (editingProvider != null) {
                ProviderSheetStep.Configure(editingProvider.preset)
            } else {
                ProviderSheetStep.PickProvider
            },
        )
    }
    var name by remember(editingProvider?.id) { mutableStateOf(editingProvider?.name.orEmpty()) }
    var baseUrl by remember(editingProvider?.id) { mutableStateOf(editingProvider?.baseUrl.orEmpty()) }
    var apiKey by remember(editingProvider?.id) { mutableStateOf("") }
    var selectedModels by remember(editingProvider?.id) { mutableStateOf(editingProvider?.models.orEmpty()) }
    var searchQuery by remember(editingProvider?.id) { mutableStateOf("") }
    var manualModelId by remember(editingProvider?.id) { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf(false) }

    LaunchedEffect(editingProvider?.id) {
        if (editingProvider != null) onFetchExistingCatalog(editingProvider.id)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        when (val currentStep = step) {
            ProviderSheetStep.PickProvider -> PickProviderContent(
                onPickPreset = { preset ->
                    name = preset.label
                    baseUrl = preset.baseUrl
                    apiKey = ""
                    selectedModels = emptyList()
                    searchQuery = ""
                    manualModelId = ""
                    onClearCatalog()
                    step = ProviderSheetStep.Configure(preset)
                },
                onPickCustom = {
                    name = ""
                    baseUrl = ""
                    apiKey = ""
                    selectedModels = emptyList()
                    searchQuery = ""
                    manualModelId = ""
                    onClearCatalog()
                    step = ProviderSheetStep.Configure(null)
                },
            )
            is ProviderSheetStep.Configure -> ConfigureProviderContent(
                preset = currentStep.preset,
                editingProvider = editingProvider,
                state = state,
                name = name,
                baseUrl = baseUrl,
                apiKey = apiKey,
                selectedModels = selectedModels,
                searchQuery = searchQuery,
                manualModelId = manualModelId,
                onNameChange = { name = it; onClearError() },
                onBaseUrlChange = { baseUrl = it; onClearError() },
                onApiKeyChange = { apiKey = it; onClearError() },
                onSearchChange = { searchQuery = it },
                onManualModelIdChange = { manualModelId = it },
                onBack = if (editingProvider == null) {
                    {
                        onClearCatalog()
                        step = ProviderSheetStep.PickProvider
                    }
                } else {
                    null
                },
                onConnect = {
                    if (editingProvider != null && apiKey.isBlank() && baseUrl.trim() == editingProvider.baseUrl) {
                        onFetchExistingCatalog(editingProvider.id)
                    } else {
                        onFetchCatalog(baseUrl, apiKey)
                    }
                },
                onToggleModel = { option ->
                    onClearError()
                    selectedModels = if (selectedModels.any { it.id == option.id }) {
                        selectedModels.filterNot { it.id == option.id }
                    } else {
                        selectedModels + option
                    }
                },
                onAddManualModel = {
                    val trimmed = manualModelId.trim()
                    if (trimmed.isNotEmpty()) {
                        onClearError()
                        if (selectedModels.none { it.id == trimmed }) {
                            selectedModels = selectedModels + ModelOption(id = trimmed, label = trimmed)
                        }
                        manualModelId = ""
                    }
                },
                onSave = {
                    onSaveProvider(
                        editingProvider?.id,
                        currentStep.preset,
                        name,
                        baseUrl,
                        apiKey.ifBlank { null },
                        selectedModels,
                    )
                },
                onRequestRemove = if (editingProvider != null) {
                    { confirmRemove = true }
                } else {
                    null
                },
            )
        }
    }

    if (confirmRemove && editingProvider != null) {
        DeleteSheet(
            title = "Remove provider?",
            item = editingProvider.name,
            detail = routeHost(editingProvider.baseUrl),
            confirmLabel = "Remove",
            onConfirm = {
                confirmRemove = false
                onRemoveProvider(editingProvider.id)
            },
            onDismiss = { confirmRemove = false },
        )
    }
}

@Composable
private fun PickProviderContent(
    onPickPreset: (ProviderPreset) -> Unit,
    onPickCustom: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp),
    ) {
        Text(
            text = "Add provider",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        ProviderPreset.entries.forEach { preset ->
            ProviderChoiceRow(
                title = preset.label,
                subtitle = routeHost(preset.baseUrl),
                enabled = true,
                onClick = { onPickPreset(preset) },
            )
            SettingsDivider()
        }
        ProviderChoiceRow(
            title = "Custom",
            subtitle = "OpenAI-compatible API",
            enabled = true,
            onClick = onPickCustom,
        )
    }
}

@Composable
private fun ProviderChoiceRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (enabled) {
            Icon(
                imageVector = MaterialSymbols.Outlined.Chevron_right,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConfigureProviderContent(
    preset: ProviderPreset?,
    editingProvider: ProviderSummary?,
    state: AssistantSettingsUiState,
    name: String,
    baseUrl: String,
    apiKey: String,
    selectedModels: List<ModelOption>,
    searchQuery: String,
    manualModelId: String,
    onNameChange: (String) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onManualModelIdChange: (String) -> Unit,
    onBack: (() -> Unit)?,
    onConnect: () -> Unit,
    onToggleModel: (ModelOption) -> Unit,
    onAddManualModel: () -> Unit,
    onSave: () -> Unit,
    onRequestRemove: (() -> Unit)?,
) {
    val isEditing = editingProvider != null
    val title = editingProvider?.name ?: preset?.label ?: "Custom"
    // A saved key is only ever sent to the URL it was entered for.
    val keyNeededAgain = editingProvider?.hasApiKey == true && baseUrl.trim().trimEnd('/') != editingProvider.baseUrl
    val apiKeyPlaceholder = when {
        keyNeededAgain -> "Required for the new URL"
        editingProvider?.hasApiKey == true -> "Saved — enter to replace"
        preset != null -> "API key"
        else -> "Optional"
    }
    val filteredCatalog = remember(state.catalogModels, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            state.catalogModels
        } else {
            state.catalogModels.filter { option ->
                option.id.contains(query, ignoreCase = true) || option.label.contains(query, ignoreCase = true)
            }
        }
    }
    val selectedIds = remember(selectedModels) { selectedModels.mapTo(mutableSetOf()) { it.id } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(MaterialSymbols.Outlined.Arrow_back, contentDescription = "Back")
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (state.isSavingProvider) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            TextButton(
                onClick = onSave,
                enabled = canSaveProvider(baseUrl, selectedModels) && !state.isSavingProvider,
            ) {
                Text("Save", fontWeight = FontWeight.SemiBold)
            }
        }

        if (preset == null) {
            ProviderTextField(
                value = baseUrl,
                onValueChange = onBaseUrlChange,
                label = "Base URL",
                placeholder = "https://api.example.com/v1",
                keyboardType = KeyboardType.Uri,
            )
            ProviderTextField(
                value = name,
                onValueChange = onNameChange,
                label = "Name",
                placeholder = "Optional",
                keyboardType = KeyboardType.Text,
            )
        }

        ProviderTextField(
            value = apiKey,
            onValueChange = onApiKeyChange,
            label = if (keyNeededAgain) "Enter API key again" else "API key",
            placeholder = apiKeyPlaceholder,
            keyboardType = KeyboardType.Password,
            masked = true,
        )

        FilledTonalButton(
            onClick = onConnect,
            enabled = canFetchCatalog(baseUrl) && !state.isFetchingCatalog,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        ) {
            if (state.isFetchingCatalog) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Loading models")
            } else {
                Text(if (isEditing || state.catalogModels.isNotEmpty()) "Refresh models" else "Connect")
            }
        }

        state.catalogError?.let { error ->
            Text(text = error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }

        if (selectedModels.isNotEmpty()) {
            Text(
                text = "Selected (${selectedModels.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                selectedModels.forEach { option ->
                    SelectedModelChip(label = option.label, onRemove = { onToggleModel(option) })
                }
            }
        }

        if (state.catalogModels.isNotEmpty()) {
            TextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search models") },
                singleLine = true,
                leadingIcon = { Icon(MaterialSymbols.Outlined.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(MaterialSymbols.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = settingsTextFieldColors(),
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                val visible = filteredCatalog.take(MAX_VISIBLE_CATALOG_MODELS)
                visible.forEach { option ->
                    CatalogModelRow(
                        option = option,
                        checked = option.id in selectedIds,
                        onToggle = { onToggleModel(option) },
                    )
                }
                if (filteredCatalog.size > MAX_VISIBLE_CATALOG_MODELS) {
                    Text(
                        text = "Showing $MAX_VISIBLE_CATALOG_MODELS of ${filteredCatalog.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
                if (filteredCatalog.isEmpty()) {
                    Text(
                        text = "No matching models",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = manualModelId,
                onValueChange = onManualModelIdChange,
                placeholder = { Text("Add model ID") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = settingsTextFieldColors(),
            )
            TextButton(
                onClick = onAddManualModel,
                enabled = manualModelId.isNotBlank(),
            ) {
                Text("Add")
            }
        }

        state.saveProviderError?.let { error ->
            Text(text = error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }

        if (onRequestRemove != null) {
            SettingsDivider()
            TextButton(
                onClick = onRequestRemove,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("Remove provider", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun SelectedModelChip(label: String, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        onClick = onRemove,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = MaterialSymbols.Outlined.Close,
                contentDescription = "Remove $label",
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun CatalogModelRow(option: ModelOption, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (option.label != option.id) {
                Text(
                    text = option.id,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ProviderTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    keyboardType: KeyboardType,
    masked: Boolean = false,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = settingsTextFieldColors(),
    )
}
