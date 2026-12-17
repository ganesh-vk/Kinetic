package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantState
import app.kinetic.workout.assistant.ModelOption
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ThinkingLevel

/** Label of the selected model, or null when nothing usable is selected. */
fun AssistantState.activeModelLabel(): String? = when (val ref = active) {
    is ModelRef.Provider -> providers
        .firstOrNull { it.id == ref.providerId }
        ?.models
        ?.firstOrNull { it.id == ref.model }
        ?.label
    is ModelRef.Custom, is ModelRef.RemovedAccount, null -> null
}

/** Label for the chat composer pill, appending the thinking level when non-default. */
fun AssistantState.activeModelPillLabel(): String? {
    val label = activeModelLabel() ?: return null
    return if (thinkingLevel == ThinkingLevel.Default) label else "$label · ${thinkingLevel.label}"
}

fun routeHost(baseUrl: String): String =
    baseUrl.trim().substringAfter("://").substringBefore("/").ifBlank { baseUrl.trim() }

fun modelCountLabel(count: Int): String = if (count == 1) "1 model" else "$count models"

fun canFetchCatalog(baseUrl: String): Boolean = baseUrl.isNotBlank()

fun canSaveProvider(baseUrl: String, models: List<ModelOption>): Boolean =
    baseUrl.isNotBlank() && models.isNotEmpty()

/** Short user-facing copy for a failed run; null when nothing should be shown (user cancelled). */
fun chatFailureMessage(failure: AssistantFailure): String? = when (failure) {
    AssistantFailure.Cancelled -> null
    AssistantFailure.Unsupported -> "Not available on this device"
    AssistantFailure.NoModel -> "Select a model"
    AssistantFailure.Network -> "No connection"
    AssistantFailure.Unauthorized -> "API key rejected"
    AssistantFailure.UsageLimit -> "Usage limit reached"
    AssistantFailure.InvalidInput -> "Request rejected"
    is AssistantFailure.Provider -> failure.message
}

fun catalogFailureMessage(failure: AssistantFailure): String? = when (failure) {
    AssistantFailure.Cancelled -> null
    AssistantFailure.InvalidInput -> "Check the URL"
    else -> chatFailureMessage(failure)
}

fun providerFailureMessage(failure: AssistantFailure): String? = when (failure) {
    AssistantFailure.Cancelled -> null
    AssistantFailure.InvalidInput -> "Check the URL and models"
    else -> chatFailureMessage(failure)
}
