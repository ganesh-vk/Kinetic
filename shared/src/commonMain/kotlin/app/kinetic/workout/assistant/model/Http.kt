package app.kinetic.workout.assistant.model

import app.kinetic.workout.assistant.AssistantFailure
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readUTF8Line
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val MAX_ERROR_MESSAGE_CHARS = 200
private const val SSE_DATA_PREFIX = "data:"

internal val AssistantJson = Json { ignoreUnknownKeys = true }

private val USAGE_LIMIT_CODES = setOf(
    "subscription_sharing_usage_limit_exceeded",
    "subscription_sharing_usage_unavailable",
)

internal fun isUsageLimitCode(code: String?): Boolean = code in USAGE_LIMIT_CODES

/** POSTs [body] as JSON and hands the open streaming response to [block]; the body is never logged. */
internal suspend fun HttpClient.postJsonStream(
    url: String,
    headers: Map<String, String>,
    body: JsonObject,
    block: suspend (HttpResponse) -> Unit,
) {
    preparePost(url) {
        headers.forEach { (name, value) -> header(name, value) }
        header(HttpHeaders.Accept, "text/event-stream")
        setBody(TextContent(body.toString(), ContentType.Application.Json))
    }.execute { response -> block(response) }
}

/**
 * Reads server-sent event `data:` payloads, joining multi-line events. Stops at the end of the
 * stream or when [onData] returns false.
 */
internal suspend fun ByteReadChannel.readSseData(onData: suspend (String) -> Boolean) {
    val pending = StringBuilder()
    var reading = true
    while (reading) {
        val line = readUTF8Line()?.removeSuffix("\r")
        reading = when {
            line == null -> {
                flushSse(pending, onData)
                false
            }
            line.isEmpty() -> flushSse(pending, onData)
            line.startsWith(SSE_DATA_PREFIX) -> {
                if (pending.isNotEmpty()) pending.append('\n')
                pending.append(line.removePrefix(SSE_DATA_PREFIX).removePrefix(" "))
                true
            }
            else -> true
        }
    }
}

private suspend fun flushSse(pending: StringBuilder, onData: suspend (String) -> Boolean): Boolean {
    if (pending.isEmpty()) return true
    val data = pending.toString()
    pending.clear()
    return onData(data)
}

internal fun parseJsonObject(text: String): JsonObject? =
    try {
        AssistantJson.parseToJsonElement(text) as? JsonObject
    } catch (ignored: SerializationException) {
        null
    }

internal fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

internal data class ProviderError(val code: String?, val message: String?)

/** Accepts `{"error":{"code","message"}}`, `{"error":"..."}`, `{"detail":"..."}` and `{"message":"..."}`. */
internal fun providerError(element: JsonObject?): ProviderError {
    val error = element?.get("error")
    val nested = error as? JsonObject
    val message = nested?.get("message").stringOrNull()
        ?: error.stringOrNull()
        ?: element?.get("detail").stringOrNull()
        ?: element?.get("message").stringOrNull()
    val code = nested?.get("code").stringOrNull() ?: element?.get("code").stringOrNull()
    return ProviderError(code, message?.trim()?.take(MAX_ERROR_MESSAGE_CHARS)?.ifBlank { null })
}

/** Maps a non-success HTTP status. [planUsage] marks subscription plan routes, where 429 means a usage limit. */
internal fun httpFailure(status: HttpStatusCode, body: String, planUsage: Boolean): AssistantFailure {
    val error = providerError(parseJsonObject(body))
    return when {
        isUsageLimitCode(error.code) -> AssistantFailure.UsageLimit
        status == HttpStatusCode.Unauthorized || status == HttpStatusCode.Forbidden -> AssistantFailure.Unauthorized
        status == HttpStatusCode.TooManyRequests && planUsage -> AssistantFailure.UsageLimit
        else -> AssistantFailure.Provider(error.message ?: "Request failed (${status.value})")
    }
}

internal fun JsonObject.objectOrNull(name: String): JsonObject? = get(name) as? JsonObject
