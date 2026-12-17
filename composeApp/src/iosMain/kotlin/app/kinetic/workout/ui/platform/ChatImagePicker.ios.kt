package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import app.kinetic.workout.assistant.ChatImage
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSLock
import platform.Foundation.NSNumber
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberChatImagePicker(
    maxItems: Int,
    onImagesPicked: (List<ChatImage>) -> Unit,
    onError: () -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val currentOnImagesPicked = rememberUpdatedState(onImagesPicked)
    val currentOnError = rememberUpdatedState(onError)
    // The picker holds its delegate weakly; remember keeps it alive.
    val delegate = remember {
        ChatImagePickerDelegate { images, failed ->
            scope.launch {
                if (images.isNotEmpty()) currentOnImagesPicked.value(images)
                if (failed) currentOnError.value()
            }
        }
    }
    return remember(delegate, maxItems) {
        {
            val config = PHPickerConfiguration().apply {
                selectionLimit = maxItems.toLong()
                filter = PHPickerFilter.imagesFilter()
            }
            val picker = PHPickerViewController(configuration = config)
            picker.delegate = delegate
            UIApplication.sharedApplication.firstKeyWindow?.rootViewController?.presentViewController(
                picker,
                animated = true,
                completion = null,
            )
        }
    }
}

internal actual fun decodeChatImage(bytes: ByteArray, maxEdge: Int): ImageBitmap? = try {
    Image.makeFromEncoded(bytes).toComposeImageBitmap()
} catch (_: IllegalArgumentException) {
    null
}

private class ChatImagePickerDelegate(
    private val onImagesPicked: (List<ChatImage>, Boolean) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val results = didFinishPicking.filterIsInstance<PHPickerResult>()
        if (results.isEmpty()) return

        val images = MutableList<ChatImage?>(results.size) { null }
        val lock = NSLock()
        var pending = results.size

        fun finish(index: Int, image: ChatImage?) {
            lock.lock()
            images[index] = image
            pending--
            val picked = if (pending == 0) images.filterNotNull() else null
            lock.unlock()
            picked?.let { onImagesPicked(it, it.size != results.size) }
        }

        results.forEachIndexed { index, result ->
            val provider = result.itemProvider
            if (provider.hasItemConformingToTypeIdentifier(IMAGE_TYPE_IDENTIFIER)) {
                // The temporary file is only valid inside this callback.
                provider.loadFileRepresentationForTypeIdentifier(IMAGE_TYPE_IDENTIFIER) { url, _ ->
                    finish(index, url?.path?.let(::chatImageFromFile))
                }
            } else {
                finish(index, null)
            }
        }
    }
}

/** Downscales with the EXIF orientation applied and re-encodes as JPEG. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun chatImageFromFile(path: String): ChatImage? {
    val size = (NSFileManager.defaultManager.attributesOfItemAtPath(path, null)?.get(NSFileSize) as? NSNumber)?.longLongValue
    if (size == null || size <= 0 || size > MAX_PHOTO_IMPORT_BYTES) return null
    val jpeg = previewJpeg(path, CHAT_IMAGE_MAX_EDGE, CHAT_IMAGE_JPEG_QUALITY / PERCENT) ?: return null
    val length = jpeg.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned -> platform.posix.memcpy(pinned.addressOf(0), jpeg.bytes, jpeg.length) }
    return ChatImage(CHAT_IMAGE_MIME_TYPE, bytes)
}

private const val IMAGE_TYPE_IDENTIFIER = "public.image"
private const val PERCENT = 100.0
