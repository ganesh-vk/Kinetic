package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSLock
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithContentsOfFile
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFURLCreateWithFileSystemPath
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFURLPOSIXPathStyle
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.darwin.NSObject
import platform.posix.O_CREAT
import platform.posix.O_EXCL
import platform.posix.O_NOFOLLOW
import platform.posix.O_RDONLY
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.open
import platform.posix.unlink

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberPhotoPicker(
    onPhotosSelected: (List<String>) -> Unit,
    relativeReferences: Boolean,
    onError: () -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val currentOnPhotosSelected = rememberUpdatedState(onPhotosSelected)
    val currentRelativeReferences = rememberUpdatedState(relativeReferences)
    val currentOnError = rememberUpdatedState(onError)
    val delegate = remember {
        PhotoPickerDelegate(encodeJpeg = { currentRelativeReferences.value }) { paths, failed ->
            if (paths.isNotEmpty()) {
                scope.launch {
                    currentOnPhotosSelected.value(if (currentRelativeReferences.value) paths.map {
                        "check_in_photos/${it.substringAfterLast('/')}"
                    } else paths)
                }
            }
            if (failed) scope.launch { currentOnError.value() }
        }
    }

    return remember(delegate) {
        {
            val config = PHPickerConfiguration().apply {
                selectionLimit = MAX_PHOTO_SELECTION_LIMIT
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

private class PhotoPickerDelegate(
    private val encodeJpeg: () -> Boolean,
    private val onPhotosPicked: (List<String>, Boolean) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val results = didFinishPicking.filterIsInstance<PHPickerResult>()
        if (results.isEmpty()) return

        val documentsUrl = NSFileManager.defaultManager.URLsForDirectory(
            directory = NSDocumentDirectory,
            inDomains = NSUserDomainMask,
        ).firstOrNull() as? NSURL ?: run { onPhotosPicked(emptyList(), true); return }

        val photosDir = documentsUrl.URLByAppendingPathComponent("check_in_photos") ?: run { onPhotosPicked(emptyList(), true); return }
        NSFileManager.defaultManager.createDirectoryAtURL(
            url = photosDir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )

        val paths = MutableList<String?>(results.size) { null }
        val lock = NSLock()
        val importLock = NSLock()
        var pending = results.size

        fun finish(index: Int, path: String?) {
            lock.lock()
            paths[index] = path
            pending--
            val selectedPaths = if (pending == 0) paths.filterNotNull() else null
            lock.unlock()
            selectedPaths?.let { onPhotosPicked(it, it.size != results.size) }
        }

        results.forEachIndexed { index, result ->
            val provider = result.itemProvider
            val typeIdentifier = "public.image"
            if (provider.hasItemConformingToTypeIdentifier(typeIdentifier)) {
                provider.loadFileRepresentationForTypeIdentifier(typeIdentifier) { url, _ ->
                    importLock.lock()
                    val savedPath = try {
                        runCatching {
                            val source = url?.path ?: return@runCatching null
                            val destination = photosDir.URLByAppendingPathComponent("photo_${NSUUID().UUIDString}.jpg")
                                ?.path ?: return@runCatching null
                            copyBoundedPhoto(source, destination, encodeJpeg())
                        }.getOrNull()
                    } finally {
                        importLock.unlock()
                    }
                    finish(index, savedPath)
                }
            } else {
                finish(index, null)
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberImageBitmap(filePath: String, maxEdge: Int): ImageBitmap? {
    val bitmapState = produceState<ImageBitmap?>(initialValue = null, key1 = filePath, key2 = maxEdge) {
        value = withContext(Dispatchers.IO) {
            try {
                val resolvedPath = if (filePath.startsWith("check_in_photos/") && ".." !in filePath) {
                    val documents = NSFileManager.defaultManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask)
                        .firstOrNull() as? NSURL ?: return@withContext null
                    "${documents.path}/$filePath"
                } else filePath
                val nsData = previewJpeg(resolvedPath, maxEdge) ?: return@withContext null
                val length = nsData.length.toInt()
                if (length <= 0) return@withContext null
                val bytes = ByteArray(length)
                bytes.usePinned { pinned ->
                    platform.posix.memcpy(pinned.addressOf(0), nsData.bytes, nsData.length)
                }
                Image.makeFromEncoded(bytes).asComposeImageBitmap()
            } catch (_: Throwable) {
                null
            }
        }
    }
    return bitmapState.value
}

internal val UIApplication.firstKeyWindow: UIWindow?
    get() = connectedScenes
        .filterIsInstance<UIWindowScene>()
        .firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
        ?.keyWindow

private const val MAX_PHOTO_SELECTION_LIMIT = 10L
private const val PHOTO_JPEG_QUALITY = 0.9

/** The provider's temporary URL must be consumed inside its callback. Only new partial copies are removed. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Suppress("ReturnCount")
internal fun copyBoundedPhoto(
    source: String,
    destination: String,
    encodeJpeg: Boolean,
    io: PhotoFileIo = PhotoFileIo(),
): String? {
    val manager = NSFileManager.defaultManager
    val size = (manager.attributesOfItemAtPath(source, null)?.get(NSFileSize) as? NSNumber)?.longLongValue
        ?: return null
    if (size <= 0 || size > MAX_PHOTO_IMPORT_BYTES) return null
    val input = open(source, O_RDONLY)
    if (input < 0) return null
    var created = false
    var saved = false
    try {
        val copied = withPhotoFile(input, io) {
            // Exclusive creation ensures a failed import never overwrites/removes a retained photo.
            val output = open(destination, O_WRONLY or O_CREAT or O_EXCL, PHOTO_FILE_MODE)
            if (output < 0) false else {
                created = true
                withPhotoFile(output, io) { copyPhotoBytes(input, output, io) }
            }
        }
        if (!copied) return null
        if (encodeJpeg) {
            // Keep the existing JPEG normalization, but reject extreme decoded dimensions first.
            val jpeg = normalizedJpeg(destination) ?: return null
            if (jpeg.length == 0uL || jpeg.length > MAX_PHOTO_IMPORT_BYTES.toULong()) return null
            val bytes = ByteArray(jpeg.length.toInt())
            bytes.usePinned { platform.posix.memcpy(it.addressOf(0), jpeg.bytes, jpeg.length) }
            val output = open(destination, O_WRONLY or O_TRUNC or O_NOFOLLOW)
            if (output < 0 || !withPhotoFile(output, io) { writePhotoBytes(output, bytes, bytes.size, io) }) return null
        }
        saved = true
        return destination
    } finally {
        if (created && !saved) unlink(destination)
    }
}

/** Injectable syscall boundary for native read/write/close failure regressions. */
@OptIn(ExperimentalForeignApi::class)
internal open class PhotoFileIo {
    open fun read(file: Int, buffer: ByteArray): Long = buffer.usePinned {
        platform.posix.read(file, it.addressOf(0), buffer.size.toULong())
    }

    open fun write(file: Int, buffer: ByteArray, offset: Int, length: Int): Long = buffer.usePinned {
        platform.posix.write(file, it.addressOf(offset), length.toULong())
    }

    open fun close(file: Int): Int = platform.posix.close(file)
}

private fun withPhotoFile(file: Int, io: PhotoFileIo, operation: () -> Boolean): Boolean {
    var closed = false
    val succeeded = try {
        operation()
    } finally {
        // Do not retry close: the descriptor may already have been released on failure.
        closed = io.close(file) == 0
    }
    return succeeded && closed
}

@Suppress("ReturnCount")
private fun copyPhotoBytes(input: Int, output: Int, io: PhotoFileIo): Boolean {
    val buffer = ByteArray(PHOTO_COPY_BUFFER_BYTES)
    var total = 0L
    while (true) {
        val count = io.read(input, buffer)
        if (count == 0L) return total > 0
        if (count < 0 || count > buffer.size || count > MAX_PHOTO_IMPORT_BYTES - total) return false
        total += count
        if (!writePhotoBytes(output, buffer, count.toInt(), io)) return false
    }
}

private fun writePhotoBytes(output: Int, buffer: ByteArray, length: Int, io: PhotoFileIo): Boolean {
    var offset = 0
    while (offset < length) {
        val count = io.write(output, buffer, offset, length - offset)
        if (count <= 0 || count > length - offset) return false
        offset += count.toInt()
    }
    return true
}

private const val PHOTO_COPY_BUFFER_BYTES = 8192
private const val PHOTO_FILE_MODE = 384 // 0600: owner read/write only (open's variadic mode is an int).

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun normalizedJpeg(path: String): NSData? {
    if (!normalizationDimensionsAllowed(path)) return null
    val data = NSData.dataWithContentsOfFile(path) ?: return null
    return UIImageJPEGRepresentation(UIImage(data = data), PHOTO_JPEG_QUALITY)
}

@OptIn(ExperimentalForeignApi::class)
private fun normalizationDimensionsAllowed(path: String): Boolean = memScoped {
    val string = CFStringCreateWithCString(null, path, kCFStringEncodingUTF8) ?: return false
    val url = CFURLCreateWithFileSystemPath(null, string, kCFURLPOSIXPathStyle, false)
    CFRelease(string)
    if (url == null) return false
    val source = CGImageSourceCreateWithURL(url, null)
    CFRelease(url)
    if (source == null) return false
    try {
        val properties = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return false
        try {
            val width = alloc<IntVar>()
            val height = alloc<IntVar>()
            val widthNumber = CFDictionaryGetValue(properties, kCGImagePropertyPixelWidth) as? CFNumberRef ?: return false
            val heightNumber = CFDictionaryGetValue(properties, kCGImagePropertyPixelHeight) as? CFNumberRef ?: return false
            CFNumberGetValue(widthNumber, kCFNumberIntType, width.ptr) &&
                CFNumberGetValue(heightNumber, kCFNumberIntType, height.ptr) &&
                width.value > 0 && height.value > 0 && width.value.toLong() * height.value <= MAX_NORMALIZATION_PIXELS
        } finally {
            CFRelease(properties)
        }
    } finally {
        CFRelease(source)
    }
}

private const val MAX_NORMALIZATION_PIXELS = 16_000_000L

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun previewJpeg(path: String, maxEdge: Int = MAX_PHOTO_PREVIEW_EDGE, quality: Double = PHOTO_JPEG_QUALITY): NSData? = memScoped {
    val string = CFStringCreateWithCString(null, path, kCFStringEncodingUTF8) ?: return null
    val url = CFURLCreateWithFileSystemPath(null, string, kCFURLPOSIXPathStyle, false)
    CFRelease(string)
    if (url == null) return null
    val source = CGImageSourceCreateWithURL(url, null)
    CFRelease(url)
    if (source == null) return null
    try {
        val options = CFDictionaryCreateMutable(null, 0, null, null) ?: return null
        val edge = alloc<IntVar>().apply { value = maxEdge.coerceIn(MIN_PHOTO_PREVIEW_EDGE, MAX_PHOTO_PREVIEW_EDGE) }
        val number = CFNumberCreate(null, kCFNumberIntType, edge.ptr) ?: run { CFRelease(options); return null }
        try {
            CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
            CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
            CFDictionarySetValue(options, kCGImageSourceThumbnailMaxPixelSize, number)
            val image = CGImageSourceCreateThumbnailAtIndex(source, 0u, options) ?: return null
            try {
                UIImageJPEGRepresentation(UIImage(CGImage = image), quality)
            } finally {
                platform.CoreGraphics.CGImageRelease(image)
            }
        } finally {
            CFRelease(number)
            CFRelease(options)
        }
    } finally {
        CFRelease(source)
    }
}
