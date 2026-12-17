package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.history.ConversationFiles
import app.kinetic.workout.assistant.settings.SecureStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineDispatcher

internal class MemoryConversationFiles(val files: MutableMap<String, String> = mutableMapOf()) : ConversationFiles {
    /** Image bytes by conversation, then image name. */
    val images = mutableMapOf<String, MutableMap<String, ByteArray>>()
    val imageWrites = mutableListOf<String>()

    override fun list(): List<String> = files.keys.toList()

    override fun read(name: String): String? = files[name]

    override fun write(name: String, value: String) {
        files[name] = value
    }

    override fun delete(name: String) {
        files.remove(name)
        images.remove(name)
    }

    override fun imageNames(conversation: String): List<String> = images[conversation]?.keys?.toList().orEmpty()

    override fun readImage(conversation: String, name: String): ByteArray? = images[conversation]?.get(name)

    override fun writeImage(conversation: String, name: String, bytes: ByteArray) {
        imageWrites += name
        images.getOrPut(conversation) { mutableMapOf() }[name] = bytes
    }

    override fun deleteImage(conversation: String, name: String) {
        images[conversation]?.remove(name)
    }

    override fun deleteAll() {
        files.clear()
        images.clear()
    }
}

internal class MemorySecureStore(var value: String? = null) : SecureStore {
    override fun read(): String? = value

    override fun write(value: String) {
        this.value = value
    }
}

/** A client whose requests are answered by [handler] and recorded; pass the test dispatcher to stay on virtual time. */
internal class FakeHttp(
    engineDispatcher: CoroutineDispatcher? = null,
    private val handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
) {
    val requests = mutableListOf<HttpRequestData>()
    val bodies = mutableListOf<String>()

    val client = HttpClient(
        MockEngine(
            MockEngineConfig().apply {
                dispatcher = engineDispatcher
                addHandler { request ->
                    requests += request
                    bodies += request.body.toByteArray().decodeToString()
                    handler(request)
                }
            },
        ),
    ) { expectSuccess = false }
}

internal fun MockRequestHandleScope.sse(vararg events: String) = respond(
    content = events.joinToString("") { "data: $it\n\n" },
    status = HttpStatusCode.OK,
    headers = headersOf(HttpHeaders.ContentType, "text/event-stream"),
)

internal fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) = respond(
    content = body,
    status = status,
    headers = headersOf(HttpHeaders.ContentType, "application/json"),
)
