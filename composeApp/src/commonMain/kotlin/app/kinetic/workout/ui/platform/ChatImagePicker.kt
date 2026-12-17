package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import app.kinetic.workout.assistant.ChatImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Picks up to [maxItems] images for a chat message, downscaled to [CHAT_IMAGE_MAX_EDGE] and re-encoded as JPEG
 * in memory. Nothing is copied into the workout photo store.
 */
@Composable
expect fun rememberChatImagePicker(
    maxItems: Int,
    onImagesPicked: (List<ChatImage>) -> Unit,
    onError: () -> Unit = {},
): () -> Unit

/** Decodes encoded image bytes, subsampled towards [maxEdge] where the platform supports it. Null when unreadable. */
internal expect fun decodeChatImage(bytes: ByteArray, maxEdge: Int): ImageBitmap?

@Composable
internal fun rememberChatImageBitmap(image: ChatImage, maxEdge: Int = CHAT_IMAGE_MAX_EDGE): State<ImageBitmap?> =
    produceState<ImageBitmap?>(initialValue = null, key1 = image, key2 = maxEdge) {
        value = withContext(Dispatchers.Default) { decodeChatImage(image.bytes, maxEdge) }
    }

internal const val CHAT_IMAGE_MAX_EDGE = 1568
internal const val CHAT_IMAGE_JPEG_QUALITY = 85
internal const val CHAT_IMAGE_MIME_TYPE = "image/jpeg"
