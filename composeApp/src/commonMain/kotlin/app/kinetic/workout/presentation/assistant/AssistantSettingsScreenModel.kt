package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.assistant.AssistantOutcome
import app.kinetic.workout.assistant.AssistantSettings
import app.kinetic.workout.assistant.AssistantState
import app.kinetic.workout.assistant.ModelOption
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ProviderPreset
import app.kinetic.workout.assistant.ProviderSummary
import app.kinetic.workout.assistant.ThinkingLevel
import app.kinetic.workout.presentation.BaseScreenModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AssistantSettingsUiState(
    val enabled: Boolean = false,
    val providers: List<ProviderSummary> = emptyList(),
    val active: ModelRef? = null,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.Default,
    val activeModelLabel: String? = null,
    val catalogModels: List<ModelOption> = emptyList(),
    val isFetchingCatalog: Boolean = false,
    val catalogError: String? = null,
    val isSavingProvider: Boolean = false,
    val saveProviderError: String? = null,
)

class AssistantSettingsScreenModel(
    private val settings: AssistantSettings,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
) : BaseScreenModel(mainDispatcher) {
    private val _state = MutableStateFlow(
        AssistantSettingsUiState().withSettings(settings.state.value),
    )
    val state: StateFlow<AssistantSettingsUiState> = _state.asStateFlow()
    private var catalogJob: Job? = null

    init {
        scope.launch {
            settings.state.collect { assistant -> _state.update { it.withSettings(assistant) } }
        }
    }

    fun setEnabled(enabled: Boolean) {
        scope.launch { settings.setEnabled(enabled) }
    }

    fun select(ref: ModelRef) {
        scope.launch { settings.select(ref) }
    }

    fun setThinkingLevel(level: ThinkingLevel) {
        scope.launch { settings.setThinkingLevel(level) }
    }

    fun fetchCatalog(baseUrl: String, apiKey: String) {
        if (!canFetchCatalog(baseUrl)) return
        startCatalogFetch { settings.fetchProviderModels(baseUrl.trim(), apiKey.trim()) }
    }

    fun fetchCatalogForProvider(providerId: String) {
        startCatalogFetch { settings.fetchProviderModels(providerId) }
    }

    fun clearCatalog() {
        catalogJob?.cancel()
        catalogJob = null
        _state.update {
            it.copy(
                catalogModels = emptyList(),
                isFetchingCatalog = false,
                catalogError = null,
                saveProviderError = null,
            )
        }
    }

    fun saveProvider(
        id: String?,
        preset: ProviderPreset?,
        name: String,
        baseUrl: String,
        apiKey: String?,
        models: List<ModelOption>,
        onSaved: () -> Unit,
    ) {
        val trimmedUrl = baseUrl.trim()
        val cleanedModels = models
            .mapNotNull { option ->
                val modelId = option.id.trim()
                if (modelId.isEmpty()) null else ModelOption(id = modelId, label = option.label.trim().ifEmpty { modelId })
            }
            .distinctBy { it.id }
        if (!canSaveProvider(trimmedUrl, cleanedModels) || _state.value.isSavingProvider) return
        val resolvedName = name.trim().ifBlank { preset?.label ?: routeHost(trimmedUrl) }
        val normalizedKey = if (id == null) apiKey?.trim().orEmpty() else apiKey?.trim()?.takeIf { it.isNotEmpty() }
        _state.update { it.copy(isSavingProvider = true, saveProviderError = null) }
        scope.launch {
            val outcome = settings.saveProvider(
                id = id,
                preset = preset,
                name = resolvedName,
                baseUrl = trimmedUrl,
                apiKey = normalizedKey,
                models = cleanedModels,
            )
            when (outcome) {
                is AssistantOutcome.Success -> {
                    val saved = outcome.value
                    if (_state.value.activeModelLabel == null) {
                        saved.models.firstOrNull()?.let { first ->
                            settings.select(ModelRef.Provider(saved.id, first.id))
                        }
                    }
                    _state.update { it.copy(isSavingProvider = false) }
                    onSaved()
                }
                is AssistantOutcome.Failure -> _state.update {
                    it.copy(isSavingProvider = false, saveProviderError = providerFailureMessage(outcome.reason))
                }
            }
        }
    }

    fun removeProvider(id: String) {
        scope.launch { settings.removeProvider(id) }
    }

    fun clearSaveProviderError() {
        _state.update { it.copy(saveProviderError = null) }
    }

    private fun startCatalogFetch(fetch: suspend () -> AssistantOutcome<List<ModelOption>>) {
        catalogJob?.cancel()
        _state.update { it.copy(isFetchingCatalog = true, catalogError = null) }
        catalogJob = scope.launch {
            when (val outcome = fetch()) {
                is AssistantOutcome.Success -> _state.update {
                    it.copy(catalogModels = outcome.value, isFetchingCatalog = false, catalogError = null)
                }
                is AssistantOutcome.Failure -> _state.update {
                    it.copy(isFetchingCatalog = false, catalogError = catalogFailureMessage(outcome.reason))
                }
            }
        }
    }
}

private fun AssistantSettingsUiState.withSettings(assistant: AssistantState): AssistantSettingsUiState = copy(
    enabled = assistant.enabled,
    providers = assistant.providers,
    active = assistant.active,
    thinkingLevel = assistant.thinkingLevel,
    activeModelLabel = assistant.activeModelLabel(),
)
