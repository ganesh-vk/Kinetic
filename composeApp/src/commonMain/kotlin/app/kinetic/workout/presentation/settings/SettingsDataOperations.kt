package app.kinetic.workout.presentation.settings

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.application.WorkoutImportService
import app.kinetic.workout.application.PreparedHevyImport
import app.kinetic.workout.domain.usecase.appdata.ClearAllAppDataUseCase
import app.kinetic.workout.domain.usecase.AppBackupUseCases
import app.kinetic.workout.notification.WorkoutReminderScheduler
import app.kinetic.workout.platform.ShareManager
import app.kinetic.workout.timer.TimerServiceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val EXPORT_FILE_NAME = "kinetic-workout-history.csv"
private const val EXPORT_MIME_TYPE = "text/csv"
private const val EXPORT_FAILURE_MESSAGE = "Could not prepare the workout history export. Please try again."
private const val SHARE_FAILURE_MESSAGE = "Could not open the share sheet. Check that a share app is available and try again."

internal suspend fun shareWorkoutHistory(contents: String): Boolean =
    ShareManager.shareFile(contents, EXPORT_FILE_NAME, EXPORT_MIME_TYPE)

internal data class SettingsAppDataUseCases(
    val clear: ClearAllAppDataUseCase,
    val backup: AppBackupUseCases?,
)

