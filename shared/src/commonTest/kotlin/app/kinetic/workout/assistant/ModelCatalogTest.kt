package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.model.fetchOpenAiModels
import app.kinetic.workout.assistant.model.modelsUrl
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

class ModelCatalogTest {
    @Test
    fun `modelsUrl normalizes trailing slashes and suffixes`() {
        assertEquals("https://api.openai.com/v1/models", modelsUrl(" https://api.openai.com/v1/ "))
        assertEquals("https://api.openai.com/v1/models", modelsUrl("https://api.openai.com/v1/chat/completions/"))
        assertEquals("https://api.openai.com/v1/models", modelsUrl("https://api.openai.com/v1/models/"))
        assertEquals("https://api.meta.ai/v1/models", modelsUrl("https://api.meta.ai/v1"))
    }

    @Test
    fun `fetchOpenAiModels rejects invalid base urls`() = runTest {
        val http = FakeHttp { json("{}") }
        assertEquals(
            AssistantOutcome.Failure(AssistantFailure.InvalidInput),
            fetchOpenAiModels(http.client, "not-a-url", "sk-1"),
        )
    }

    @Test
    fun `fetchOpenAiModels parses data array with labels and deduplication and sends auth header`() = runTest {
        val http = FakeHttp {
            json(
                """{"data":[
                    {"id":"openai/gpt-5","name":"OpenAI: GPT-5"},
                    {"id":"anthropic/claude-4","display_name":"Claude 4"},
                    {"id":"openai/gpt-5","name":"Duplicate"},
                    {"id":"meta/llama-4"},
                    {"id":" "}
                ]}""",
            )
        }

        val models = fetchOpenAiModels(http.client, "https://openrouter.ai/api/v1/", " sk-key ").valueOrFail()

        assertEquals(
            listOf(
                ModelOption("openai/gpt-5", "OpenAI: GPT-5"),
                ModelOption("anthropic/claude-4", "Claude 4"),
                ModelOption("meta/llama-4", "meta/llama-4"),
            ),
            models,
        )
        val request = http.requests.single()
        assertEquals("https://openrouter.ai/api/v1/models", request.url.toString())
        assertEquals("Bearer sk-key", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun `fetchOpenAiModels accepts models array fallback and omits auth header when key is blank`() = runTest {
        val http = FakeHttp {
            json("""{"models":[{"slug":"local-1","display_name":"Local 1"},{"id":"local-2"}]}""")
        }

        val models = fetchOpenAiModels(http.client, "http://10.0.2.2:11434/v1", "   ").valueOrFail()

        assertEquals(listOf(ModelOption("local-1", "Local 1"), ModelOption("local-2", "local-2")), models)
        assertNull(http.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `fetchOpenAiModels maps http, parse and network errors`() = runTest {
        val unauthorized = FakeHttp { json("""{"error":{"message":"bad key"}}""", HttpStatusCode.Unauthorized) }
        assertEquals(
            AssistantOutcome.Failure(AssistantFailure.Unauthorized),
            fetchOpenAiModels(unauthorized.client, "https://api.openai.com/v1", "sk-bad"),
        )

        val serverError = FakeHttp { json("""{"error":{"message":"unavailable"}}""", HttpStatusCode.ServiceUnavailable) }
        assertEquals(
            AssistantOutcome.Failure(AssistantFailure.Provider("unavailable")),
            fetchOpenAiModels(serverError.client, "https://api.openai.com/v1", "sk-1"),
        )

        val unreadable = FakeHttp { json("""{"unexpected":true}""") }
        assertEquals(
            AssistantOutcome.Failure(AssistantFailure.Provider("The model list couldn't be read.")),
            fetchOpenAiModels(unreadable.client, "https://api.openai.com/v1", "sk-1"),
        )

        val network = FakeHttp { throw IOException("offline") }
        assertEquals(
            AssistantOutcome.Failure(AssistantFailure.Network),
            fetchOpenAiModels(network.client, "https://api.openai.com/v1", "sk-1"),
        )
    }
}
