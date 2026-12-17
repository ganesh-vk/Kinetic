package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.assistant.AgentEvent
import app.kinetic.workout.assistant.AssistantAgent
import app.kinetic.workout.assistant.AssistantConversations
import app.kinetic.workout.assistant.AssistantOutcome
import app.kinetic.workout.assistant.AssistantSettings
import app.kinetic.workout.assistant.AssistantState
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.Conversation
import app.kinetic.workout.assistant.ConversationSummary
import app.kinetic.workout.assistant.ModelOption
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ProviderPreset
import app.kinetic.workout.assistant.ProviderSummary
import app.kinetic.workout.assistant.ThinkingLevel
import app.kinetic.workout.assistant.ToolApproval
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.Instant

internal val metaReady = AssistantState(
    enabled = true,
    providers = listOf(
        ProviderSummary(
            id = "p2",
            preset = ProviderPreset.Meta,
            name = "Meta",
            baseUrl = "https://api.meta.ai/v1",
            hasApiKey = true,
            models = listOf(ModelOption("muse", "Muse")),
        ),
    ),
    active = ModelRef.Provider("p2", "muse"),
)

internal val customReady = AssistantState(
    enabled = true,
    providers = listOf(
        ProviderSummary(
            id = "p1",
            preset = ProviderPreset.OpenRouter,
            name = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            hasApiKey = true,
            models = listOf(ModelOption("openai/gpt-5", "openai/gpt-5")),
        ),
    ),
    active = ModelRef.Provider("p1", "openai/gpt-5"),
)

internal data class SaveProviderCall(
    val id: String?,
    val preset: ProviderPreset?,
    val name: String,
    val baseUrl: String,
    val apiKey: String?,
    val models: List<ModelOption>,
)

internal class FakeAssistantSettings(
    initial: AssistantState = AssistantState(),
) : AssistantSettings {
    override val state = MutableStateFlow(initial)
    var catalogResult: AssistantOutcome<List<ModelOption>> = AssistantOutcome.Success(emptyList())
    val catalogCalls = mutableListOf<Pair<String, String>>()
    val providerCatalogCalls = mutableListOf<String>()
    var saveProviderResult: AssistantOutcome<ProviderSummary>? = null
    val saveProviderCalls = mutableListOf<SaveProviderCall>()
    val selected = mutableListOf<ModelRef>()
    val removedProviders = mutableListOf<String>()
    val thinkingLevels = mutableListOf<ThinkingLevel>()

    override suspend fun setEnabled(enabled: Boolean) {
        state.update { it.copy(enabled = enabled) }
    }

    override suspend fun fetchProviderModels(baseUrl: String, apiKey: String): AssistantOutcome<List<ModelOption>> {
        catalogCalls += baseUrl to apiKey
        return catalogResult
    }

    override suspend fun fetchProviderModels(providerId: String): AssistantOutcome<List<ModelOption>> {
        providerCatalogCalls += providerId
        return catalogResult
    }

    override suspend fun saveProvider(
        id: String?,
        preset: ProviderPreset?,
        name: String,
        baseUrl: String,
        apiKey: String?,
        models: List<ModelOption>,
    ): AssistantOutcome<ProviderSummary> {
        saveProviderCalls += SaveProviderCall(id, preset, name, baseUrl, apiKey, models)
        val result = saveProviderResult ?: AssistantOutcome.Success(
            ProviderSummary(
                id = id ?: "new",
                preset = preset,
                name = name,
                baseUrl = baseUrl,
                hasApiKey = !apiKey.isNullOrBlank() || (id != null && state.value.providers.any { it.id == id && it.hasApiKey }),
                models = models,
            ),
        )
        if (result is AssistantOutcome.Success) {
            state.update { current ->
                val without = current.providers.filterNot { it.id == result.value.id }
                current.copy(providers = without + result.value)
            }
        }
        return result
    }

    override suspend fun removeProvider(id: String) {
        removedProviders += id
        state.update { current ->
            val remaining = current.providers.filterNot { it.id == id }
            val active = current.active?.takeUnless { it is ModelRef.Provider && it.providerId == id }
            current.copy(providers = remaining, active = active)
        }
    }

    override suspend fun select(model: ModelRef) {
        selected += model
        state.update { it.copy(active = model) }
    }

    override suspend fun setThinkingLevel(level: ThinkingLevel) {
        thinkingLevels += level
        state.update { it.copy(thinkingLevel = level) }
    }
}

internal class FakeAssistantAgent(
    var script: suspend FlowCollector<AgentEvent>.(approve: suspend (ToolApproval) -> Boolean) -> Unit = {},
) : AssistantAgent {
    val histories = mutableListOf<List<ChatItem>>()

    override fun run(history: List<ChatItem>, approve: suspend (ToolApproval) -> Boolean): Flow<AgentEvent> {
        histories += history
        val current = script
        return flow { current(this, approve) }
    }
}

/** Conversations newest first; [saves] records every save as (id passed, items). */
internal class FakeAssistantConversations(initial: List<Conversation> = emptyList()) : AssistantConversations {
    val stored = initial.toMutableList()
    val saves = mutableListOf<Pair<String?, List<ChatItem>>>()
    private var nextId = 0
    override val summaries = MutableStateFlow(summariesOf(stored))

    override suspend fun latest(): Conversation? = stored.firstOrNull()

    override suspend fun load(id: String): Conversation? = stored.firstOrNull { it.id == id }

    override suspend fun save(id: String?, items: List<ChatItem>): String {
        saves += id to items
        val conversationId = id ?: "chat-${++nextId}"
        val title = items.filterIsInstance<ChatItem.User>().firstOrNull()?.text.orEmpty()
        stored.removeAll { it.id == conversationId }
        stored.add(0, Conversation(conversationId, title, items))
        summaries.value = summariesOf(stored)
        return conversationId
    }

    override suspend fun delete(id: String) {
        stored.removeAll { it.id == id }
        summaries.value = summariesOf(stored)
    }

    override suspend fun deleteAll() {
        stored.clear()
        summaries.value = emptyList()
    }

    private fun summariesOf(conversations: List<Conversation>) =
        conversations.map { ConversationSummary(it.id, it.title, Instant.fromEpochMilliseconds(0)) }
}
