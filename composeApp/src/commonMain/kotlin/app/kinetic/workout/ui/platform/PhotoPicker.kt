package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

@Composable
expect fun rememberPhotoPicker(
    onPhotosSelected: (List<String>) -> Unit,
    relativeReferences: Boolean = false,
    onError: () -> Unit = {},
): () -> Unit

@Composable
expect fun rememberImageBitmap(filePath: String, maxEdge: Int = MAX_PHOTO_PREVIEW_EDGE): ImageBitmap?

internal const val MAX_PHOTO_IMPORT_BYTES = 25L * 1024 * 1024
internal const val MAX_PHOTO_PREVIEW_EDGE = 2048
internal const val PHOTO_THUMBNAIL_EDGE = 512
internal const val MIN_PHOTO_PREVIEW_EDGE = 64

/** Power-of-two subsampling bounds both dimensions without decoding the original pixels. */
internal fun photoSampleSize(width: Int, height: Int, maxEdge: Int = MAX_PHOTO_PREVIEW_EDGE): Int {
    val edge = maxEdge.coerceIn(MIN_PHOTO_PREVIEW_EDGE, MAX_PHOTO_PREVIEW_EDGE)
    var sample = 1
    while (width.toLong() > edge.toLong() * sample ||
        height.toLong() > edge.toLong() * sample
    ) {
        sample *= 2
    }
    return sample
}
