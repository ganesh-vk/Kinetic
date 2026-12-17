package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantOutcome
import app.kinetic.workout.assistant.AssistantState
import app.kinetic.workout.assistant.ModelOption
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ProviderPreset
import app.kinetic.workout.assistant.ThinkingLevel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantSettingsScreenModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `providers, selection, thinking level and removal update state`() = runTest {
        val settings = FakeAssistantSettings(customReady.copy(providers = customReady.providers + metaReady.providers))
        val model = AssistantSettingsScreenModel(settings)
        advanceUntilIdle()

        assertEquals(listOf("OpenRouter", "Meta"), model.state.value.providers.map { it.name })
        assertEquals("openai/gpt-5", model.state.value.activeModelLabel)

        model.select(ModelRef.Provider("p2", "muse"))
        advanceUntilIdle()
        assertEquals("Muse", model.state.value.activeModelLabel)

        model.setThinkingLevel(ThinkingLevel.High)
        advanceUntilIdle()
        assertEquals(ThinkingLevel.High, model.state.value.thinkingLevel)
        assertEquals(listOf(ThinkingLevel.High), settings.thinkingLevels)

        model.removeProvider("p1")
        advanceUntilIdle()
        assertEquals(listOf("Meta"), model.state.value.providers.map { it.name })
        assertEquals(listOf("p1"), settings.removedProviders)
        model.onDispose()
    }

    @Test
    fun `canSaveProvider requires baseUrl and at least one model`() {
        assertFalse(canSaveProvider(baseUrl = " ", models = listOf(ModelOption("m1", "m1"))))
        assertFalse(canSaveProvider(baseUrl = "https://openrouter.ai/api/v1", models = emptyList()))
        assertTrue(canSaveProvider(baseUrl = "https://openrouter.ai/api/v1", models = listOf(ModelOption("m1", "m1"))))
    }

    @Test
    fun `saveProvider shows invalid input inline and keeps sheet open`() = runTest {
        val settings = FakeAssistantSettings(AssistantState(enabled = true))
        settings.saveProviderResult = AssistantOutcome.Failure(AssistantFailure.InvalidInput)
        val model = AssistantSettingsScreenModel(settings)
        var saved = false

        model.saveProvider(
            id = null,
            preset = null,
            name = "Custom",
            baseUrl = "not a url",
            apiKey = "",
            models = listOf(ModelOption("openai/gpt-5", "openai/gpt-5")),
        ) { saved = true }
        assertTrue(model.state.value.isSavingProvider)
        advanceUntilIdle()

        assertFalse(saved)
        assertFalse(model.state.value.isSavingProvider)
        assertEquals("Check the URL and models", model.state.value.saveProviderError)

        model.clearSaveProviderError()
        assertNull(model.state.value.saveProviderError)
        model.onDispose()
    }

    @Test
    fun `saveProvider trims input, resolves preset name and selects the first model`() = runTest {
        val settings = FakeAssistantSettings(AssistantState(enabled = true))
        val model = AssistantSettingsScreenModel(settings)
        var saved = false

        model.saveProvider(
            id = null,
            preset = ProviderPreset.Meta,
            name = " ",
            baseUrl = " https://api.meta.ai/v1 ",
            apiKey = " key ",
            models = listOf(ModelOption(" muse-spark-1.3 ", " Muse Spark 1.3 ")),
        ) { saved = true }
        advanceUntilIdle()

        assertTrue(saved)
        assertEquals(
            SaveProviderCall(
                id = null,
                preset = ProviderPreset.Meta,
                name = "Meta",
                baseUrl = "https://api.meta.ai/v1",
                apiKey = "key",
                models = listOf(ModelOption("muse-spark-1.3", "Muse Spark 1.3")),
            ),
            settings.saveProviderCalls.single(),
        )
        assertEquals(listOf<ModelRef>(ModelRef.Provider("new", "muse-spark-1.3")), settings.selected)
        assertEquals("Muse Spark 1.3", model.state.value.activeModelLabel)
        model.onDispose()
    }

    @Test
    fun `editing provider with blank apiKey passes null to preserve existing key`() = runTest {
        val settings = FakeAssistantSettings(customReady)
        val model = AssistantSettingsScreenModel(settings)
        var saved = false

        model.saveProvider(
            id = "p1",
            preset = ProviderPreset.OpenRouter,
            name = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            apiKey = "  ",
            models = listOf(ModelOption("openai/gpt-5", "openai/gpt-5"), ModelOption("anthropic/claude-4", "Claude 4")),
        ) { saved = true }
        advanceUntilIdle()

        assertTrue(saved)
        assertNull(settings.saveProviderCalls.single().apiKey)
        assertEquals(2, model.state.value.providers.single().models.size)
        model.onDispose()
    }

    @Test
    fun `blank saveProvider is ignored`() = runTest {
        val settings = FakeAssistantSettings()
        val model = AssistantSettingsScreenModel(settings)
        model.saveProvider(null, null, "", "", "", listOf(ModelOption("m1", "m1"))) {}
        model.saveProvider(null, null, "", "https://api.meta.ai/v1", "", emptyList()) {}
        advanceUntilIdle()
        assertTrue(settings.saveProviderCalls.isEmpty())
        model.onDispose()
    }

    @Test
    fun `fetchCatalog loads models and surfaces errors`() = runTest {
        val settings = FakeAssistantSettings()
        val catalog = listOf(ModelOption("m1", "Model 1"), ModelOption("m2", "Model 2"))
        settings.catalogResult = AssistantOutcome.Success(catalog)
        val model = AssistantSettingsScreenModel(settings)

        model.fetchCatalog(" https://api.meta.ai/v1 ", " secret ")
        advanceUntilIdle()
        assertEquals("https://api.meta.ai/v1" to "secret", settings.catalogCalls.single())
        assertEquals(catalog, model.state.value.catalogModels)
        assertNull(model.state.value.catalogError)

        settings.catalogResult = AssistantOutcome.Failure(AssistantFailure.Unauthorized)
        model.fetchCatalogForProvider("p1")
        advanceUntilIdle()
        assertEquals(listOf("p1"), settings.providerCatalogCalls)
        assertEquals("API key rejected", model.state.value.catalogError)

        model.clearCatalog()
        assertTrue(model.state.value.catalogModels.isEmpty())
        assertNull(model.state.value.catalogError)
        model.onDispose()
    }
}
