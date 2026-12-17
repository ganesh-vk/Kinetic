package app.kinetic.workout.assistant.model

import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantOutcome
import app.kinetic.workout.assistant.ModelOption
import app.kinetic.workout.assistant.settings.normalizedBaseUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

private const val CHAT_COMPLETIONS_SUFFIX = "/chat/completions"
private const val MODELS_SUFFIX = "/models"

/** Trims, drops trailing slashes and `/chat/completions` if present, and appends `/models` unless already present. */
internal fun modelsUrl(baseUrl: String): String {
    val base = baseUrl.trim().trimEnd('/').removeSuffix(CHAT_COMPLETIONS_SUFFIX).trimEnd('/')
    return if (base.endsWith(MODELS_SUFFIX)) base else base + MODELS_SUFFIX
}

/** Fetches the live `/models` catalog from an OpenAI-compatible provider. */
internal suspend fun fetchOpenAiModels(
    client: HttpClient,
    baseUrl: String,
    apiKey: String,
): AssistantOutcome<List<ModelOption>> {
    val url = normalizedBaseUrl(baseUrl) ?: return AssistantOutcome.Failure(AssistantFailure.InvalidInput)
    return try {
        val response = client.get(modelsUrl(url)) {
            val trimmedKey = apiKey.trim()
            if (trimmedKey.isNotEmpty()) header(HttpHeaders.Authorization, "Bearer $trimmedKey")
        }
        val body = response.bodyAsText()
        if (!response.status.isSuccess()) {
            AssistantOutcome.Failure(httpFailure(response.status, body, planUsage = false))
        } else {
            val models = parseOpenAiModels(parseJsonObject(body))
            if (models == null) {
                AssistantOutcome.Failure(AssistantFailure.Provider("The model list couldn't be read."))
            } else {
                AssistantOutcome.Success(models)
            }
        }
    } catch (ignored: IOException) {
        AssistantOutcome.Failure(AssistantFailure.Network)
    }
}

internal fun parseOpenAiModels(body: JsonObject?): List<ModelOption>? {
    val dataArray = body?.get("data") as? JsonArray
    if (dataArray != null) {
        return dataArray.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val label = obj["name"].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                ?: obj["display_name"].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                ?: id
            ModelOption(id, label)
        }.distinctBy { it.id }
    }
    val modelsArray = body?.get("models") as? JsonArray ?: return null
    return modelsArray.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = obj["slug"].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj["id"].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@mapNotNull null
        val label = obj["display_name"].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj["name"].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: id
        ModelOption(id, label)
    }.distinctBy { it.id }
}
