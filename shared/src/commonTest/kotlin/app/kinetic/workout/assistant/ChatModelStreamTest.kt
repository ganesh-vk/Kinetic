package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.model.ChatCompletionsModel
import app.kinetic.workout.assistant.model.ModelEvent
import app.kinetic.workout.assistant.model.ResponsesModel
import app.kinetic.workout.assistant.model.ToolSpec
import app.kinetic.workout.assistant.model.chatCompletionsBody
import app.kinetic.workout.assistant.model.chatCompletionsUrl
import app.kinetic.workout.assistant.model.readSseData
import app.kinetic.workout.assistant.model.responsesBody
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ChatModelStreamTest {
    private val tools = listOf(ToolSpec("get_history", "History", JsonObject(emptyMap())))
    private val history = listOf(
        ChatItem.User("How was my last bench?"),
        ChatItem.Assistant("", listOf(ToolCall("call_1", "get_history", "{}"))),
        ChatItem.ToolResult("call_1", "get_history", "{\"workouts\":[]}"),
    )

    private fun responses(http: FakeHttp, headers: (Boolean) -> Map<String, String> = { mapOf(HttpHeaders.Authorization to "Bearer token") }) =
        ResponsesModel(http.client, "https://api.openai.com/v1/responses", "gpt-test") { force -> AssistantOutcome.Success(headers(force)) }

    @Test
    fun `responses stream yields text and completed function calls and drops reasoning`() = runTest {
        val http = FakeHttp {
            sse(
                """{"type":"response.output_item.done","item":{"type":"reasoning","id":"r1"}}""",
                """{"type":"response.output_text.delta","delta":"Hel"}""",
                """{"type":"response.output_text.delta","delta":"lo"}""",
                """{"type":"response.output_item.done","item":{"type":"function_call","call_id":"c9","name":"get_history","arguments":"{\"limit\":3}"}}""",
                """{"type":"response.completed","response":{}}""",
            )
        }

        val events = responses(http).stream("Be brief.", history, tools).toList()

        assertEquals(
            listOf(
                ModelEvent.TextDelta("Hel"),
                ModelEvent.TextDelta("lo"),
                ModelEvent.ToolCallDone(ToolCall("c9", "get_history", "{\"limit\":3}")),
                ModelEvent.Done,
            ),
            events,
        )
        val body = Json.parseToJsonElement(http.bodies.single()).jsonObject
        assertFalse(body.getValue("store").jsonPrimitive.boolean)
        assertTrue(body.getValue("stream").jsonPrimitive.boolean)
        assertEquals("Be brief.", body.getValue("instructions").jsonPrimitive.content)
        listOf("temperature", "top_p", "max_output_tokens", "metadata", "user", "truncation", "previous_response_id").forEach {
            assertNull(body[it], it)
        }
        val input = body.getValue("input").jsonArray.map { it.jsonObject.getValue("type").jsonPrimitive.content }
        assertEquals(listOf("message", "function_call", "function_call_output"), input)
        assertFalse(body.getValue("tools").jsonArray.single().jsonObject.getValue("strict").jsonPrimitive.boolean)
        assertEquals(JsonObject(mapOf("summary" to JsonPrimitive("auto"))), body.getValue("reasoning"))
    }

    @Test
    fun `responses sends images as input_image data urls after the text`() = runTest {
        val http = FakeHttp { sse("""{"type":"response.completed","response":{}}""") }
        val image = ChatImage("image/jpeg", byteArrayOf(1, 2, 3))

        responses(http).stream("x", listOf(ChatItem.User("What is this?", listOf(image)), ChatItem.User("Plain")), tools).toList()

        val input = Json.parseToJsonElement(http.bodies.single()).jsonObject.getValue("input").jsonArray
        assertEquals(
            Json.parseToJsonElement(
                """[{"type":"input_text","text":"What is this?"},{"type":"input_image","image_url":"data:image/jpeg;base64,AQID"}]""",
            ),
            input[0].jsonObject.getValue("content"),
        )
        assertEquals(Json.parseToJsonElement("""[{"type":"input_text","text":"Plain"}]"""), input[1].jsonObject.getValue("content"))
    }

    @Test
    fun `responses reasoning summaries stream per part`() = runTest {
        val http = FakeHttp {
            sse(
                """{"type":"response.reasoning_summary_part.added","item_id":"r1","summary_index":0,"part":{"type":"summary_text","text":""}}""",
                """{"type":"response.reasoning_summary_text.delta","item_id":"r1","summary_index":0,"delta":"Checking "}""",
                """{"type":"response.reasoning_summary_text.delta","item_id":"r1","summary_index":0,"delta":"history"}""",
                """{"type":"response.reasoning_summary_text.done","item_id":"r1","summary_index":0,"text":"Checking history"}""",
                """{"type":"response.reasoning_summary_part.added","item_id":"r1","summary_index":1,"part":{"type":"summary_text","text":""}}""",
                """{"type":"response.reasoning_summary_text.delta","item_id":"r1","summary_index":1,"delta":"Comparing"}""",
                """{"type":"response.output_text.delta","delta":"Hi"}""",
                """{"type":"response.completed","response":{}}""",
            )
        }

        val events = responses(http).stream("x", history, tools).toList()

        assertEquals(
            listOf(
                ModelEvent.Reasoning("Checking "),
                ModelEvent.Reasoning("Checking history"),
                ModelEvent.Reasoning("Comparing"),
                ModelEvent.TextDelta("Hi"),
                ModelEvent.Done,
            ),
            events,
        )
    }

    @Test
    fun `responses retries once without reasoning when the model rejects it`() = runTest {
        val http = FakeHttp { request ->
            val body = request.body.toByteArray().decodeToString()
            if ("reasoning" in body) {
                json("""{"error":{"message":"Unsupported parameter: 'reasoning.summary' is not supported with this model."}}""", HttpStatusCode.BadRequest)
            } else {
                sse("""{"type":"response.completed","response":{}}""")
            }
        }

        assertEquals(listOf(ModelEvent.Done), responses(http).stream("x", history, tools).toList())
        assertEquals(2, http.bodies.size)
        assertNull(Json.parseToJsonElement(http.bodies[1]).jsonObject["reasoning"])
    }

    @Test
    fun `responses usage limit failure after streaming started maps to usage limit`() = runTest {
        val http = FakeHttp {
            sse(
                """{"type":"response.output_text.delta","delta":"Hi"}""",
                """{"type":"response.failed","response":{"error":{"code":"subscription_sharing_usage_limit_exceeded","message":"limit"}}}""",
            )
        }

        val events = responses(http).stream("x", history, tools).toList()

        assertEquals(listOf(ModelEvent.TextDelta("Hi"), ModelEvent.Failed(AssistantFailure.UsageLimit)), events)
    }

    @Test
    fun `responses http errors map to failures and an interrupted stream is a network failure`() = runTest {
        val limited = FakeHttp { json("""{"error":{"code":"rate_limited","message":"slow down"}}""", HttpStatusCode.TooManyRequests) }
        assertEquals(listOf(ModelEvent.Failed(AssistantFailure.UsageLimit)), responses(limited).stream("x", history, tools).toList())

        val forbidden = FakeHttp { json("""{"detail":"region"}""", HttpStatusCode.Forbidden) }
        assertEquals(listOf(ModelEvent.Failed(AssistantFailure.Unauthorized)), responses(forbidden).stream("x", history, tools).toList())

        val broken = FakeHttp { json("""{"error":{"message":"Model not found"}}""", HttpStatusCode.BadRequest) }
        assertEquals(listOf(ModelEvent.Failed(AssistantFailure.Provider("Model not found"))), responses(broken).stream("x", history, tools).toList())

        val interrupted = FakeHttp { sse("""{"type":"response.output_text.delta","delta":"Hi"}""") }
        assertEquals(
            listOf(ModelEvent.TextDelta("Hi"), ModelEvent.Failed(AssistantFailure.Network)),
            responses(interrupted).stream("x", history, tools).toList(),
        )
    }

    @Test
    fun `responses retries once with refreshed credentials after 401`() = runTest {
        val http = FakeHttp { request ->
            if (request.headers[HttpHeaders.Authorization] == "Bearer old") {
                json("{}", HttpStatusCode.Unauthorized)
            } else {
                sse("""{"type":"response.completed","response":{}}""")
            }
        }
        val forced = mutableListOf<Boolean>()

        val events = responses(http) { force ->
            forced += force
            mapOf(HttpHeaders.Authorization to if (force) "Bearer new" else "Bearer old")
        }.stream("x", history, tools).toList()

        assertEquals(listOf(ModelEvent.Done), events)
        assertEquals(listOf(false, true), forced)
    }

    @Test
    fun `chat completions accumulates fragmented tool call deltas`() = runTest {
        val http = FakeHttp {
            sse(
                """{"choices":[{"delta":{"role":"assistant","content":"Checking"}}]}""",
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_a","type":"function","function":{"name":"get_history","arguments":"{\"li"}}]}}]}""",
                """{"choices":[{"delta":{"tool_calls":[{"index":1,"id":"call_b","function":{"name":"get_profile","arguments":""}}]}}]}""",
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"mit\":2}"}}]}}]}""",
                """{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""",
                "[DONE]",
            )
        }

        val events = ChatCompletionsModel(http.client, "https://example.com/v1/", "", "m").stream("sys", history, tools).toList()

        assertEquals(
            listOf(
                ModelEvent.TextDelta("Checking"),
                ModelEvent.ToolCallDone(ToolCall("call_a", "get_history", "{\"limit\":2}")),
                ModelEvent.ToolCallDone(ToolCall("call_b", "get_profile", "{}")),
                ModelEvent.Done,
            ),
            events,
        )
        val request = http.requests.single()
        assertEquals("https://example.com/v1/chat/completions", request.url.toString())
        assertNull(request.headers[HttpHeaders.Authorization])
        val body = Json.parseToJsonElement(http.bodies.single()).jsonObject
        assertNull(body["stream_options"])
        val roles = body.getValue("messages").jsonArray.map { it.jsonObject.getValue("role").jsonPrimitive.content }
        assertEquals(listOf("system", "user", "assistant", "tool"), roles)
    }

    @Test
    fun `chat completions sends images as image_url parts and text-only messages as strings`() = runTest {
        val http = FakeHttp { sse("[DONE]") }
        val image = ChatImage("image/png", byteArrayOf(1, 2, 3))

        ChatCompletionsModel(http.client, "https://example.com/v1", "", "m")
            .stream("sys", listOf(ChatItem.User("Read this", listOf(image)), ChatItem.User("Plain")), tools).toList()

        val messages = Json.parseToJsonElement(http.bodies.single()).jsonObject.getValue("messages").jsonArray
        assertEquals(
            Json.parseToJsonElement(
                """[{"type":"text","text":"Read this"},{"type":"image_url","image_url":{"url":"data:image/png;base64,AQID"}}]""",
            ),
            messages[1].jsonObject.getValue("content"),
        )
        assertEquals(JsonPrimitive("Plain"), messages[2].jsonObject.getValue("content"))
    }

    @Test
    fun `chat completions surfaces reasoning_content and reasoning deltas`() = runTest {
        val http = FakeHttp {
            sse(
                """{"choices":[{"delta":{"reasoning_content":"Think"}}]}""",
                """{"choices":[{"delta":{"reasoning":"ing"}}]}""",
                """{"choices":[{"delta":{"content":"Answer"}}]}""",
                "[DONE]",
            )
        }

        val events = ChatCompletionsModel(http.client, "https://example.com/v1", "", "m").stream("sys", history, tools).toList()

        assertEquals(
            listOf(ModelEvent.Reasoning("Think"), ModelEvent.Reasoning("Thinking"), ModelEvent.TextDelta("Answer"), ModelEvent.Done),
            events,
        )
    }

    @Test
    fun `chat completions sends a bearer key and finishes without DONE after a finish reason`() = runTest {
        val http = FakeHttp {
            sse("""{"choices":[{"delta":{"content":"Hi"}}]}""", """{"choices":[{"delta":{},"finish_reason":"stop"}]}""")
        }

        val events = ChatCompletionsModel(http.client, "https://example.com/v1", " key ", "m").stream("sys", history, tools).toList()

        assertEquals(listOf(ModelEvent.TextDelta("Hi"), ModelEvent.Done), events)
        assertEquals("Bearer key", http.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `chat completions url normalisation`() {
        assertEquals("https://openrouter.ai/api/v1/chat/completions", chatCompletionsUrl(" https://openrouter.ai/api/v1/ "))
        assertEquals("http://10.0.2.2:11434/v1/chat/completions", chatCompletionsUrl("http://10.0.2.2:11434/v1/chat/completions/"))
        assertEquals("https://api.groq.com/openai/v1/chat/completions", chatCompletionsUrl("https://api.groq.com/openai/v1"))
    }

    @Test
    fun `sse reader joins multi-line data and handles CRLF`() = runTest {
        val channel = ByteReadChannel("event: x\r\ndata: a\r\ndata: b\r\n\r\n: comment\ndata:c\n\ndata: tail")
        val received = mutableListOf<String>()

        channel.readSseData { received += it; true }

        assertEquals(listOf("a\nb", "c", "tail"), received)
    }

    @Test
    fun `chat completions thinking level sets reasoning_effort only when non-default`() {
        assertNull(chatCompletionsBody("m", "sys", history, tools, ThinkingLevel.Default)["reasoning_effort"])
        assertEquals(JsonPrimitive("low"), chatCompletionsBody("m", "sys", history, tools, ThinkingLevel.Low)["reasoning_effort"])
        assertEquals(JsonPrimitive("medium"), chatCompletionsBody("m", "sys", history, tools, ThinkingLevel.Medium)["reasoning_effort"])
        assertEquals(JsonPrimitive("high"), chatCompletionsBody("m", "sys", history, tools, ThinkingLevel.High)["reasoning_effort"])
    }

    @Test
    fun `chat completions retries once without reasoning_effort on 400 mentioning reasoning`() = runTest {
        val http = FakeHttp { request ->
            val body = request.body.toByteArray().decodeToString()
            if ("reasoning_effort" in body) {
                json("""{"error":{"message":"Unsupported parameter: reasoning_effort"}}""", HttpStatusCode.BadRequest)
            } else {
                sse("""{"choices":[{"delta":{"content":"OK"}}]}""", "[DONE]")
            }
        }

        val events = ChatCompletionsModel(http.client, "https://example.com/v1", "", "m", ThinkingLevel.High)
            .stream("sys", history, tools)
            .toList()

        assertEquals(listOf(ModelEvent.TextDelta("OK"), ModelEvent.Done), events)
        assertEquals(2, http.bodies.size)
        assertEquals(JsonPrimitive("high"), Json.parseToJsonElement(http.bodies[0]).jsonObject["reasoning_effort"])
        assertNull(Json.parseToJsonElement(http.bodies[1]).jsonObject["reasoning_effort"])
    }

    @Test
    fun `responses thinking level sets reasoning effort only when non-default`() {
        assertEquals(
            JsonObject(mapOf("summary" to JsonPrimitive("auto"))),
            responsesBody("gpt-test", "sys", history, tools, ThinkingLevel.Default)["reasoning"],
        )
        assertEquals(
            JsonObject(mapOf("summary" to JsonPrimitive("auto"), "effort" to JsonPrimitive("low"))),
            responsesBody("gpt-test", "sys", history, tools, ThinkingLevel.Low)["reasoning"],
        )
        assertEquals(
            JsonObject(mapOf("summary" to JsonPrimitive("auto"), "effort" to JsonPrimitive("medium"))),
            responsesBody("gpt-test", "sys", history, tools, ThinkingLevel.Medium)["reasoning"],
        )
        assertEquals(
            JsonObject(mapOf("summary" to JsonPrimitive("auto"), "effort" to JsonPrimitive("high"))),
            responsesBody("gpt-test", "sys", history, tools, ThinkingLevel.High)["reasoning"],
        )
    }
}
