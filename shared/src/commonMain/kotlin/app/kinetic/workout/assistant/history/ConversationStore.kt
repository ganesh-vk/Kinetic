package app.kinetic.workout.assistant.history

import app.kinetic.workout.assistant.AssistantConversations
import app.kinetic.workout.assistant.ChatImage
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.Conversation
import app.kinetic.workout.assistant.ConversationSummary
import app.kinetic.workout.assistant.model.AssistantJson
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

internal const val TITLE_MAX_LENGTH = 80

/**
 * One file per conversation, named by its id, with each attached image in its own file under it; summaries are
 * read from the files once, off the main thread.
 */
internal class ConversationStore(
    private val files: ConversationFiles,
    private val now: () -> Instant = { Clock.System.now() },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AssistantConversations {
    private val mutex = Mutex()
    private val list = MutableStateFlow<List<ConversationSummary>>(emptyList())
    private val loaded = CoroutineScope(SupervisorJob() + dispatcher).async {
        list.value = files.list()
            .mapNotNull { name -> read(name)?.takeIf { it.id == name }?.summary() }
            .sortedByDescending { it.updatedAt }
    }

    override val summaries: StateFlow<List<ConversationSummary>> = list.asStateFlow()

    override suspend fun latest(): Conversation? {
        loaded.await()
        return list.value.firstOrNull()?.let { load(it.id) }
    }

    override suspend fun load(id: String): Conversation? {
        loaded.await()
        if (list.value.none { it.id == id }) return null
        return withContext(dispatcher) {
            read(id)?.toConversation { image -> files.readImage(id, image.id)?.let { ChatImage(image.mimeType, it) } }
        }
    }

    override suspend fun save(id: String?, items: List<ChatItem>): String {
        loaded.await()
        return mutex.withLock {
            val conversationId = id ?: Uuid.random().toString()
            val updatedAt = now()
            // Off the caller's thread: image ids hash the image bytes.
            val stored = withContext(dispatcher) {
                StoredConversation(conversationId, conversationTitle(items), updatedAt, items.map { it.toStored() }).also { write(it, items) }
            }
            list.value = listOf(stored.summary()) + list.value.filterNot { it.id == stored.id }
            stored.id
        }
    }

    override suspend fun delete(id: String) {
        loaded.await()
        mutex.withLock {
            withContext(dispatcher) { files.delete(id) }
            list.value = list.value.filterNot { it.id == id }
        }
    }

    override suspend fun deleteAll() {
        loaded.await()
        mutex.withLock {
            withContext(dispatcher) { files.deleteAll() }
            list.value = emptyList()
        }
    }

    /** Writes new images first and removes ones no longer referenced last, so the file never points at a missing image. */
    private fun write(stored: StoredConversation, items: List<ChatItem>) {
        val existing = files.imageNames(stored.id).toSet()
        val images = items.filterIsInstance<ChatItem.User>().flatMap { it.images }.associateBy(::imageId)
        images.forEach { (name, image) -> if (name !in existing) files.writeImage(stored.id, name, image.bytes) }
        files.write(stored.id, AssistantJson.encodeToString(StoredConversation.serializer(), stored))
        (existing - images.keys).forEach { files.deleteImage(stored.id, it) }
    }

    private fun read(name: String): StoredConversation? {
        val text = files.read(name) ?: return null
        return try {
            AssistantJson.decodeFromString(StoredConversation.serializer(), text)
        } catch (ignored: IllegalArgumentException) {
            // Includes SerializationException: an unreadable file is skipped rather than blocking the history.
            null
        }
    }
}

/** First user message, first line only, at most [TITLE_MAX_LENGTH] characters. */
/** Title for a chat whose messages so far are only images. */
private const val IMAGE_TITLE = "Image"

internal fun conversationTitle(items: List<ChatItem>): String {
    val users = items.filterIsInstance<ChatItem.User>()
    val text = users.firstOrNull { it.text.isNotBlank() }?.text ?: return if (users.any { it.images.isNotEmpty() }) IMAGE_TITLE else ""
    return text.trim().lineSequence().first().trim().take(TITLE_MAX_LENGTH).trimEnd()
}
