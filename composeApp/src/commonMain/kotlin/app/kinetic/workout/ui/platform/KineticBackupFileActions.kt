package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/** `kinetic-backup-2026-11-20.json`, so successive backups don't overwrite each other. */
fun backupFileName(
    today: LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault()),
): String = "kinetic-backup-$today.json"

data class KineticBackupFileActions(
    val export: (String) -> Unit,
    val import: () -> Unit,
)

@Composable
expect fun rememberKineticBackupFileActions(
    onBackupImported: (String) -> Unit,
    onExported: () -> Unit,
    onExportCancelled: () -> Unit,
    onError: (String) -> Unit,
): KineticBackupFileActions
