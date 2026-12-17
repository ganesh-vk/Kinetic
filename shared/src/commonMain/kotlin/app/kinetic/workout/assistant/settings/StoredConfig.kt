package app.kinetic.workout.assistant.settings

import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ProviderPreset
import app.kinetic.workout.assistant.ThinkingLevel
import kotlinx.serialization.Serializable

/** Platform secret storage for one small JSON document. Implementations block; call them off the main thread. */
internal interface SecureStore {
    fun read(): String?

    fun write(value: String)
}

/** The whole per-device assistant document, kept only in [SecureStore]. */
@Serializable
internal data class StoredConfig(
    val enabled: Boolean = false,
    val selected: ModelRef? = null,
    val providers: List<StoredProvider> = emptyList(),
    val thinkingLevel: ThinkingLevel = ThinkingLevel.Default,
    /** Legacy custom models kept for one-time migration into [providers]. */
    val customModels: List<StoredCustomModel> = emptyList(),
)

@Serializable
internal data class StoredProvider(
    val id: String,
    val preset: ProviderPreset? = null,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val models: List<StoredModel> = emptyList(),
)

@Serializable
internal data class StoredCustomModel(val id: String, val baseUrl: String, val apiKey: String, val model: String)

@Serializable
internal data class StoredModel(val id: String, val label: String)
