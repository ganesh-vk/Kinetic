package app.kinetic.workout.assistant.model

import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.ThinkingLevel
import app.kinetic.workout.assistant.ToolCall
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val CHAT_COMPLETIONS_PATH = "/chat/completions"
private const val DONE_MARKER = "[DONE]"
private const val REASONING_EFFORT = "reasoning_effort"
private const val REASONING_KEYWORD = "reasoning"

/** Trims, drops trailing slashes and appends `/chat/completions` unless the user already entered it. */
internal fun chatCompletionsUrl(baseUrl: String): String {
    val base = baseUrl.trim().trimEnd('/')
    return if (base.endsWith(CHAT_COMPLETIONS_PATH)) base else base + CHAT_COMPLETIONS_PATH
}

/** Streaming adapter for any OpenAI-compatible Chat Completions provider. */
internal class ChatCompletionsModel(
    private val client: HttpClient,
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    private val thinkingLevel: ThinkingLevel = ThinkingLevel.Default,
) : ChatModel {
    override fun stream(instructions: String, history: List<ChatItem>, tools: List<ToolSpec>): Flow<ModelEvent> = flow {
        val headers = if (apiKey.isBlank()) emptyMap() else mapOf(HttpHeaders.Authorization to "Bearer ${apiKey.trim()}")
        attempt(headers, chatCompletionsBody(model, instructions, history, tools, thinkingLevel))
    }

    private suspend fun FlowCollector<ModelEvent>.attempt(headers: Map<String, String>, body: JsonObject) {
        var withoutReasoningEffort: JsonObject? = null
        try {
            client.postJsonStream(chatCompletionsUrl(baseUrl), headers, body) { response ->
                if (!response.status.isSuccess()) {
                    val text = response.bodyAsText()
                    if (
                        response.status == HttpStatusCode.BadRequest &&
                        REASONING_EFFORT in body &&
                        text.contains(REASONING_KEYWORD, ignoreCase = true)
                    ) {
                        withoutReasoningEffort = JsonObject(body - REASONING_EFFORT)
                    } else {
                        emit(ModelEvent.Failed(httpFailure(response.status, text, planUsage = false)))
                    }
                } else {
                    val parser = ChatCompletionsStreamParser()
                    response.bodyAsChannel().readSseData { data ->
                        parser.accept(data).forEach { emit(it) }
                        !parser.finished
                    }
                    parser.end().forEach { emit(it) }
                }
            }
        } catch (ignored: IOException) {
            emit(ModelEvent.Failed(AssistantFailure.Network))
        }
        withoutReasoningEffort?.let { attempt(headers, it) }
    }
}

internal fun chatCompletionsBody(
    model: String,
    instructions: String,
    history: List<ChatItem>,
    tools: List<ToolSpec>,
    thinkingLevel: ThinkingLevel = ThinkingLevel.Default,
): JsonObject =
    buildJsonObject {
        put("model", model)
        put("stream", true)
        thinkingLevel.apiValue?.let { put(REASONING_EFFORT, it) }
        putJsonArray("messages") {
            addJsonObject {
                put("role", "system")
                put("content", instructions)
            }
            history.forEach { addChatMessage(it) }
        }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                tools.forEach { tool ->
                    addJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.parameters)
                        }
                    }
                }
            }
        }
    }

private fun JsonArrayBuilder.addChatMessage(item: ChatItem) {
    addJsonObject {
        when (item) {
            is ChatItem.User -> {
                put("role", "user")
                if (item.images.isEmpty()) put("content", item.text) else putJsonArray("content") { addUserParts(item) }
            }
            is ChatItem.Assistant -> {
                put("role", "assistant")
                put("content", item.text)
                if (item.toolCalls.isNotEmpty()) {
                    putJsonArray("tool_calls") {
                        item.toolCalls.forEach { call ->
                            addJsonObject {
                                put("id", call.id)
                                put("type", "function")
                                putJsonObject("function") {
                                    put("name", call.name)
                                    put("arguments", call.arguments)
                                }
                            }
                        }
                    }
                }
            }
            is ChatItem.ToolResult -> {
                put("role", "tool")
                put("tool_call_id", item.callId)
                put("content", item.output)
            }
        }
    }
}

private fun JsonArrayBuilder.addUserParts(item: ChatItem.User) {
    if (item.text.isNotEmpty()) {
        addJsonObject {
            put("type", "text")
            put("text", item.text)
        }
    }
    item.images.forEach { image ->
        addJsonObject {
            put("type", "image_url")
            putJsonObject("image_url") { put("url", image.dataUrl()) }
        }
    }
}

/**
 * Accumulates `delta.content`, `delta.reasoning_content` / `delta.reasoning` (DeepSeek, OpenRouter, Groq) and
 * indexed `delta.tool_calls` fragments until `[DONE]` or a finish reason.
 */
internal class ChatCompletionsStreamParser {
    private class PartialCall(var id: String?, var name: String, val arguments: StringBuilder = StringBuilder())

    private val calls = mutableMapOf<Int, PartialCall>()
    private var finishReason: String? = null
    private val reasoning = StringBuilder()

    var finished = false
        private set

    fun accept(data: String): List<ModelEvent> {
        if (data.trim() == DONE_MARKER) return complete()
        val chunk = parseJsonObject(data) ?: return emptyList()
        if (chunk["error"] != null) {
            finished = true
            return listOf(ModelEvent.Failed(AssistantFailure.Provider(providerError(chunk).message ?: "The provider returned an error.")))
        }
        val choice = (chunk["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return emptyList()
        val delta = choice.objectOrNull("delta")
        (delta?.get("tool_calls") as? JsonArray)?.forEach { fragment -> (fragment as? JsonObject)?.let(::addFragment) }
        choice["finish_reason"].stringOrNull()?.let { finishReason = it }
        val thought = (delta?.get("reasoning_content") ?: delta?.get("reasoning")).stringOrNull()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(
            thought?.let { ModelEvent.Reasoning(reasoning.append(it).toString()) },
            delta?.get("content").stringOrNull()?.takeIf { it.isNotEmpty() }?.let { ModelEvent.TextDelta(it) },
        )
    }

    /** Called when the stream closes. Some providers end after a finish reason without `[DONE]`. */
    fun end(): List<ModelEvent> = when {
        finished -> emptyList()
        finishReason != null -> complete()
        else -> {
            finished = true
            listOf(ModelEvent.Failed(AssistantFailure.Network))
        }
    }

    private fun complete(): List<ModelEvent> {
        if (finished) return emptyList()
        finished = true
        val toolCalls = calls.entries.sortedBy { it.key }.mapNotNull { (index, call) ->
            call.name.takeIf { it.isNotBlank() }?.let { name ->
                ModelEvent.ToolCallDone(ToolCall(call.id ?: "call_$index", name, call.arguments.toString().ifBlank { "{}" }))
            }
        }
        return toolCalls + ModelEvent.Done
    }

    private fun addFragment(fragment: JsonObject) {
        val id = fragment["id"].stringOrNull()
        val index = (fragment["index"] as? JsonPrimitive)?.intOrNull
            ?: calls.entries.firstOrNull { id != null && it.value.id == id }?.key
            ?: if (id != null) calls.size else calls.keys.maxOrNull() ?: 0
        val call = calls.getOrPut(index) { PartialCall(id, "") }
        if (call.id == null) call.id = id
        val function = fragment.objectOrNull("function")
        val name = function?.get("name").stringOrNull()
        if (call.name.isEmpty() && !name.isNullOrEmpty()) call.name = name
        function?.get("arguments").stringOrNull()?.let { call.arguments.append(it) }
    }
}
