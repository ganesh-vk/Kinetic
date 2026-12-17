package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import app.kinetic.workout.platform.ShareManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

data class PlanFileActions(
    /** Saves `contents` through the system picker, suggesting `fileName`. */
    val export: (contents: String, fileName: String) -> Unit,
    val import: () -> Unit,
)

@Composable
expect fun rememberPlanFileActions(
    onPlanImported: (String) -> Unit,
    onExported: () -> Unit,
    onExportCancelled: () -> Unit,
    onError: (String) -> Unit,
): PlanFileActions

@Composable
internal fun rememberJsonShare(onError: (String) -> Unit): (String, String) -> Unit {
    val scope = rememberCoroutineScope()
    val currentError = rememberUpdatedState(onError)
    val sharing = remember { Mutex() }
    return { contents, fileName ->
        scope.launch {
            if (!sharing.tryLock()) return@launch
            try {
                if (!ShareManager.shareFile(contents, fileName, "application/json")) {
                    currentError.value("Could not share the file. Try again.")
                }
            } finally {
                sharing.unlock()
            }
        }
    }
}

private const val MAX_FILE_NAME_LENGTH = 60

/** `"Push Day #1"` → `"push-day-1.json"`; [fallback] (without extension) when no letters or digits remain. */
fun jsonFileName(name: String, fallback: String): String {
    val slug = name.lowercase()
        .map { if (it.isLetterOrDigit()) it else '-' }
        .joinToString("")
        .split('-')
        .filter { it.isNotEmpty() }
        .joinToString("-")
        .take(MAX_FILE_NAME_LENGTH)
        .trimEnd('-')
    return "${slug.ifEmpty { fallback }}.json"
}
