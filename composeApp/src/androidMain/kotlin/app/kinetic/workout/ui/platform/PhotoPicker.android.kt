package app.kinetic.workout.ui.platform

import android.graphics.BitmapFactory
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

@Composable
actual fun rememberPhotoPicker(
    onPhotosSelected: (List<String>) -> Unit,
    relativeReferences: Boolean,
    onError: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnPhotosSelected = rememberUpdatedState(onPhotosSelected)
    val currentRelativeReferences = rememberUpdatedState(relativeReferences)
    val currentOnError = rememberUpdatedState(onError)

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val relative = currentRelativeReferences.value
                val savedPaths = copyPickedPhotos(uris, context.filesDir, relative) { uri ->
                    try {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
                            require(it.length <= MAX_PHOTO_IMPORT_BYTES) { "Photo is too large" }
                        }
                        val input = context.contentResolver.openInputStream(uri) ?: return@copyPickedPhotos null
                        input.use { stream ->
                            copyPhotoToAppStorage(context.filesDir, stream, relative)
                        }
                    } catch (_: Throwable) {
                        null
                    }
                }
                if (savedPaths.isNotEmpty()) {
                    currentOnPhotosSelected.value(savedPaths)
                }
                if (savedPaths.size != uris.size) currentOnError.value()
            }
        }
    }

    return {
        launcher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }
}

/**
 * Copies each picked item off the main thread. If the caller is cancelled (the user left
 * mid-import) before the references are returned, the copies are deleted so none are orphaned.
 */
internal suspend fun <T> copyPickedPhotos(
    items: List<T>,
    filesDir: File,
    relative: Boolean,
    copy: (T) -> String?,
): List<String> {
    val saved = mutableListOf<String>()
    try {
        withContext(Dispatchers.IO) {
            items.forEach { item ->
                ensureActive()
                copy(item)?.let(saved::add)
            }
        }
        currentCoroutineContext().ensureActive()
        return saved
    } catch (cancelled: CancellationException) {
        withContext(NonCancellable + Dispatchers.IO) {
            saved.forEach { reference -> (if (relative) File(filesDir, reference) else File(reference)).delete() }
        }
        throw cancelled
    }
}

/** Copy before handing a reference to persistence; a picker grant is never stored. */
internal fun copyPhotoToAppStorage(filesDir: File, input: InputStream, relative: Boolean): String {
    val directory = File(filesDir, "check_in_photos").apply { mkdirs() }
    val destination = File(directory, "photo_${UUID.randomUUID()}.jpg")
    var copied = false
    try {
        FileOutputStream(destination).use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                require(total <= MAX_PHOTO_IMPORT_BYTES) { "Photo is too large" }
                output.write(buffer, 0, read)
            }
        }
        check(destination.length() > 0L) { "Photo is empty" }
        copied = true
        return if (relative) "check_in_photos/${destination.name}" else destination.absolutePath
    } finally {
        if (!copied) destination.delete()
    }
}

@Composable
actual fun rememberImageBitmap(filePath: String, maxEdge: Int): ImageBitmap? {
    val context = LocalContext.current
    val bitmapState = produceState<ImageBitmap?>(initialValue = null, key1 = filePath, key2 = maxEdge) {
        value = withContext(Dispatchers.IO) {
            try {
                val file = if (filePath.startsWith("check_in_photos/") && ".." !in filePath) File(context.filesDir, filePath) else File(filePath)
                if (!file.exists()) return@withContext null
                decodePhotoPreview(file, maxEdge)?.asImageBitmap()
            } catch (_: Throwable) {
                null
            }
        }
    }
    return bitmapState.value
}

internal fun decodePhotoPreview(file: File, maxEdge: Int = MAX_PHOTO_PREVIEW_EDGE): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inSampleSize = photoSampleSize(options.outWidth, options.outHeight, maxEdge)
    options.inJustDecodeBounds = false
    return BitmapFactory.decodeFile(file.absolutePath, options)
}
