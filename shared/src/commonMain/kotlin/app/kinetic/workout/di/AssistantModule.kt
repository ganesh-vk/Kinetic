package app.kinetic.workout.di

import app.kinetic.workout.assistant.AssistantAgent
import app.kinetic.workout.assistant.AssistantConversations
import app.kinetic.workout.assistant.AssistantSettings
import app.kinetic.workout.assistant.agent.DefaultAssistantAgent
import app.kinetic.workout.assistant.history.ConversationStore
import app.kinetic.workout.assistant.settings.AssistantStore
import app.kinetic.workout.assistant.settings.DefaultAssistantSettings
import app.kinetic.workout.assistant.tools.AssistantTools
import app.kinetic.workout.assistant.tools.CalculatorTools
import app.kinetic.workout.assistant.tools.ExerciseTools
import app.kinetic.workout.assistant.tools.LibraryTools
import app.kinetic.workout.assistant.tools.RoutineTools
import app.kinetic.workout.assistant.tools.TemplateTools
import app.kinetic.workout.assistant.tools.TrainingTools
import app.kinetic.workout.assistant.tools.WriteTools
import app.kinetic.workout.assistant.visual.VisualResolver
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import org.koin.core.qualifier.named
import org.koin.dsl.module

private const val CONNECT_TIMEOUT_MILLIS = 30_000L

/** Streams may pause while the model thinks; this bounds silence between bytes, not the whole response. */
private const val SOCKET_TIMEOUT_MILLIS = 180_000L

/** The assistant's own HTTP client; it has no logging, so tokens and bodies never reach logs. */
internal val ASSISTANT_HTTP_CLIENT = named("assistantHttpClient")

internal fun assistantHttpClient(): HttpClient = HttpClient {
    expectSuccess = false
    install(HttpTimeout) {
        connectTimeoutMillis = CONNECT_TIMEOUT_MILLIS
        socketTimeoutMillis = SOCKET_TIMEOUT_MILLIS
    }
}

/** Platform modules bind `SecureStore` and `ConversationFiles`. */
val assistantModule = module {
    single(ASSISTANT_HTTP_CLIENT) { assistantHttpClient() }
    single { AssistantStore(get()) }
    single { DefaultAssistantSettings(get(), get(ASSISTANT_HTTP_CLIENT)) }
    single<AssistantSettings> { get<DefaultAssistantSettings>() }
    single<AssistantConversations> { ConversationStore(get()) }
    single { LibraryTools(get(), get(), get(), get(), get()) }
    single { TemplateTools(get(), get(), get(), get(), get()) }
    single {
        AssistantTools(
            TrainingTools(get(), get(), get(), get()).tools() +
                get<LibraryTools>().tools() +
                CalculatorTools(get()).tools() +
                WriteTools(get(), get(), get(), get(), get(), get()).tools() +
                ExerciseTools(get(), get()).tools() +
                get<TemplateTools>().tools() +
                RoutineTools(get(), get(), get(), get(), get()).tools() +
                VisualResolver(get(), get(), get(), get(), get(), get()).tool(),
        )
    }
    single<AssistantAgent> {
        val library = get<LibraryTools>()
        DefaultAssistantAgent(get<DefaultAssistantSettings>(), get(), library::unitsLine)
    }
}
