package app.kinetic.workout.ui.platform

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import app.kinetic.workout.assistant.ChatImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberChatImagePicker(
    maxItems: Int,
    onImagesPicked: (List<ChatImage>) -> Unit,
    onError: () -> Unit,
): () -> Unit {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val currentOnImagesPicked = rememberUpdatedState(onImagesPicked)
    val currentOnError = rememberUpdatedState(onError)
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxItems),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val images = withContext(Dispatchers.IO) { uris.mapNotNull { loadChatImage(resolver, it) } }
                if (images.isNotEmpty()) currentOnImagesPicked.value(images)
                if (images.size != uris.size) currentOnError.value()
            }
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

internal actual fun decodeChatImage(bytes: ByteArray, maxEdge: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = photoSampleSize(bounds.outWidth, bounds.outHeight, maxEdge) }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

/** Decodes [uri] at no more than twice [CHAT_IMAGE_MAX_EDGE], then scales and rotates upright before encoding. */
private fun loadChatImage(resolver: ContentResolver, uri: Uri): ChatImage? {
    return try {
        val size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        if (size > MAX_PHOTO_IMPORT_BYTES) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Half the bounding sample keeps the decoded edge above the target so the final scale is exact.
        val sample = (photoSampleSize(bounds.outWidth, bounds.outHeight, CHAT_IMAGE_MAX_EDGE) / 2).coerceAtLeast(1)
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val upright = uprightScaled(decoded, orientation)
        val bytes = ByteArrayOutputStream().use { output ->
            upright.compress(Bitmap.CompressFormat.JPEG, CHAT_IMAGE_JPEG_QUALITY, output)
            output.toByteArray()
        }
        if (upright !== decoded) upright.recycle()
        decoded.recycle()
        if (bytes.isEmpty()) null else ChatImage(CHAT_IMAGE_MIME_TYPE, bytes)
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun uprightScaled(bitmap: Bitmap, orientation: Int): Bitmap {
    val edge = maxOf(bitmap.width, bitmap.height)
    val scale = if (edge > CHAT_IMAGE_MAX_EDGE) CHAT_IMAGE_MAX_EDGE.toFloat() / edge else 1f
    val matrix = Matrix().apply { postScale(scale, scale) }
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(DEGREES_180)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> matrix.apply { postRotate(DEGREES_90) }.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(DEGREES_90)
        ExifInterface.ORIENTATION_TRANSVERSE -> matrix.apply { postRotate(DEGREES_270) }.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(DEGREES_270)
    }
    if (matrix.isIdentity) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

private const val DEGREES_90 = 90f
private const val DEGREES_180 = 180f
private const val DEGREES_270 = 270f
