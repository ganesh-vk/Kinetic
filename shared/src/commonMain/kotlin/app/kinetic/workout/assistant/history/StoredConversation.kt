package app.kinetic.workout.assistant.history

import app.kinetic.workout.assistant.ChatImage
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.Conversation
import app.kinetic.workout.assistant.ConversationSummary
import app.kinetic.workout.assistant.ToolCall
import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val FNV_OFFSET_BASIS = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
private const val FNV_PRIME = 0x100000001b3L
private const val HEX_RADIX = 16
private const val BYTE_MASK = 0xffL

/**
 * Per-device private files, one per conversation plus one per attached image, kept outside backups and
 * encrypted at rest. Implementations block; call them off the main thread.
 */
internal interface ConversationFiles {
    /** Names of the stored conversation files. */
    fun list(): List<String>

    fun read(name: String): String?

    fun write(name: String, value: String)

    /** Deletes the conversation file and every image stored under it. */
    fun delete(name: String)

    /** Names of the images stored under [conversation]. */
    fun imageNames(conversation: String): List<String>

    fun readImage(conversation: String, name: String): ByteArray?

    fun writeImage(conversation: String, name: String, bytes: ByteArray)

    fun deleteImage(conversation: String, name: String)

    /** Deletes every conversation and image, including unreadable ones. */
    fun deleteAll()
}

/** One conversation file. Every item is kept so a resumed chat gives the model the same context. */
@Serializable
internal data class StoredConversation(
    val id: String,
    val title: String,
    val updatedAt: Instant,
    val items: List<StoredItem>,
)

@Serializable
internal sealed interface StoredItem {
    @Serializable
    @SerialName("user")
    data class User(val text: String, val images: List<StoredImage> = emptyList()) : StoredItem

    @Serializable
    @SerialName("assistant")
    data class Assistant(val text: String, val toolCalls: List<StoredToolCall> = emptyList()) : StoredItem

    @Serializable
    @SerialName("tool_result")
    data class ToolResult(val callId: String, val name: String, val output: String) : StoredItem
}

/** An image kept in its own file under the conversation; [id] is the file name, derived from the content. */
@Serializable
internal data class StoredImage(val id: String, val mimeType: String)

@Serializable
internal data class StoredToolCall(val id: String, val name: String, val arguments: String)

internal fun StoredConversation.summary(): ConversationSummary = ConversationSummary(id, title, updatedAt)

/** [image] loads a stored image's bytes; an image that cannot be read is left out. */
internal fun StoredConversation.toConversation(image: (StoredImage) -> ChatImage?): Conversation =
    Conversation(id, title, items.map { it.toChatItem(image) })

internal fun ChatItem.toStored(): StoredItem = when (this) {
    is ChatItem.User -> StoredItem.User(text, images.map { StoredImage(imageId(it), it.mimeType) })
    is ChatItem.Assistant -> StoredItem.Assistant(text, toolCalls.map { StoredToolCall(it.id, it.name, it.arguments) })
    is ChatItem.ToolResult -> StoredItem.ToolResult(callId, name, output)
}

private fun StoredItem.toChatItem(image: (StoredImage) -> ChatImage?): ChatItem = when (this) {
    is StoredItem.User -> ChatItem.User(text, images.mapNotNull(image))
    is StoredItem.Assistant -> ChatItem.Assistant(text, toolCalls.map { ToolCall(it.id, it.name, it.arguments) })
    is StoredItem.ToolResult -> ChatItem.ToolResult(callId, name, output)
}

/**
 * Content-derived file name (64-bit FNV-1a of the type and bytes, plus the size), so an image is written
 * once however often its conversation is saved.
 */
internal fun imageId(image: ChatImage): String {
    var hash = FNV_OFFSET_BASIS
    val mix = { byte: Byte -> hash = (hash xor (byte.toLong() and BYTE_MASK)) * FNV_PRIME }
    image.mimeType.encodeToByteArray().forEach(mix)
    image.bytes.forEach(mix)
    return hash.toULong().toString(HEX_RADIX) + "-" + image.bytes.size
}
