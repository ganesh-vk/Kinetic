package app.kinetic.workout.ui.platform

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberCsvFilePicker(
    onFileSelected: (String) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnFileSelected = rememberUpdatedState(onFileSelected)
    val currentOnError = rememberUpdatedState(onError)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readCsvBytes() }
                            ?: error("The selected file could not be opened.")
                        bytes.decodeToString()
                    }
                }.onSuccess(currentOnFileSelected.value)
                    .onFailure { currentOnError.value(it.message ?: "The selected file could not be read.") }
            }
        }
    }
    return {
        launcher.launch(
            arrayOf(
                "text/csv",
                "text/comma-separated-values",
                "text/plain",
                "application/csv",
                "application/vnd.ms-excel",
                "application/octet-stream",
            ),
        )
    }
}

private fun InputStream.readCsvBytes(): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var totalBytes = 0
    while (true) {
        val bytesRead = read(buffer)
        if (bytesRead < 0) break
        totalBytes += bytesRead
        require(totalBytes <= MAX_CSV_BYTES) { "The selected CSV is larger than 25 MB." }
        output.write(buffer, 0, bytesRead)
    }
    return output.toByteArray()
}

private const val MAX_CSV_BYTES = 25 * 1024 * 1024