internal class SettingsDataOperations(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SettingsUiState>,
    private val hevyImporter: WorkoutImportService,
    private val appDataUseCases: SettingsAppDataUseCases,
    private val timerServiceManager: TimerServiceManager,
    private val workoutReminderScheduler: WorkoutReminderScheduler,
    private val importDispatcher: CoroutineDispatcher,
    private val shareFile: suspend (String) -> Boolean = ::shareWorkoutHistory,
    private val reapplyRestoredUser: suspend () -> Unit = {},
) {
    private var preparedHevyImport: PreparedHevyImport? = null
    private var prepareHevyImportJob: Job? = null
    private var importHevyJob: Job? = null
    private var pendingBackupRestore: String? = null
    private val dataOperationMutex = Mutex()

    fun exportWorkoutHistory() {
        val currentState = state.value
        if (
            currentState.isExporting ||
            currentState.hevyImportState != HevyImportUiState.Idle ||
            currentState.backupState != BackupUiState.Idle ||
            currentState.clearAllDataState is ClearAllDataUiState.Clearing
        ) {
            return
        }
        state.value = currentState.copy(isExporting = true, errorMessage = null)
        scope.launch {
            try {
                val shareStarted = dataOperationMutex.withLock {
                    val csv = withContext(importDispatcher) { hevyImporter.exportCompletedWorkouts() }
                    shareFile(csv)
                }
                currentCoroutineContext().ensureActive()
                state.value = state.value.copy(
                    isExporting = false,
                    errorMessage = if (shareStarted) null else SHARE_FAILURE_MESSAGE,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (ignoredError: Exception) {
                state.value = state.value.copy(
                    isExporting = false,
                    errorMessage = ignoredError.message ?: EXPORT_FAILURE_MESSAGE,
                )
            }
        }
    }

    fun clearAllData() {
        if (
            state.value.clearAllDataState is ClearAllDataUiState.Clearing ||
            state.value.isExporting
            || state.value.backupState != BackupUiState.Idle
        ) return
        cancelHevyImport()
        state.value = state.value.copy(
            clearAllDataState = ClearAllDataUiState.Clearing,
            errorMessage = null,
        )
        scope.launch {
            try {
                when (dataOperationMutex.withLock { appDataUseCases.clear() }) {
                    is AppResult.Success -> {
                        runCatching { timerServiceManager.stopTimer() }
                        workoutReminderScheduler.cancel()
                        state.value = state.value.copy(
                            hevyImportState = HevyImportUiState.Idle,
                            clearAllDataState = ClearAllDataUiState.Success,
                        )
                    }
                    is AppResult.Error -> {
                        state.value = state.value.copy(
                            clearAllDataState = ClearAllDataUiState.Failure(
                                "Failed to clear app data. Please try again.",
                            ),
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state.value = state.value.copy(
                    clearAllDataState = ClearAllDataUiState.Failure(
                        "Failed to clear app data. Please try again.",
                    ),
                )
            }
        }
    }

    fun dismissClearAllDataStatus() {
        if (state.value.clearAllDataState !is ClearAllDataUiState.Clearing) {
            state.value = state.value.copy(clearAllDataState = ClearAllDataUiState.Idle)
        }
    }

    fun prepareHevyImport(csv: String) {
        if (importHevyJob?.isActive == true || state.value.isExporting || state.value.backupState != BackupUiState.Idle) return
        prepareHevyImportJob?.cancel()
        preparedHevyImport = null
        state.value = state.value.copy(hevyImportState = HevyImportUiState.Preparing)
        prepareHevyImportJob = scope.launch {
            try {
                val prepared = withContext(importDispatcher) { hevyImporter.prepare(csv) }
                preparedHevyImport = prepared
                state.value = state.value.copy(
                    hevyImportState = HevyImportUiState.Preview(
                        workoutCount = prepared.workoutCount,
                        duplicateWorkoutCount = prepared.duplicateWorkoutCount,
                        exerciseCount = prepared.exerciseCount,
                        setCount = prepared.setCount,
                        customExerciseCount = prepared.customExerciseCount,
                        skippedRowCount = prepared.skippedRowCount,
                        warnings = prepared.warnings,
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (ignoredError: Exception) {
                state.value = state.value.copy(
                    hevyImportState = HevyImportUiState.Error(
                        ignoredError.message ?: "The selected file could not be read.",
                    ),
                )
            }
        }
    }

    fun confirmHevyImport() {
        if (state.value.hevyImportState !is HevyImportUiState.Preview || importHevyJob?.isActive == true) return
        val prepared = preparedHevyImport ?: return
        preparedHevyImport = null
        state.value = state.value.copy(hevyImportState = HevyImportUiState.Importing)
        importHevyJob = scope.launch {
            try {
                val result = dataOperationMutex.withLock { hevyImporter.import(prepared) }
                currentCoroutineContext().ensureActive()
                when (result) {
                    is AppResult.Success -> {
                        state.value = state.value.copy(
                            hevyImportState = HevyImportUiState.Success(
                                importedWorkoutCount = result.data.importedWorkoutCount,
                                duplicateWorkoutCount = result.data.duplicateWorkoutCount,
                                customExerciseCount = result.data.customExerciseCount,
                                skippedRowCount = result.data.skippedRowCount,
                                warnings = result.data.warnings,
                            ),
                        )
                    }
                    is AppResult.Error -> {
                        state.value = state.value.copy(
                            hevyImportState = HevyImportUiState.Error("The Hevy workouts could not be imported."),
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state.value = state.value.copy(
                    hevyImportState = HevyImportUiState.Error("The Hevy workouts could not be imported."),
                )
            }
        }
    }

    fun cancelHevyImport() {
        prepareHevyImportJob?.cancel()
        importHevyJob?.cancel()
        preparedHevyImport = null
        state.value = state.value.copy(hevyImportState = HevyImportUiState.Idle)
    }

    fun reportHevyFileError(message: String) {
        prepareHevyImportJob?.cancel()
        preparedHevyImport = null
        state.value = state.value.copy(hevyImportState = HevyImportUiState.Error(message))
    }

    fun exportKineticBackup() {
        if (state.value.isExporting || state.value.hevyImportState != HevyImportUiState.Idle ||
            state.value.clearAllDataState is ClearAllDataUiState.Clearing || state.value.backupState != BackupUiState.Idle
        ) return
        state.value = state.value.copy(backupState = BackupUiState.Exporting)
        scope.launch {
            val result = try {
                dataOperationMutex.withLock {
                    appDataUseCases.backup?.export?.invoke() ?: AppResult.Error(DomainError.DataError.BackupFailed)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                AppResult.Error(DomainError.DataError.BackupFailed)
            }
            when (result) {
                is AppResult.Success -> state.value = state.value.copy(
                    backupState = BackupUiState.Saving,
                    backupToSave = result.data,
                )
                is AppResult.Error -> state.value = state.value.copy(
                    backupState = BackupUiState.Failure("The Kinetic backup could not be prepared."),
                )
            }
        }
    }

    fun prepareKineticRestore(contents: String) {
        if (state.value.isExporting || state.value.hevyImportState != HevyImportUiState.Idle ||
            state.value.clearAllDataState is ClearAllDataUiState.Clearing || state.value.backupState != BackupUiState.Idle
        ) return
        pendingBackupRestore = contents
        state.value = state.value.copy(backupState = BackupUiState.ConfirmRestore)
    }

    fun confirmKineticRestore() {
        if (state.value.backupState != BackupUiState.ConfirmRestore) return
        val contents = pendingBackupRestore ?: return
        pendingBackupRestore = null
        state.value = state.value.copy(backupState = BackupUiState.Restoring)
        scope.launch {
            val result = try {
                dataOperationMutex.withLock {
                    appDataUseCases.backup?.restore?.invoke(contents) ?: AppResult.Error(DomainError.DataError.RestoreFailed)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                AppResult.Error(DomainError.DataError.RestoreFailed)
            }
            when (result) {
                is AppResult.Success -> {
                    runCatching { timerServiceManager.stopTimer() }
                    workoutReminderScheduler.cancel()
                    // The restored user may already have been applied (and its reminders scheduled)
                    // before this cancel, so reapply it to reschedule the restored reminders.
                    reapplyRestoredUser()
                    state.value = state.value.copy(
                        backupState = BackupUiState.Success("Kinetic backup restored."),
                    )
                }
                is AppResult.Error -> state.value = state.value.copy(
                    backupState = BackupUiState.Failure(result.error.backupRestoreMessage()),
                )
            }
        }
    }

    fun dismissBackupStatus() {
        if (state.value.backupState != BackupUiState.Restoring) {
            pendingBackupRestore = null
            state.value = state.value.copy(backupState = BackupUiState.Idle)
        }
    }

    fun backupSaveStarted() {
        state.value = state.value.copy(backupState = BackupUiState.Saving, backupToSave = null)
    }

    fun reportBackupSaved() {
        state.value = state.value.copy(backupState = BackupUiState.Success("Kinetic backup saved. Photo files are not included; keep separate copies."))
    }

    fun reportBackupSaveCancelled() {
        state.value = state.value.copy(backupToSave = null, backupState = BackupUiState.Idle)
    }

    fun reportBackupFileError(message: String) {
        pendingBackupRestore = null
        state.value = state.value.copy(
            backupToSave = null,
            backupState = BackupUiState.Failure(message),
        )
    }
}

private fun DomainError.backupRestoreMessage(): String = when (this) {
    DomainError.DataError.UnsupportedBackup -> "This backup version is not supported by this version of Kinetic."
    DomainError.DataError.InvalidBackup -> "The selected file is not a valid Kinetic backup. Your current data was not changed."
    else -> "The backup could not be restored. Your current data was not changed."
}
