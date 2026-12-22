package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.model.AssistantJson
import app.kinetic.workout.assistant.model.ChatCompletionsModel
import app.kinetic.workout.assistant.settings.AssistantStore
import app.kinetic.workout.assistant.settings.DefaultAssistantSettings
import app.kinetic.workout.assistant.settings.StoredConfig
import app.kinetic.workout.assistant.settings.StoredCustomModel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantSettingsTest {
    private class Fixture(val settings: DefaultAssistantSettings, val store: AssistantStore)

    private fun TestScope.fixture(
        http: FakeHttp = FakeHttp { json("{}") },
        secureStore: MemorySecureStore = MemorySecureStore(),
    ): Fixture {
        val store = AssistantStore(secureStore, UnconfinedTestDispatcher(testScheduler))
        return Fixture(DefaultAssistantSettings(store, http.client), store)
    }

    @Test
    fun `provider validation rejects bad urls and empty models`() = runTest {
        val settings = fixture().settings

        listOf(
            Pair("ftp://example.com/v1", listOf(ModelOption("m", "m"))),
            Pair("example.com/v1", listOf(ModelOption("m", "m"))),
            Pair("https://", listOf(ModelOption("m", "m"))),
            Pair("https://example.com/v1", emptyList()),
            Pair("https://example.com/v1", listOf(ModelOption(" ", " "))),
        ).forEach { (url, models) ->
            assertEquals(
                AssistantOutcome.Failure(AssistantFailure.InvalidInput),
                settings.saveProvider(id = null, preset = null, name = "", baseUrl = url, apiKey = "", models = models),
                url,
            )
        }
        assertTrue(settings.state.value.providers.isEmpty())
    }

    @Test
    fun `first provider model is selected and removing the selection reassigns it`() = runTest {
        val settings = fixture().settings

        val first = settings.saveProvider(
            id = null,
            preset = ProviderPreset.OpenRouter,
            name = "",
            baseUrl = " https://openrouter.ai/api/v1/ ",
            apiKey = "sk-1",
            models = listOf(ModelOption(" llama ", "Llama")),
        ).valueOrFail()
        val second = settings.saveProvider(
            id = null,
            preset = null,
            name = "Local",
            baseUrl = "http://10.0.2.2:11434/v1",
            apiKey = "",
            models = listOf(ModelOption("qwen", "qwen")),
        ).valueOrFail()

        assertEquals(
            ProviderSummary(
                id = first.id,
                preset = ProviderPreset.OpenRouter,
                name = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                hasApiKey = true,
                models = listOf(ModelOption("llama", "Llama")),
            ),
            first,
        )
        assertFalse(second.hasApiKey)
        assertEquals(ModelRef.Provider(first.id, "llama"), settings.state.value.active)
        settings.removeProvider(first.id)
        assertEquals(ModelRef.Provider(second.id, "qwen"), settings.state.value.active)
        settings.removeProvider(second.id)
        assertNull(settings.state.value.active)
    }

    @Test
    fun `editing provider preserves api key when null and updates active selection if active model removed`() = runTest {
        val http = FakeHttp(UnconfinedTestDispatcher(testScheduler)) { request ->
            when (request.url.encodedPath) {
                "/v1/models" -> json("""{"data":[{"id":"gpt-5"},{"id":"gpt-5-mini"}]}""")
                else -> json("{}", HttpStatusCode.NotFound)
            }
        }
        val settings = fixture(http).settings
        val created = settings.saveProvider(
            id = null,
            preset = ProviderPreset.OpenAI,
            name = "OpenAI",
            baseUrl = ProviderPreset.OpenAI.baseUrl,
            apiKey = "sk-keep-me",
            models = listOf(ModelOption("gpt-5", "GPT-5"), ModelOption("gpt-5-mini", "GPT-5 Mini")),
        ).valueOrFail()
        assertEquals(ModelRef.Provider(created.id, "gpt-5"), settings.state.value.active)

        val edited = settings.saveProvider(
            id = created.id,
            preset = ProviderPreset.OpenAI,
            name = "My OpenAI",
            baseUrl = ProviderPreset.OpenAI.baseUrl,
            apiKey = null,
            models = listOf(ModelOption("gpt-5-mini", "GPT-5 Mini")),
        ).valueOrFail()

        assertEquals("My OpenAI", edited.name)
        assertTrue(edited.hasApiKey)
        assertEquals(ModelRef.Provider(created.id, "gpt-5-mini"), settings.state.value.active)

        val fetched = settings.fetchProviderModels(created.id).valueOrFail()
        assertEquals(listOf(ModelOption("gpt-5", "gpt-5"), ModelOption("gpt-5-mini", "gpt-5-mini")), fetched)
        assertEquals("Bearer sk-keep-me", http.requests.single().headers[HttpHeaders.Authorization])
        assertEquals(
            AssistantOutcome.Failure(AssistantFailure.InvalidInput),
            settings.fetchProviderModels("unknown-provider"),
        )
    }

    @Test
    fun `a saved key never follows the provider to a new address`() = runTest {
        val http = FakeHttp(UnconfinedTestDispatcher(testScheduler)) { json("""{"data":[]}""") }
        val settings = fixture(http).settings
        val models = listOf(ModelOption("m", "M"))
        val created = settings.saveProvider(null, null, "Mine", "https://one.example/v1", "sk-secret", models).valueOrFail()

        val moved = settings.saveProvider(created.id, null, "Mine", "https://two.example/v1", null, models).valueOrFail()
        settings.fetchProviderModels(created.id)

        assertFalse(moved.hasApiKey)
        assertNull(http.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `active model requires the assistant to be enabled and a selection`() = runTest {
        val settings = fixture().settings

        assertEquals(AssistantOutcome.Failure(AssistantFailure.Unsupported), settings.activeModel())
        settings.setEnabled(true)
        assertEquals(AssistantOutcome.Failure(AssistantFailure.NoModel), settings.activeModel())
        settings.saveProvider(null, null, "Test", "https://example.com/v1", "", listOf(ModelOption("m", "m")))
        assertIs<ChatCompletionsModel>(settings.activeModel().valueOrFail())
    }

    @Test
    fun `settings survive reload including thinking level and never expose the api key`() = runTest {
        val secureStore = MemorySecureStore()
        fixture(secureStore = secureStore).settings.apply {
            setEnabled(true)
            setThinkingLevel(ThinkingLevel.High)
            saveProvider(null, ProviderPreset.Meta, "Meta", ProviderPreset.Meta.baseUrl, "sk-secret", listOf(ModelOption("m", "M")))
        }

        val reloaded = fixture(secureStore = secureStore).settings.state.value

        assertTrue(reloaded.enabled)
        assertEquals(ThinkingLevel.High, reloaded.thinkingLevel)
        assertEquals("m", reloaded.providers.single().models.single().id)
        assertTrue(reloaded.providers.single().hasApiKey)
        assertFalse(reloaded.toString().contains("sk-secret"))
    }

    @Test
    fun `legacy custom models migrate into grouped providers and remap active selection`() = runTest {
        val legacy = StoredConfig(
            enabled = true,
            selected = ModelRef.Custom("c2"),
            customModels = listOf(
                StoredCustomModel("c1", "https://api.meta.ai/v1/", "sk-meta", "muse-1"),
                StoredCustomModel("c2", "https://api.meta.ai/v1", "sk-meta", "muse-2"),
                StoredCustomModel("c3", "https://api.meta.ai/v1", "sk-meta", "muse-2"),
                StoredCustomModel("c4", "http://10.0.2.2:11434/v1/", "", "qwen"),
            ),
        )
        val secureStore = MemorySecureStore(AssistantJson.encodeToString(StoredConfig.serializer(), legacy))
        val fixture = fixture(secureStore = secureStore)

        val state = fixture.settings.state.value
        assertEquals(2, state.providers.size)

        val meta = state.providers[0]
        assertEquals(ProviderPreset.Meta, meta.preset)
        assertEquals("Meta", meta.name)
        assertEquals("https://api.meta.ai/v1", meta.baseUrl)
        assertTrue(meta.hasApiKey)
        assertEquals(listOf(ModelOption("muse-1", "muse-1"), ModelOption("muse-2", "muse-2")), meta.models)
        assertEquals(ModelRef.Provider(meta.id, "muse-2"), state.active)

        val local = state.providers[1]
        assertNull(local.preset)
        assertEquals("10.0.2.2", local.name)
        assertFalse(local.hasApiKey)
        assertEquals(listOf(ModelOption("qwen", "qwen")), local.models)
        assertTrue(fixture.store.current().customModels.isEmpty())
    }

    @Test
    fun `stored config from the removed account provider decodes and falls back to a provider model`() = runTest {
        val provider = """{"id":"p1","name":"OpenRouter","baseUrl":"https://openrouter.ai/api/v1","apiKey":"sk",""" +
            """"models":[{"id":"openai/gpt-5","label":"openai/gpt-5"}]}"""
        fun legacy(providers: String) = """{"enabled":true,""" +
            """"selected":{"type":"app.kinetic.workout.assistant.ModelRef.ChatGpt","model":"gpt-5"},""" +
            """"providers":[$providers],""" +
            """"chatGpt":{"method":"DeviceCode","clientId":"old-client","accessToken":"old-access","refreshToken":"old-refresh",""" +
            """"expiresAtMillis":0,"models":[{"id":"gpt-5","label":"GPT-5"}]},""" +
            """"hostId":"urn:uuid:old","browserClientId":"old-browser-client"}"""

        val secureStore = MemorySecureStore(legacy(provider))
        val withProvider = fixture(secureStore = secureStore).settings
        assertTrue(withProvider.state.value.enabled)
        assertEquals("p1", withProvider.state.value.providers.single().id)
        assertEquals(ModelRef.Provider("p1", "openai/gpt-5"), withProvider.state.value.active)
        assertIs<ChatCompletionsModel>(withProvider.activeModel().valueOrFail())
        withProvider.setThinkingLevel(ThinkingLevel.High)
        assertFalse(secureStore.value.orEmpty().contains("old-access"))

        val withoutProvider = fixture(secureStore = MemorySecureStore(legacy(""))).settings
        assertTrue(withoutProvider.state.value.enabled)
        assertTrue(withoutProvider.state.value.providers.isEmpty())
        assertNull(withoutProvider.state.value.active)
        assertEquals(AssistantOutcome.Failure(AssistantFailure.NoModel), withoutProvider.activeModel())
    }
}

internal fun <T> AssistantOutcome<T>.valueOrFail(): T = when (this) {
    is AssistantOutcome.Success -> value
    is AssistantOutcome.Failure -> fail("Expected success, got $reason")
}
