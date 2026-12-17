package app.kinetic.workout.assistant.model

import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantOutcome
import app.kinetic.workout.assistant.ChatImage
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.ThinkingLevel
import app.kinetic.workout.assistant.ToolCall
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val REASONING = "reasoning"

/**
 * OpenAI Responses API streaming adapter. Requests are stateless:
 * `store:false`, full history in `input`, and no sampling or output-limit parameters. Reasoning summaries are
 * requested; a 400 that mentions reasoning (a non-reasoning model, or an organization not allowed summaries)
 * is retried once without them. [authHeaders] supplies fresh credentials; it is asked once more with
 * `forceRefresh = true` after a 401.
 */
internal class ResponsesModel(
    private val client: HttpClient,
    private val endpoint: String,
    private val model: String,
    private val thinkingLevel: ThinkingLevel = ThinkingLevel.Default,
    private val authHeaders: suspend (forceRefresh: Boolean) -> AssistantOutcome<Map<String, String>>,
) : ChatModel {
    override fun stream(instructions: String, history: List<ChatItem>, tools: List<ToolSpec>): Flow<ModelEvent> = flow {
        attempt(responsesBody(model, instructions, history, tools, thinkingLevel), refreshed = false)
    }

    private suspend fun FlowCollector<ModelEvent>.attempt(body: JsonObject, refreshed: Boolean) {
        val headers = when (val auth = authHeaders(refreshed)) {
            is AssistantOutcome.Success -> auth.value
            is AssistantOutcome.Failure -> {
                emit(ModelEvent.Failed(auth.reason))
                return
            }
        }
        var retryAuthorized = false
        var withoutReasoning: JsonObject? = null
        try {
            client.postJsonStream(endpoint, headers, body) { response ->
                when {
                    response.status == HttpStatusCode.Unauthorized && !refreshed -> {
                        retryAuthorized = true
                    }
                    !response.status.isSuccess() -> {
                        val text = response.bodyAsText()
                        if (response.status == HttpStatusCode.BadRequest && REASONING in body && text.contains(REASONING, ignoreCase = true)) {
                            withoutReasoning = JsonObject(body - REASONING)
                        } else {
                            emit(ModelEvent.Failed(httpFailure(response.status, text, planUsage = true)))
                        }
                    }
                    else -> {
                        val parser = ResponsesStreamParser()
                        response.bodyAsChannel().readSseData { data ->
                            parser.accept(data).forEach { emit(it) }
                            !parser.finished
                        }
                        parser.end().forEach { emit(it) }
                    }
                }
            }
        } catch (ignored: IOException) {
            emit(ModelEvent.Failed(AssistantFailure.Network))
        }
        val retryBody = withoutReasoning
        when {
            retryAuthorized -> attempt(body, refreshed = true)
            retryBody != null -> attempt(retryBody, refreshed)
        }
    }
}

internal fun responsesBody(
    model: String,
    instructions: String,
    history: List<ChatItem>,
    tools: List<ToolSpec>,
    thinkingLevel: ThinkingLevel = ThinkingLevel.Default,
): JsonObject =
    buildJsonObject {
        put("model", model)
        put("instructions", instructions)
        putJsonArray("input") { history.forEach { addResponsesItem(it) } }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                tools.forEach { tool ->
                    addJsonObject {
                        put("type", "function")
                        put("name", tool.name)
                        put("description", tool.description)
                        put("parameters", tool.parameters)
                        // Responses tools default to strict schemas, which reject optional parameters.
                        put("strict", false)
                    }
                }
            }
        }
        putJsonObject(REASONING) {
            put("summary", "auto")
            thinkingLevel.apiValue?.let { put("effort", it) }
        }
        put("store", false)
        put("stream", true)
    }

private fun JsonArrayBuilder.addResponsesItem(item: ChatItem) {
    when (item) {
        is ChatItem.User -> addMessage("user", "input_text", item.text, item.images)
        is ChatItem.Assistant -> {
            if (item.text.isNotEmpty()) addMessage("assistant", "output_text", item.text)
            item.toolCalls.forEach { call ->
                addJsonObject {
                    put("type", "function_call")
                    put("call_id", call.id)
                    put("name", call.name)
                    put("arguments", call.arguments)
                }
            }
        }
        is ChatItem.ToolResult -> addJsonObject {
            put("type", "function_call_output")
            put("call_id", item.callId)
            put("output", item.output)
        }
    }
}

private fun JsonArrayBuilder.addMessage(role: String, contentType: String, text: String, images: List<ChatImage> = emptyList()) {
    addJsonObject {
        put("type", "message")
        put("role", role)
        putJsonArray("content") {
            if (text.isNotEmpty() || images.isEmpty()) {
                addJsonObject {
                    put("type", contentType)
                    put("text", text)
                }
            }
            images.forEach { image ->
                addJsonObject {
                    put("type", "input_image")
                    put("image_url", image.dataUrl())
                }
            }
        }
    }
}

/**
 * Turns Responses stream events into [ModelEvent]s. Reasoning summary text is surfaced per summary part;
 * reasoning items themselves and other items are dropped.
 */
internal class ResponsesStreamParser {
    private val summary = StringBuilder()

    var finished = false
        private set

    fun accept(data: String): List<ModelEvent> {
        val event = parseJsonObject(data) ?: return emptyList()
        return when (event["type"].stringOrNull()) {
            "response.output_text.delta" -> listOfNotNull(event["delta"].stringOrNull()?.let { ModelEvent.TextDelta(it) })
            "response.reasoning_summary_part.added" -> {
                summary.clear()
                emptyList()
            }
            "response.reasoning_summary_text.delta" -> listOfNotNull(
                event["delta"].stringOrNull()?.takeIf { it.isNotEmpty() }?.let { ModelEvent.Reasoning(summary.append(it).toString()) },
            )
            "response.output_item.done" -> listOfNotNull(functionCall(event.objectOrNull("item")))
            "response.completed" -> finish(ModelEvent.Done)
            "response.failed" -> finish(ModelEvent.Failed(streamFailure(event.objectOrNull("response")?.objectOrNull("error"))))
            "response.incomplete" -> finish(ModelEvent.Failed(incomplete(event.objectOrNull("response"))))
            "error" -> finish(ModelEvent.Failed(streamFailure(event)))
            else -> emptyList()
        }
    }

    /** Called when the stream closes; a stream without a terminal event was interrupted. */
    fun end(): List<ModelEvent> = if (finished) emptyList() else finish(ModelEvent.Failed(AssistantFailure.Network))

    private fun finish(event: ModelEvent): List<ModelEvent> {
        finished = true
        return listOf(event)
    }

    private fun functionCall(item: JsonObject?): ModelEvent? {
        if (item == null || item["type"].stringOrNull() != "function_call") return null
        val id = item["call_id"].stringOrNull() ?: return null
        val name = item["name"].stringOrNull() ?: return null
        return ModelEvent.ToolCallDone(ToolCall(id, name, item["arguments"].stringOrNull() ?: "{}"))
    }

    private fun streamFailure(error: JsonObject?): AssistantFailure {
        val details = providerError(error)
        return if (isUsageLimitCode(details.code)) {
            AssistantFailure.UsageLimit
        } else {
            AssistantFailure.Provider(details.message ?: "The response failed.")
        }
    }

    private fun incomplete(response: JsonObject?): AssistantFailure {
        val reason = response?.objectOrNull("incomplete_details")?.get("reason").stringOrNull()
        return AssistantFailure.Provider(if (reason == null) "The response was cut short." else "The response was cut short ($reason).")
    }
}
