package app.kinetic.workout.ui.platform

import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import app.kinetic.workout.data.planshare.MAX_PLAN_SHARE_BYTES
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberPlanFileActions(
    onPlanImported: (String) -> Unit,
    onExported: () -> Unit,
    onExportCancelled: () -> Unit,
    onError: (String) -> Unit,
): PlanFileActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentImported = rememberUpdatedState(onPlanImported)
    val currentExported = rememberUpdatedState(onExported)
    val currentExportCancelled = rememberUpdatedState(onExportCancelled)
    val currentError = rememberUpdatedState(onError)
    val pendingExport = remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val contents = pendingExport.value
        if (uri != null && contents != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                            stream.write(contents.encodeToByteArray())
                        } ?: error("The file could not be created.")
                    }
                }.onSuccess { currentExported.value() }
                    .onFailure { currentError.value(it.message ?: "The file could not be saved.") }
                pendingExport.value = null
            }
        } else if (uri != null) {
            // The activity was recreated while the picker was open, so the contents are gone;
            // remove the empty document instead of reporting a silent cancel.
            scope.launch {
                withContext(Dispatchers.IO) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                }
                currentError.value("The file was not saved. Export it again.")
            }
        } else {
            pendingExport.value = null
            currentExportCancelled.value()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readPlanBytes() }
                            ?: error("The selected file could not be opened.")
                        bytes.decodeToString()
                    }
                }.onSuccess(currentImported.value)
                    .onFailure { currentError.value(it.message ?: "The selected file could not be read.") }
            }
        }
    }
    return PlanFileActions(
        export = { contents, fileName ->
            pendingExport.value = contents
            exportLauncher.launch(fileName)
        },
        import = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
    )
}

private fun InputStream.readPlanBytes(): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var totalBytes = 0
    while (true) {
        val bytesRead = read(buffer)
        if (bytesRead < 0) break
        totalBytes += bytesRead
        require(totalBytes <= MAX_PLAN_SHARE_BYTES) { "The selected file is larger than 5 MB." }
        output.write(buffer, 0, bytesRead)
    }
    return output.toByteArray()
}
