package app.kinetic.workout.assistant.settings

import app.kinetic.workout.assistant.AssistantState
import app.kinetic.workout.assistant.ModelOption
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ProviderPreset
import app.kinetic.workout.assistant.ProviderSummary
import app.kinetic.workout.assistant.model.AssistantJson
import io.ktor.http.parseUrl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Serialized read-modify-write access to the [StoredConfig], loaded once off the main thread. */
internal class AssistantStore(
    private val secureStore: SecureStore,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val mutex = Mutex()
    private val config = MutableStateFlow(StoredConfig())
    private val publicState = MutableStateFlow(AssistantState())
    private val loaded = CoroutineScope(SupervisorJob() + dispatcher).async {
        val stored = decode(secureStore.read())
        config.value = stored
        publicState.value = stored.toState()
    }

    val state: StateFlow<AssistantState> = publicState.asStateFlow()

    suspend fun current(): StoredConfig {
        loaded.await()
        return config.value
    }

    suspend fun update(transform: (StoredConfig) -> StoredConfig): StoredConfig {
        loaded.await()
        return mutex.withLock {
            val previous = config.value
            val next = transform(previous)
            if (next != previous) {
                withContext(dispatcher + NonCancellable) {
                    secureStore.write(AssistantJson.encodeToString(StoredConfig.serializer(), next))
                    config.value = next
                    publicState.value = next.toState()
                }
            }
            next
        }
    }

    private fun decode(text: String?): StoredConfig {
        if (text.isNullOrBlank()) return StoredConfig()
        return try {
            migrateLegacyConfig(AssistantJson.decodeFromString(StoredConfig.serializer(), text)).withoutRemovedAccount()
        } catch (ignored: IllegalArgumentException) {
            // Includes SerializationException: an unreadable document starts over rather than blocking the assistant.
            StoredConfig()
        }
    }
}

internal fun migrateLegacyConfig(stored: StoredConfig): StoredConfig {
    if (stored.customModels.isEmpty() || stored.providers.isNotEmpty()) return stored
    val remapped = mutableMapOf<String, ModelRef.Provider>()
    val providers = stored.customModels
        .groupBy { (normalizedBaseUrl(it.baseUrl) ?: it.baseUrl.trim()) to it.apiKey.trim() }
        .mapNotNull { (key, entries) ->
            val (url, apiKey) = key
            val preset = ProviderPreset.entries.firstOrNull { preset -> preset.baseUrl.equals(url, ignoreCase = true) }
            val name = preset?.label ?: parseUrl(url)?.host?.takeIf { it.isNotBlank() } ?: url
            val providerId = entries.first().id
            val models = entries.mapNotNull { entry ->
                val modelId = entry.model.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                remapped[entry.id] = ModelRef.Provider(providerId, modelId)
                StoredModel(modelId, modelId)
            }.distinctBy { it.id }
            if (models.isEmpty()) return@mapNotNull null
            StoredProvider(
                id = providerId,
                preset = preset,
                name = name,
                baseUrl = url,
                apiKey = apiKey,
                models = models,
            )
        }
    val selected = when (val current = stored.selected) {
        is ModelRef.Custom -> remapped[current.id]
        else -> current
    }
    return stored.copy(providers = providers, customModels = emptyList(), selected = selected)
}

/** A selection of the removed account provider falls back to the first provider model, or none. */
internal fun StoredConfig.withoutRemovedAccount(): StoredConfig {
    if (selected !is ModelRef.RemovedAccount) return this
    val fallback = providers.firstNotNullOfOrNull { provider ->
        provider.models.firstOrNull()?.let { ModelRef.Provider(provider.id, it.id) }
    }
    return copy(selected = fallback)
}

internal fun StoredProvider.toSummary(): ProviderSummary = ProviderSummary(
    id = id,
    preset = preset,
    name = name,
    baseUrl = baseUrl,
    hasApiKey = apiKey.isNotBlank(),
    models = models.map { ModelOption(it.id, it.label) },
)

internal fun StoredConfig.toState(): AssistantState = AssistantState(
    enabled = enabled,
    providers = providers.map { it.toSummary() },
    active = selected,
    thinkingLevel = thinkingLevel,
)
