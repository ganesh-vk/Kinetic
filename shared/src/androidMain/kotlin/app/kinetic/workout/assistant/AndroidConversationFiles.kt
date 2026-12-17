package app.kinetic.workout.assistant

import android.content.Context
import app.kinetic.workout.assistant.history.ConversationFiles
import app.kinetic.workout.core.logging.Logger
import java.io.File

private const val TAG = "AssistantStore"
private const val FILE_SUFFIX = ".bin"

private const val IMAGES_SUFFIX = ".images"

/** [AtomicFile][android.util.AtomicFile] keeps the previous version here while writing on older Android versions. */
private const val BACKUP_SUFFIX = ".bak"

/**
 * Each conversation as its own [EncryptedFile] under `noBackupFilesDir/assistant_chats` (never part of Auto Backup),
 * with its images as encrypted files in `<id>.images/` beside it.
 */
internal class AndroidConversationFiles(context: Context, private val logger: Logger) : ConversationFiles {
    private val directory = File(context.noBackupFilesDir, "assistant_chats")

    override fun list(): List<String> = names(directory)

    override fun read(name: String): String? = file(name).read()

    override fun write(name: String, value: String) {
        if (ensureDirectory(directory)) file(name).write(value)
    }

    override fun delete(name: String) {
        file(name).delete()
        images(name).deleteRecursively()
    }

    override fun imageNames(conversation: String): List<String> = names(images(conversation))

    override fun readImage(conversation: String, name: String): ByteArray? = image(conversation, name).readBytes()

    override fun writeImage(conversation: String, name: String, bytes: ByteArray) {
        if (ensureDirectory(images(conversation))) image(conversation, name).writeBytes(bytes)
    }

    override fun deleteImage(conversation: String, name: String) = image(conversation, name).delete()

    override fun deleteAll() {
        directory.deleteRecursively()
    }

    private fun names(folder: File): List<String> = folder.list().orEmpty()
        .map { it.removeSuffix(BACKUP_SUFFIX) }
        .filter { it.endsWith(FILE_SUFFIX) }
        .map { it.removeSuffix(FILE_SUFFIX) }
        .distinct()

    private fun ensureDirectory(folder: File): Boolean {
        val ready = folder.isDirectory || folder.mkdirs()
        if (!ready) logger.e(TAG, "Could not create an assistant chat directory")
        return ready
    }

    private fun file(name: String) = EncryptedFile(File(directory, name + FILE_SUFFIX), logger, "assistant chat")

    private fun images(conversation: String) = File(directory, conversation + IMAGES_SUFFIX)

    private fun image(conversation: String, name: String) =
        EncryptedFile(File(images(conversation), name + FILE_SUFFIX), logger, "assistant chat image")
}
