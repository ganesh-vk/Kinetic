package app.kinetic.workout.assistant.settings

import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantOutcome
import app.kinetic.workout.assistant.AssistantSettings
import app.kinetic.workout.assistant.AssistantState
import app.kinetic.workout.assistant.ModelOption
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ProviderPreset
import app.kinetic.workout.assistant.ProviderSummary
import app.kinetic.workout.assistant.ThinkingLevel
import app.kinetic.workout.assistant.model.ChatCompletionsModel
import app.kinetic.workout.assistant.model.ChatModel
import app.kinetic.workout.assistant.model.ModelResolver
import app.kinetic.workout.assistant.model.fetchOpenAiModels
import io.ktor.client.HttpClient
import io.ktor.http.parseUrl
import kotlinx.coroutines.flow.StateFlow
import kotlin.uuid.Uuid

private val HTTP_SCHEMES = listOf("http://", "https://")

/** Validates a user-entered base URL: http(s), parseable and with a host. Returns the trimmed URL without trailing slashes. */
internal fun normalizedBaseUrl(baseUrl: String): String? {
    val trimmed = baseUrl.trim().trimEnd('/')
    if (HTTP_SCHEMES.none { trimmed.startsWith(it, ignoreCase = true) }) return null
    val parsed = parseUrl(trimmed) ?: return null
    return trimmed.takeIf { parsed.host.isNotBlank() }
}

internal class DefaultAssistantSettings(
    private val store: AssistantStore,
    private val client: HttpClient,
) : AssistantSettings, ModelResolver {
    override val state: StateFlow<AssistantState> = store.state

    override suspend fun setEnabled(enabled: Boolean) {
        store.update { it.copy(enabled = enabled) }
    }

    override suspend fun fetchProviderModels(baseUrl: String, apiKey: String): AssistantOutcome<List<ModelOption>> =
        fetchOpenAiModels(client, baseUrl, apiKey)

    override suspend fun fetchProviderModels(providerId: String): AssistantOutcome<List<ModelOption>> {
        val provider = store.current().providers.firstOrNull { it.id == providerId }
            ?: return AssistantOutcome.Failure(AssistantFailure.InvalidInput)
        return fetchOpenAiModels(client, provider.baseUrl, provider.apiKey)
    }

    override suspend fun saveProvider(
        id: String?,
        preset: ProviderPreset?,
        name: String,
        baseUrl: String,
        apiKey: String?,
        models: List<ModelOption>,
    ): AssistantOutcome<ProviderSummary> {
        val url = normalizedBaseUrl(baseUrl) ?: return AssistantOutcome.Failure(AssistantFailure.InvalidInput)
        val cleanedModels = models.mapNotNull { option ->
            val modelId = option.id.trim()
            if (modelId.isEmpty()) null else StoredModel(modelId, option.label.trim().ifEmpty { modelId })
        }.distinctBy { it.id }
        if (cleanedModels.isEmpty()) return AssistantOutcome.Failure(AssistantFailure.InvalidInput)
        val displayName = name.trim().ifEmpty {
            preset?.label ?: parseUrl(url)?.host?.takeIf { it.isNotBlank() } ?: url
        }
        var saved: StoredProvider? = null
        store.update { config ->
            val existing = id?.let { targetId -> config.providers.firstOrNull { it.id == targetId } }
            if (id != null && existing == null) return@update config
            val provider = StoredProvider(
                id = existing?.id ?: Uuid.random().toString(),
                preset = preset,
                name = displayName,
                baseUrl = url,
                // A saved key only ever goes to the address it was entered for; a new address needs it typed again.
                apiKey = apiKey?.trim() ?: existing?.takeIf { it.baseUrl == url }?.apiKey.orEmpty(),
                models = cleanedModels,
            )
            saved = provider
            val providers = if (existing != null) {
                config.providers.map { if (it.id == provider.id) provider else it }
            } else {
                config.providers + provider
            }
            val selected = nextSelectionForProvider(config.selected, provider)
            config.copy(providers = providers, selected = selected)
        }
        val provider = saved ?: return AssistantOutcome.Failure(AssistantFailure.InvalidInput)
        return AssistantOutcome.Success(provider.toSummary())
    }

    override suspend fun removeProvider(id: String) {
        store.update { config ->
            val remaining = config.providers.filterNot { it.id == id }
            val selected = if (config.selected is ModelRef.Provider && config.selected.providerId == id) {
                remaining.firstProviderModel()
            } else {
                config.selected
            }
            config.copy(providers = remaining, selected = selected)
        }
    }

    override suspend fun select(model: ModelRef) {
        store.update { config ->
            val known = when (model) {
                is ModelRef.Provider -> config.providers.any { it.id == model.providerId && it.models.any { m -> m.id == model.model } }
                is ModelRef.Custom, is ModelRef.RemovedAccount -> false
            }
            if (known) config.copy(selected = model) else config
        }
    }

    override suspend fun setThinkingLevel(level: ThinkingLevel) {
        store.update { it.copy(thinkingLevel = level) }
    }

    override suspend fun activeModel(): AssistantOutcome<ChatModel> {
        val config = store.current()
        if (!config.enabled) return AssistantOutcome.Failure(AssistantFailure.Unsupported)
        val model: ChatModel? = when (val selected = config.selected) {
            null, is ModelRef.Custom, is ModelRef.RemovedAccount -> null
            is ModelRef.Provider -> config.providers
                .firstOrNull { it.id == selected.providerId && it.models.any { m -> m.id == selected.model } }
                ?.let { provider ->
                    ChatCompletionsModel(client, provider.baseUrl, provider.apiKey, selected.model, config.thinkingLevel)
                }
        }
        return if (model == null) AssistantOutcome.Failure(AssistantFailure.NoModel) else AssistantOutcome.Success(model)
    }

    private fun nextSelectionForProvider(current: ModelRef?, provider: StoredProvider): ModelRef? {
        val firstModel = provider.models.firstOrNull()?.let { ModelRef.Provider(provider.id, it.id) }
        return when {
            current == null -> firstModel
            current is ModelRef.Provider && current.providerId == provider.id && provider.models.none { it.id == current.model } -> firstModel
            else -> current
        }
    }
}

private fun List<StoredProvider>.firstProviderModel(): ModelRef.Provider? =
    firstNotNullOfOrNull { provider -> provider.models.firstOrNull()?.let { ModelRef.Provider(provider.id, it.id) } }
