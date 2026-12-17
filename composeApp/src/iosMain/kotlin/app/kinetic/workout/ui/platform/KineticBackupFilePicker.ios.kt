package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSInputStream
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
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
actual fun rememberKineticBackupFileActions(
    onBackupImported: (String) -> Unit,
    onExported: () -> Unit,
    onExportCancelled: () -> Unit,
    onError: (String) -> Unit,
): KineticBackupFileActions {
    val scope = rememberCoroutineScope()
    val currentImported = rememberUpdatedState(onBackupImported)
    val currentExported = rememberUpdatedState(onExported)
    val currentExportCancelled = rememberUpdatedState(onExportCancelled)
    val currentError = rememberUpdatedState(onError)
    val pendingExportUrl = remember { mutableStateOf<NSURL?>(null) }
    val finishExport = {
        pendingExportUrl.value?.let { url -> NSFileManager.defaultManager.removeItemAtURL(url, null) }
        pendingExportUrl.value = null
    }
    val importDelegate = remember {
        BackupDocumentPickerDelegate { url ->
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { readBackup(url) } }
                    .onSuccess(currentImported.value)
                    .onFailure { currentError.value(it.message ?: "The selected backup could not be read.") }
            }
        }
    }
    val exportDelegate = remember {
        BackupDocumentPickerDelegate(
            onFilePicked = {
                finishExport()
                currentExported.value()
            },
            onCancelled = {
                finishExport()
                currentExportCancelled.value()
            },
        )
    }
    return remember(importDelegate, exportDelegate) {
        KineticBackupFileActions(
            export = { contents ->
                scope.launch {
                    if (pendingExportUrl.value != null) return@launch
                    runCatching {
                        val fileUrl = NSURL.fileURLWithPath(NSTemporaryDirectory())
                            .URLByAppendingPathComponent(backupFileName())
                            ?: error("The backup file could not be created.")
                        pendingExportUrl.value = fileUrl
                        withContext(Dispatchers.IO) {
                            check((contents as NSString).writeToURL(fileUrl, true, NSUTF8StringEncoding, null))
                        }
                        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(fileUrl), asCopy = true)
                        picker.delegate = exportDelegate
                        UIApplication.sharedApplication.firstKeyWindow?.rootViewController?.presentViewController(
                            picker,
                            animated = true,
                            completion = null,
                        ) ?: error("The file picker is unavailable.")
                    }.onFailure { error ->
                        finishExport()
                        if (error is CancellationException) {
                            currentExportCancelled.value()
                            throw error
                        }
                        currentError.value(error.message ?: "The backup file could not be saved.")
                    }
                }
            },
            import = {
                val jsonType = UTType.typeWithFilenameExtension("json") ?: UTTypeContent
                val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(jsonType))
                picker.allowsMultipleSelection = false
                picker.delegate = importDelegate
                UIApplication.sharedApplication.firstKeyWindow?.rootViewController?.presentViewController(
                    picker,
                    animated = true,
                    completion = null,
                )
            },
        )
    }
}

private class BackupDocumentPickerDelegate(
    private val onFilePicked: (NSURL) -> Unit,
    private val onCancelled: () -> Unit = {},
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentAtURL: NSURL) {
        onFilePicked(didPickDocumentAtURL)
    }

    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onFilePicked)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        onCancelled()
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun readBackup(url: NSURL): String {
    url.startAccessingSecurityScopedResource()
    return try {
        val stream = NSInputStream.inputStreamWithURL(url) ?: error("The selected backup could not be opened.")
        val chunks = mutableListOf<ByteArray>()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var totalBytes = 0
        stream.open()
        try {
            while (true) {
                val bytesRead = buffer.usePinned { stream.read(it.addressOf(0).reinterpret(), buffer.size.toULong()) }
                if (bytesRead < 0) error(stream.streamError?.localizedDescription ?: "The selected backup could not be read.")
                if (bytesRead == 0L) break
                totalBytes += bytesRead.toInt()
                require(totalBytes <= MAX_BACKUP_BYTES) { "The selected backup is larger than 100 MB." }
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

private const val MAX_BACKUP_BYTES = 100 * 1024 * 1024
