package app.kinetic.workout.assistant

import app.kinetic.workout.domain.model.MuscleGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Per-device assistant configuration. Never part of app backups; secrets stay in platform secure storage. */
data class AssistantState(
    val enabled: Boolean = false,
    val providers: List<ProviderSummary> = emptyList(),
    val active: ModelRef? = null,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.Default,
)

@Serializable
enum class ProviderPreset(val label: String, val baseUrl: String) {
    Meta("Meta", "https://api.meta.ai/v1"),
    OpenAI("OpenAI", "https://api.openai.com/v1"),
    OpenRouter("OpenRouter", "https://openrouter.ai/api/v1"),
    Gemini("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai"),
}

@Serializable
enum class ThinkingLevel(val label: String, val apiValue: String?) {
    Default("Default", null),
    Low("Low", "low"),
    Medium("Medium", "medium"),
    High("High", "high"),
}

data class ProviderSummary(
    val id: String,
    val preset: ProviderPreset?,
    val name: String,
    val baseUrl: String,
    val hasApiKey: Boolean,
    val models: List<ModelOption>,
)

data class ModelOption(val id: String, val label: String)

@Serializable
sealed interface ModelRef {
    @Serializable
    data class Provider(val providerId: String, val model: String) : ModelRef

    /** Legacy ref kept only for deserializing older StoredConfig documents during migration. */
    @Serializable
    data class Custom(val id: String) : ModelRef

    /**
     * Legacy ref to the removed account sign-in provider, kept only so older StoredConfig documents still
     * decode. Migrated away on load; never selectable.
     */
    @Serializable
    @SerialName("app.kinetic.workout.assistant.ModelRef.ChatGpt")
    data class RemovedAccount(val model: String) : ModelRef
}

sealed interface AssistantFailure {
    data object Cancelled : AssistantFailure
    data object Unsupported : AssistantFailure
    data object NoModel : AssistantFailure
    data object Network : AssistantFailure
    data object Unauthorized : AssistantFailure
    data object UsageLimit : AssistantFailure
    data object InvalidInput : AssistantFailure
    data class Provider(val message: String) : AssistantFailure
}

sealed interface AssistantOutcome<out T> {
    data class Success<T>(val value: T) : AssistantOutcome<T>
    data class Failure(val reason: AssistantFailure) : AssistantOutcome<Nothing>
}

interface AssistantSettings {
    val state: StateFlow<AssistantState>

    suspend fun setEnabled(enabled: Boolean)

    suspend fun fetchProviderModels(baseUrl: String, apiKey: String): AssistantOutcome<List<ModelOption>>

    suspend fun fetchProviderModels(providerId: String): AssistantOutcome<List<ModelOption>>

    suspend fun saveProvider(
        id: String?,
        preset: ProviderPreset?,
        name: String,
        baseUrl: String,
        apiKey: String?,
        models: List<ModelOption>,
    ): AssistantOutcome<ProviderSummary>

    suspend fun removeProvider(id: String)

    suspend fun select(model: ModelRef)

    suspend fun setThinkingLevel(level: ThinkingLevel)
}

data class ToolCall(val id: String, val name: String, val arguments: String)

/** An image attached to a user message. [bytes] are already downscaled, encoded as [mimeType] (JPEG or PNG). */
class ChatImage(val mimeType: String, val bytes: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is ChatImage && other.mimeType == mimeType && other.bytes.contentEquals(bytes)

    override fun hashCode(): Int = 31 * mimeType.hashCode() + bytes.contentHashCode()
}

sealed interface ChatItem {
    data class User(val text: String, val images: List<ChatImage> = emptyList()) : ChatItem
    data class Assistant(val text: String, val toolCalls: List<ToolCall> = emptyList()) : ChatItem
    data class ToolResult(val callId: String, val name: String, val output: String) : ChatItem
}

/**
 * A write the model wants to make. [summary] is short user-facing copy, e.g. "Log bodyweight 80 kg". Larger writes
 * add a [title], e.g. "Create routine", and a [preview] of everything that would be saved or changed. A new routine
 * has a [routine] instead of a [preview].
 */
data class ToolApproval(
    val toolName: String,
    val summary: String,
    val title: String? = null,
    val kind: ApprovalKind = ApprovalKind.Normal,
    val preview: List<ApprovalSection> = emptyList(),
    val routine: RoutinePreview? = null,
)

/** [Destructive] writes delete one item and are confirmed with a red Delete button. */
enum class ApprovalKind { Normal, Destructive }

data class ApprovalSection(val rows: List<ApprovalRow>)

/** One preview line. [before] is set only for changes, which read "before → detail". */
data class ApprovalRow(val label: String, val detail: String? = null, val before: String? = null)

/** A routine to be created; null [weeks] is indefinite. */
data class RoutinePreview(
    val description: String?,
    val weeks: Int?,
    val deloadWeeks: Set<Int>,
    val deloadEveryWeeks: Int?,
    val becomesActive: Boolean,
    val workouts: List<WorkoutPreview>,
)

/** [muscleSets] counts working sets by primary muscle; [heatScores] also credits secondary muscles. */
data class WorkoutPreview(
    val name: String,
    val description: String?,
    val muscleSets: Map<MuscleGroup, Int>,
    val heatScores: Map<MuscleGroup, Double>,
    val exercises: List<ExercisePreview>,
)

/** [sets] is short, e.g. "3 × 8"; [extra] holds everything else that is set, such as warm-ups, weight and notes. */
data class ExercisePreview(val name: String, val sets: String, val restSeconds: Long, val extra: String?)

sealed interface AgentEvent {
    data class TextDelta(val text: String) : AgentEvent

    /**
     * The model is working before (or between) visible output. Emitted when each model round starts with
     * [summary] null, then again with the reasoning summary so far whenever the provider streams one.
     */
    data class Thinking(val summary: String? = null) : AgentEvent

    /** [label] is short user-facing copy, e.g. "Reading history". */
    data class ToolRunning(val label: String) : AgentEvent

    /** Items the run just finished, so they can show before it ends. The final event repeats them. */
    data class ItemsAdded(val items: List<ChatItem>) : AgentEvent

    /** Every item of the run, to append to the transcript once it ends. */
    data class Completed(val items: List<ChatItem>) : AgentEvent

    /** Run ended early; [items] holds whatever completed before the failure. */
    data class Failed(val reason: AssistantFailure, val items: List<ChatItem>) : AgentEvent
}

interface AssistantAgent {
    /** Runs model/tool rounds on the active model until the model stops calling tools. Writes wait for [approve]. */
    fun run(history: List<ChatItem>, approve: suspend (ToolApproval) -> Boolean): Flow<AgentEvent>
}

data class ConversationSummary(val id: String, val title: String, val updatedAt: Instant)

data class Conversation(val id: String, val title: String, val items: List<ChatItem>)

/** Saved chats, per device and outside backups. [title] is the first user message on one line. */
interface AssistantConversations {
    /** Newest first; empty until loaded. */
    val summaries: StateFlow<List<ConversationSummary>>

    /** The most recently updated conversation, once loading finishes. */
    suspend fun latest(): Conversation?

    suspend fun load(id: String): Conversation?

    /** Replaces the conversation's items, creating it when [id] is null. Returns its id. */
    suspend fun save(id: String?, items: List<ChatItem>): String

    suspend fun delete(id: String)

    suspend fun deleteAll()
}
