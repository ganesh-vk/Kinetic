package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.history.ConversationFiles
import app.kinetic.workout.core.logging.Logger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionComplete
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionComplete
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.posix.memcpy

private const val TAG = "AssistantStore"
private const val DIRECTORY_NAME = "assistant_chats"
private const val FILE_SUFFIX = ".json"
private const val IMAGES_SUFFIX = ".images"
private const val IMAGE_SUFFIX = ".bin"

/**
 * Each conversation as its own file under Application Support/assistant_chats, with its images in `<id>.images/`
 * beside it, encrypted by Data Protection (complete: unreadable while the device is locked) and excluded from
 * iCloud and device backups.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosConversationFiles(private val logger: Logger) : ConversationFiles {
    private val fileManager = NSFileManager.defaultManager

    private val directory: NSURL? by lazy {
        val base = fileManager.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).firstOrNull() as? NSURL
        base?.URLByAppendingPathComponent(DIRECTORY_NAME, isDirectory = true)
    }

    override fun list(): List<String> = names(directory, FILE_SUFFIX)

    override fun read(name: String): String? {
        val data = file(name)?.let { NSData.dataWithContentsOfURL(it) } ?: return null
        return NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
    }

    override fun write(name: String, value: String) {
        val data = (value as NSString).dataUsingEncoding(NSUTF8StringEncoding)
        val url = file(name)
        val saved = data != null && url != null && ensureDirectory() &&
            data.writeToURL(url, NSDataWritingAtomic or NSDataWritingFileProtectionComplete, null)
        if (!saved) logger.e(TAG, "Could not save assistant chat")
    }

    override fun delete(name: String) {
        file(name)?.let { fileManager.removeItemAtURL(it, null) }
        images(name)?.let { fileManager.removeItemAtURL(it, null) }
    }

    override fun imageNames(conversation: String): List<String> = names(images(conversation), IMAGE_SUFFIX)

    override fun readImage(conversation: String, name: String): ByteArray? {
        val data = image(conversation, name)?.let { NSData.dataWithContentsOfURL(it) } ?: return null
        val bytes = ByteArray(data.length.toInt())
        if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return bytes
    }

    override fun writeImage(conversation: String, name: String, bytes: ByteArray) {
        val url = image(conversation, name)
        val folder = images(conversation)
        val saved = bytes.isNotEmpty() && url != null && folder != null && ensureDirectory() && createDirectory(folder) &&
            bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
                .writeToURL(url, NSDataWritingAtomic or NSDataWritingFileProtectionComplete, null)
        if (!saved) logger.e(TAG, "Could not save assistant chat image")
    }

    override fun deleteImage(conversation: String, name: String) {
        image(conversation, name)?.let { fileManager.removeItemAtURL(it, null) }
    }

    override fun deleteAll() {
        directory?.let { fileManager.removeItemAtURL(it, null) }
    }

    private fun names(folder: NSURL?, suffix: String): List<String> {
        val path = folder?.path ?: return emptyList()
        return fileManager.contentsOfDirectoryAtPath(path, null).orEmpty()
            .filterIsInstance<String>()
            .filter { it.endsWith(suffix) }
            .map { it.removeSuffix(suffix) }
    }

    private fun file(name: String): NSURL? = directory?.URLByAppendingPathComponent(name + FILE_SUFFIX)

    private fun images(conversation: String): NSURL? =
        directory?.URLByAppendingPathComponent(conversation + IMAGES_SUFFIX, isDirectory = true)

    private fun image(conversation: String, name: String): NSURL? = images(conversation)?.URLByAppendingPathComponent(name + IMAGE_SUFFIX)

    private fun ensureDirectory(): Boolean {
        val url = directory ?: return false
        // Excluding the directory excludes everything in it, including the image folders.
        return createDirectory(url) && url.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
    }

    private fun createDirectory(url: NSURL): Boolean = fileManager.createDirectoryAtURL(
        url,
        withIntermediateDirectories = true,
        attributes = mapOf<Any?, Any?>(NSFileProtectionKey to NSFileProtectionComplete),
        error = null,
    )
}
