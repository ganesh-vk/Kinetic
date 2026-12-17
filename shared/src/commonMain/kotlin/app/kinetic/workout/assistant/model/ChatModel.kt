package app.kinetic.workout.assistant.model

import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantOutcome
import app.kinetic.workout.assistant.ChatImage
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.ToolCall
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

/** A function tool offered to the model; [parameters] is a JSON schema object. */
internal data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)

internal sealed interface ModelEvent {
    data class TextDelta(val text: String) : ModelEvent

    data class ToolCallDone(val call: ToolCall) : ModelEvent

    /** The reasoning summary so far: the current summary part, which restarts when a new part begins. */
    data class Reasoning(val summary: String) : ModelEvent

    /** The model finished its turn successfully. */
    data object Done : ModelEvent

    data class Failed(val reason: AssistantFailure) : ModelEvent
}

/** One streamed model turn. The flow ends after [ModelEvent.Done] or [ModelEvent.Failed]. */
internal interface ChatModel {
    fun stream(instructions: String, history: List<ChatItem>, tools: List<ToolSpec>): Flow<ModelEvent>
}

/** Resolves the selected model and its credentials for one agent run. */
internal fun interface ModelResolver {
    suspend fun activeModel(): AssistantOutcome<ChatModel>
}

/** The image inline as a `data:` URL, the form both request formats accept. */
@OptIn(ExperimentalEncodingApi::class)
internal fun ChatImage.dataUrl(): String = "data:$mimeType;base64,${Base64.encode(bytes)}"
