package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSInputStream
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeContent
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberCsvFilePicker(
    onFileSelected: (String) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val currentOnFileSelected = rememberUpdatedState(onFileSelected)
    val currentOnError = rememberUpdatedState(onError)
    val delegate = remember {
        CsvDocumentPickerDelegate { url ->
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { readCsv(url) }
                }.onSuccess(currentOnFileSelected.value)
                    .onFailure { currentOnError.value(it.message ?: "The selected file could not be read.") }
            }
        }
    }
    return remember(delegate) {
        {
            val csvType = UTType.typeWithFilenameExtension("csv") ?: UTTypeContent
            val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(csvType))
            picker.allowsMultipleSelection = false
            picker.delegate = delegate
            UIApplication.sharedApplication.firstKeyWindow?.rootViewController?.presentViewController(
                picker,
                animated = true,
                completion = null,
            )
        }
    }
}

private class CsvDocumentPickerDelegate(
    private val onFilePicked: (NSURL) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentAtURL: NSURL) {
        onFilePicked(didPickDocumentAtURL)
    }

    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onFilePicked)
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun readCsv(url: NSURL): String {
    url.startAccessingSecurityScopedResource()
    return try {
        val stream = NSInputStream.inputStreamWithURL(url)
            ?: error("The selected file could not be opened.")
        val chunks = mutableListOf<ByteArray>()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var totalBytes = 0
        stream.open()
        try {
            while (true) {
                val bytesRead = buffer.usePinned { stream.read(it.addressOf(0).reinterpret(), buffer.size.toULong()) }
                if (bytesRead < 0) error(stream.streamError?.localizedDescription ?: "The selected file could not be read.")
                if (bytesRead == 0L) break
                totalBytes += bytesRead.toInt()
                require(totalBytes <= MAX_CSV_BYTES) { "The selected CSV is larger than 25 MB." }
                chunks += buffer.copyOf(bytesRead.toInt())
            }
        } finally {
            stream.close()
        }
        ByteArray(totalBytes).also { bytes ->
            var offset = 0
            chunks.forEach { chunk ->
                chunk.copyInto(bytes, destinationOffset = offset)
                offset += chunk.size
            }
        }.decodeToString()
    } finally {
        url.stopAccessingSecurityScopedResource()
    }
}

private val UIApplication.firstKeyWindow: UIWindow?
    get() = connectedScenes
        .filterIsInstance<UIWindowScene>()
        .firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
        ?.keyWindow

private const val MAX_CSV_BYTES = 25 * 1024 * 1024
