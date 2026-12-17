package app.kinetic.workout.presentation.settings

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.display.displayHeightToCm
import app.kinetic.workout.application.WorkoutImportService
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.AppBackupUseCases
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.RestDurationSource
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.DayOfWeek
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.appdata.ClearAllAppDataUseCase
import app.kinetic.workout.notification.DEFAULT_WORKOUT_REMINDER_DAYS
import app.kinetic.workout.notification.DEFAULT_WORKOUT_REMINDER_TIME
import app.kinetic.workout.notification.UnsupportedWorkoutReminderScheduler
import app.kinetic.workout.notification.WorkoutReminderScheduleResult
import app.kinetic.workout.notification.WorkoutReminderScheduler
import app.kinetic.workout.notification.effectiveWorkoutReminderDays
import app.kinetic.workout.notification.normalizeWorkoutReminderTime
import app.kinetic.workout.presentation.BaseScreenModel
import app.kinetic.workout.timer.TimerServiceManager
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.domain.model.preferences.ThemePreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

private const val MAX_THEME_NAME_LENGTH = 80
private const val CENTIMETERS_PER_METER = 100.0
private const val BMI_DECIMAL_SCALE = 10.0
private const val MIN_HEIGHT_CM = 50.0
private const val MAX_HEIGHT_CM = 300.0

data class SettingsUiState(
    val user: User? = null,
    val theme: ThemePreferences = ThemePreferences(),
    val isSavingTheme: Boolean = false,
    val themeError: String? = null,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val heightUnit: HeightUnit = HeightUnit.CM,
    val estimatedBmi: Double? = null,
    val showExerciseNotes: Boolean = true,
    val advancedTrackingMode: AdvancedTrackingMode = AdvancedTrackingMode.NONE,
    val firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    val compactMode: Boolean = false,
    val defaultRestTimeSeconds: Int = 90,
    val autoStartStopwatch: Boolean = false,
    val restDurationSource: RestDurationSource = RestDurationSource.EXERCISE,
    val weeklyWorkoutGoal: Int = 3,
    val oneRepMaxFormula: OneRepMaxFormula = OneRepMaxFormula.EPLEY,
    val plateMathEnabled: Boolean = false,
    val defaultBarWeightKg: Double = 20.0,
    val warmupSetSuggestions: Boolean = true,
    val workoutRemindersEnabled: Boolean = false,
    val workoutRemindersSupported: Boolean = false,
    val workoutReminderTime: String = DEFAULT_WORKOUT_REMINDER_TIME,
    val workoutReminderDays: Set<DayOfWeek> = DEFAULT_WORKOUT_REMINDER_DAYS,
    val notificationPermissionRequest: Int = 0,
    val errorMessage: String? = null,
    val isLoading: Boolean = true,
    val hevyImportState: HevyImportUiState = HevyImportUiState.Idle,
    val isExporting: Boolean = false,
    val clearAllDataState: ClearAllDataUiState = ClearAllDataUiState.Idle,
    val backupState: BackupUiState = BackupUiState.Idle,
    val backupToSave: String? = null,
)

sealed interface HevyImportUiState {
    data object Idle : HevyImportUiState

    data object Preparing : HevyImportUiState

    data class Preview(
        val workoutCount: Int,
        val duplicateWorkoutCount: Int,
        val exerciseCount: Int,
        val setCount: Int,
        val customExerciseCount: Int,
        val skippedRowCount: Int,
        val warnings: List<String>,
    ) : HevyImportUiState

    data object Importing : HevyImportUiState

    data class Success(
        val importedWorkoutCount: Int,
        val duplicateWorkoutCount: Int,
        val customExerciseCount: Int,
        val skippedRowCount: Int,
        val warnings: List<String>,
    ) : HevyImportUiState

    data class Error(val message: String) : HevyImportUiState
}

sealed interface ClearAllDataUiState {
    data object Idle : ClearAllDataUiState

    data object Clearing : ClearAllDataUiState

    data object Success : ClearAllDataUiState

    data class Failure(val message: String) : ClearAllDataUiState
}

sealed interface BackupUiState {
    data object Idle : BackupUiState
    data object Exporting : BackupUiState
    data object Saving : BackupUiState
    data object ConfirmRestore : BackupUiState
    data object Restoring : BackupUiState
    data class Success(val message: String) : BackupUiState
    data class Failure(val message: String) : BackupUiState
}

private data class ReminderScheduleConfig(
    val enabled: Boolean,
    val time: String,
    val days: Set<DayOfWeek>,
)

@Suppress("LargeClass")
class SettingsScreenModel(
    private val userUseCases: UserUseCases,
    private val hevyImporter: WorkoutImportService,
    private val clearAllAppDataUseCase: ClearAllAppDataUseCase,
    private val appBackupUseCases: AppBackupUseCases? = null,
    private val timerServiceManager: TimerServiceManager,
    private val workoutReminderScheduler: WorkoutReminderScheduler = UnsupportedWorkoutReminderScheduler,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
    private val importDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val shareFile: suspend (String) -> Boolean = ::shareWorkoutHistory,
    private val bodyweightUseCases: BodyweightUseCases? = null,
    private val reminderDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BaseScreenModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()
    private var waitingForReminderPermission = false
    private var launchedNotificationPermissionRequest = 0
    private var latestBodyweightKg: Double? = null
    private var lastSyncedReminderConfig: ReminderScheduleConfig? = null
    private var reminderSyncJob: Job? = null
    private val dataOperations = SettingsDataOperations(
        scope = scope,
        state = _state,
        hevyImporter = hevyImporter,
        appDataUseCases = SettingsAppDataUseCases(clearAllAppDataUseCase, appBackupUseCases),
        timerServiceManager = timerServiceManager,
        workoutReminderScheduler = workoutReminderScheduler,
        importDispatcher = importDispatcher,
        shareFile = shareFile,
        reapplyRestoredUser = {
            lastSyncedReminderConfig = null
            (userUseCases.getUser() as? AppResult.Success)?.data?.let(::applyUser)
        },
    )

    init {
        loadUser()
        bodyweightUseCases?.let { useCases ->
            scope.launch {
                useCases.getHistory().collect { entries ->
                    latestBodyweightKg = entries.maxByOrNull { it.recordedAt }?.weightKg
                    updateEstimatedBmi()
                }
            }
        }
    }

    private fun loadUser() {
        scope.launch {
            userUseCases.observeUser().collect { user ->
                if (user != null) {
                    applyUser(user)
                } else {
                    _state.value = _state.value.copy(isLoading = false)
                }
            }
        }
    }

    private fun applyUser(user: User) {
        val currentState = _state.value
        val prefs = user.preferences
        val notificationPreferences = prefs.notifications
        val reminderDays = effectiveWorkoutReminderDays(notificationPreferences.workoutReminderDays)
        val reminderTime = normalizeWorkoutReminderTime(notificationPreferences.workoutReminderTime)
            ?: DEFAULT_WORKOUT_REMINDER_TIME
        val reminderConfig = ReminderScheduleConfig(
            enabled = notificationPreferences.workoutReminders,
            time = reminderTime,
            days = reminderDays,
        )
        val shouldSyncReminders = reminderConfig != lastSyncedReminderConfig
        _state.value = currentState.copy(
            user = user,
            theme = prefs.ui.theme,
            weightUnit = prefs.user.weightUnit,
            heightUnit = prefs.user.heightUnit,
            showExerciseNotes = prefs.ui.showExerciseNotes,
            advancedTrackingMode = prefs.ui.resolvedAdvancedTrackingMode(),
            firstDayOfWeek = prefs.user.firstDayOfWeek,
            compactMode = prefs.ui.compactMode,
            defaultRestTimeSeconds = prefs.timer.defaultRestTimeSeconds,
            autoStartStopwatch = prefs.timer.autoStartStopwatch,
            restDurationSource = prefs.timer.restDurationSource,
            weeklyWorkoutGoal = prefs.workout.expectedTrainingDaysPerWeek,
            oneRepMaxFormula = prefs.workout.oneRepMaxCalculation,
            plateMathEnabled = prefs.workout.plateMathEnabled,
            defaultBarWeightKg = prefs.workout.defaultBarWeightKg,
            warmupSetSuggestions = prefs.workout.warmupSetSuggestions,
            workoutRemindersEnabled = if (shouldSyncReminders) {
                notificationPreferences.workoutReminders
            } else {
                currentState.workoutRemindersEnabled
            },
            workoutRemindersSupported = workoutReminderScheduler.isSupported,
            workoutReminderTime = reminderTime,
            workoutReminderDays = reminderDays,
            isLoading = false,
        )
        updateEstimatedBmi()
        if (shouldSyncReminders) {
            lastSyncedReminderConfig = reminderConfig
            syncReminderSchedule(reminderConfig)
        }
    }

    private fun syncReminderSchedule(config: ReminderScheduleConfig) {
        if (!workoutReminderScheduler.isSupported) return
        reminderSyncJob?.cancel()
        reminderSyncJob = scope.launch {
            val (hasPermission, scheduleResult) = withContext(reminderDispatcher) {
                val permission = workoutReminderScheduler.hasNotificationPermission()
                val result = if (config.enabled && permission) {
                    workoutReminderScheduler.schedule(config.time, config.days)
                } else {
                    null
                }
                if (config.enabled && !permission) {
                    workoutReminderScheduler.cancel()
                }
                permission to result
            }
            val reminderIsScheduled =
                scheduleResult == null || scheduleResult == WorkoutReminderScheduleResult.Scheduled
            if (lastSyncedReminderConfig != config) return@launch
            val latest = _state.value
            _state.value = latest.copy(
                workoutRemindersEnabled = config.enabled && hasPermission && reminderIsScheduled,
                errorMessage = if (scheduleResult is WorkoutReminderScheduleResult.Failed) {
                    "The workout reminders could not be scheduled."
                } else {
                    latest.errorMessage
                },
            )
        }
    }

    private fun updateEstimatedBmi() {
        val heightMeters = _state.value.user?.height
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.div(CENTIMETERS_PER_METER)
        val weightKg = latestBodyweightKg?.takeIf { it.isFinite() && it > 0.0 }
        val bmi = if (heightMeters != null && weightKg != null) {
            (weightKg / (heightMeters * heightMeters)).let {
                kotlin.math.round(it * BMI_DECIMAL_SCALE) / BMI_DECIMAL_SCALE
            }
        } else {
            null
        }
        _state.value = _state.value.copy(estimatedBmi = bmi)
    }

    private fun app.kinetic.workout.domain.model.preferences.UiPreferences.resolvedAdvancedTrackingMode(): AdvancedTrackingMode = when {
        advancedTrackingMode != AdvancedTrackingMode.NONE -> advancedTrackingMode
        showRpe -> AdvancedTrackingMode.RPE
        showRir -> AdvancedTrackingMode.RIR
        else -> AdvancedTrackingMode.NONE
    }

    private fun persistPreferences(
        onPersistenceFailure: () -> Unit = {},
        update: (KineticPreferences) -> KineticPreferences,
    ) {
        val generation = writeCoordinator.currentGeneration()
        scope.launch {
            when (userUseCases.updatePreferences(update, generation)) {
                is AppResult.Success -> Unit
                is AppResult.Error -> {
                    onPersistenceFailure()
                    _state.value = _state.value.copy(errorMessage = "Failed to save setting. Please try again.")
                    restoreUserAfterPreferenceFailure()
                }
            }
        }
    }

    private fun restoreUserAfterPreferenceFailure() {
        _state.value = _state.value.copy(errorMessage = "Failed to save setting. Please try again.")
        scope.launch {
            when (val currentUser = userUseCases.getUser()) {
                is AppResult.Success -> applyUser(currentUser.data)
                is AppResult.Error -> Unit
            }
        }
    }

    fun saveProfile(displayName: String, birthDate: LocalDate?, onSaved: () -> Unit = {}) {
        saveProfileInternal(displayName, birthDate, heightCm = null, updateHeight = false, onSaved)
    }

    fun saveProfile(
        displayName: String,
        birthDate: LocalDate?,
        heightInput: String,
        heightUnit: HeightUnit,
        onSaved: () -> Unit = {},
    ) {
        val heightCm = heightInput.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()?.let {
            it.takeIf { value -> value.isFinite() }?.displayHeightToCm(heightUnit)
                ?.takeIf { value -> value in MIN_HEIGHT_CM..MAX_HEIGHT_CM }
        }
        if (heightInput.trim().isNotEmpty() && heightCm == null) {
            _state.value = _state.value.copy(errorMessage = "Enter a height between 50 and 300 cm.")
            return
        }
        saveProfileInternal(displayName, birthDate, heightCm, updateHeight = true, onSaved)
    }

    private fun saveProfileInternal(
        displayName: String,
        birthDate: LocalDate?,
        heightCm: Double?,
        updateHeight: Boolean,
        onSaved: () -> Unit,
    ) {
        val normalizedName = displayName.trim()
        if (normalizedName.isBlank()) {
            _state.value = _state.value.copy(errorMessage = "Name cannot be blank.")
            return
        }
        val generation = writeCoordinator.currentGeneration()
        scope.launch {
            val result = if (updateHeight) {
                userUseCases.saveUser.updateProfile(normalizedName, birthDate, heightCm, generation)
            } else {
                userUseCases.saveUser.updateProfile(normalizedName, birthDate, generation)
            }
            when (result) {
                is AppResult.Success -> {
                    _state.value = _state.value.copy(user = result.data, errorMessage = null)
                    updateEstimatedBmi()
                    onSaved()
                }
                is AppResult.Error -> {
                    val message = if (result.error == DomainError.UserError.InvalidName) {
                        "Name cannot be blank."
                    } else {
                        "Failed to save profile. Please try again."
                    }
                    _state.value = _state.value.copy(errorMessage = message)
                }
            }
        }
    }

    fun selectTheme(name: String, target: String = "selected") {
        persistPreferences { preferences ->
            val current = preferences.ui.theme
            require(name in ThemePresets.sources || name in current.customThemes)
            val theme = when (target) {
                "light" -> current.copy(lightTheme = name)
                "dark" -> current.copy(darkTheme = name)
                else -> current.copy(selectedTheme = name, followSystem = false)
            }
            preferences.copy(ui = preferences.ui.copy(theme = theme))
        }
    }

    fun followSystemTheme(enabled: Boolean) {
        persistPreferences { preferences ->
            preferences.copy(ui = preferences.ui.copy(theme = preferences.ui.theme.copy(followSystem = enabled)))
        }
    }

    fun saveCustomTheme(name: String, source: String, originalName: String?, onSaved: () -> Unit) {
        if (_state.value.isSavingTheme) return
        val normalizedName = name.trim()
        val parsed = PaletteTheme.parse(source)
        val nameExists = ThemePresets.sources.keys.any { it.equals(normalizedName, ignoreCase = true) } ||
            _state.value.theme.customThemes.keys.any {
                it.equals(normalizedName, ignoreCase = true) && it != originalName
            }
        val error = when {
            normalizedName.isBlank() || normalizedName.length > MAX_THEME_NAME_LENGTH -> "Use a name with 1–80 characters."
            nameExists -> "A theme with this name already exists."
            parsed.isFailure -> parsed.exceptionOrNull()?.message ?: "Invalid theme."
            else -> null
        }
        if (error != null) {
            _state.value = _state.value.copy(themeError = error)
            return
        }
        _state.value = _state.value.copy(isSavingTheme = true, themeError = null)
        val generation = writeCoordinator.currentGeneration()
        scope.launch {
            val result = userUseCases.updatePreferences({ preferences ->
                val current = preferences.ui.theme
                require(current.customThemes.keys.none {
                    it.equals(normalizedName, ignoreCase = true) && it != originalName
                })
                val custom = current.customThemes - listOfNotNull(originalName) +
                    (normalizedName to parsed.getOrThrow().export())
                val theme = current.copy(
                    selectedTheme = normalizedName,
                    followSystem = false,
                    lightTheme = if (current.lightTheme == originalName) normalizedName else current.lightTheme,
                    darkTheme = if (current.darkTheme == originalName) normalizedName else current.darkTheme,
                    customThemes = custom,
                )
                require(theme.isValid())
                preferences.copy(ui = preferences.ui.copy(theme = theme))
            }, generation)
            _state.value = _state.value.copy(isSavingTheme = false)
            when (result) {
                is AppResult.Success -> onSaved()
                is AppResult.Error -> _state.value = _state.value.copy(themeError = "Couldn’t save theme. Try again.")
            }
        }
    }

    fun clearThemeError() {
        _state.value = _state.value.copy(themeError = null)
    }

    fun deleteCustomTheme(name: String) {
        persistPreferences { preferences ->
            val current = preferences.ui.theme
            val defaults = ThemePreferences()
            val theme = current.copy(
                customThemes = current.customThemes - name,
                selectedTheme = if (current.selectedTheme == name) defaults.selectedTheme else current.selectedTheme,
                lightTheme = if (current.lightTheme == name) defaults.lightTheme else current.lightTheme,
                darkTheme = if (current.darkTheme == name) defaults.darkTheme else current.darkTheme,
            )
            preferences.copy(ui = preferences.ui.copy(theme = theme))
        }
    }

    fun updateWeightUnit(unit: WeightUnit) {
        _state.value = _state.value.copy(weightUnit = unit)
        persistPreferences { preferences ->
            preferences.copy(user = preferences.user.copy(weightUnit = unit))
        }
    }

    fun updateHeightUnit(unit: HeightUnit) {
        _state.value = _state.value.copy(heightUnit = unit)
        persistPreferences { preferences ->
            preferences.copy(user = preferences.user.copy(heightUnit = unit))
        }
    }

    fun updateShowExerciseNotes(show: Boolean) {
        _state.value = _state.value.copy(showExerciseNotes = show)
        persistPreferences { preferences ->
            preferences.copy(ui = preferences.ui.copy(showExerciseNotes = show))
        }
    }

    fun updateAdvancedTrackingMode(mode: AdvancedTrackingMode) {
        _state.value = _state.value.copy(advancedTrackingMode = mode)
        persistPreferences(
            update = { preferences ->
                preferences.copy(
                    ui = preferences.ui.copy(
                        advancedTrackingMode = mode,
                        showRpe = mode == AdvancedTrackingMode.RPE,
                        showRir = mode == AdvancedTrackingMode.RIR,
                    )
                )
            },
        )
    }

    fun updateAutoStartStopwatch(enabled: Boolean) {
        _state.value = _state.value.copy(autoStartStopwatch = enabled)
        persistPreferences { preferences ->
            preferences.copy(timer = preferences.timer.copy(autoStartStopwatch = enabled, autoStartRestTimer = false))
        }
    }

    fun updateRestDurationSource(source: RestDurationSource) {
        _state.value = _state.value.copy(restDurationSource = source)
        persistPreferences { preferences ->
            preferences.copy(timer = preferences.timer.copy(restDurationSource = source))
        }
    }

    fun updateFirstDayOfWeek(day: FirstDayOfWeek) {
        _state.value = _state.value.copy(firstDayOfWeek = day)
        persistPreferences { preferences ->
            preferences.copy(user = preferences.user.copy(firstDayOfWeek = day))
        }
    }

    fun updateCompactMode(compact: Boolean) {
        _state.value = _state.value.copy(compactMode = compact)
        persistPreferences { preferences ->
            preferences.copy(ui = preferences.ui.copy(compactMode = compact))
        }
    }

    fun updateDefaultRestTime(seconds: Int) {
        if (seconds < 0) return
        _state.value = _state.value.copy(defaultRestTimeSeconds = seconds)
        persistPreferences { preferences ->
            preferences.copy(timer = preferences.timer.copy(defaultRestTimeSeconds = seconds))
        }
    }

    fun updateWeeklyWorkoutGoal(goal: Int) {
        val safeGoal = goal.coerceIn(1, 7)
        _state.value = _state.value.copy(weeklyWorkoutGoal = safeGoal)
        persistPreferences { preferences ->
            preferences.copy(workout = preferences.workout.copy(expectedTrainingDaysPerWeek = safeGoal))
        }
    }

    fun updateOneRepMaxFormula(formula: OneRepMaxFormula) {
        _state.value = _state.value.copy(oneRepMaxFormula = formula)
        persistPreferences { preferences ->
            preferences.copy(workout = preferences.workout.copy(oneRepMaxCalculation = formula))
        }
    }

    fun updatePlateMathEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(plateMathEnabled = enabled)
        persistPreferences { preferences ->
            preferences.copy(workout = preferences.workout.copy(plateMathEnabled = enabled))
        }
    }

    fun updateDefaultBarWeightKg(barWeightKg: Double) {
        if (barWeightKg <= 0.0) return
        _state.value = _state.value.copy(defaultBarWeightKg = barWeightKg)
        persistPreferences { preferences ->
            preferences.copy(workout = preferences.workout.copy(defaultBarWeightKg = barWeightKg))
        }
    }

    fun updateWarmupSetSuggestions(enabled: Boolean) {
        _state.value = _state.value.copy(warmupSetSuggestions = enabled)
        persistPreferences { preferences ->
            preferences.copy(workout = preferences.workout.copy(warmupSetSuggestions = enabled))
        }
    }

    fun updateWorkoutRemindersEnabled(enabled: Boolean) {
        if (!enabled) {
            reminderSyncJob?.cancel()
            waitingForReminderPermission = false
            val wasEnabled = _state.value.workoutRemindersEnabled
            workoutReminderScheduler.cancel()
            lastSyncedReminderConfig = ReminderScheduleConfig(
                enabled = false,
                time = _state.value.workoutReminderTime,
                days = _state.value.workoutReminderDays,
            )
            _state.value = _state.value.copy(workoutRemindersEnabled = false, errorMessage = null)
            persistPreferences(
                update = { preferences ->
                    preferences.copy(notifications = preferences.notifications.copy(workoutReminders = false))
                },
                onPersistenceFailure = {
                    if (wasEnabled && workoutReminderScheduler.hasNotificationPermission()) {
                        workoutReminderScheduler.schedule(
                            _state.value.workoutReminderTime,
                            _state.value.workoutReminderDays,
                        )
                    }
                },
            )
            return
        }

        if (!workoutReminderScheduler.isSupported) {
            _state.value = _state.value.copy(errorMessage = "Workout reminders are not supported on this platform.")
            return
        }
        if (!workoutReminderScheduler.hasNotificationPermission()) {
            waitingForReminderPermission = true
            _state.value = _state.value.copy(
                notificationPermissionRequest = _state.value.notificationPermissionRequest + 1,
            )
            return
        }
        scheduleWorkoutReminders(requestPermissionOnFailure = true)
    }

    /** True once per request, so re-entering Settings does not prompt again. */
    internal fun consumeNotificationPermissionRequest(): Boolean {
        val request = _state.value.notificationPermissionRequest
        if (request <= launchedNotificationPermissionRequest) return false
        launchedNotificationPermissionRequest = request
        return true
    }

    fun onWorkoutReminderPermissionResult(granted: Boolean) {
        if (!waitingForReminderPermission) return
        waitingForReminderPermission = false
        if (!granted) {
            _state.value = _state.value.copy(
                workoutRemindersEnabled = false,
                errorMessage = "Notifications permission is required for workout reminders.",
            )
            return
        }
        scheduleWorkoutReminders(requestPermissionOnFailure = false)
    }

    fun updateWorkoutReminderTime(time: String) {
        val normalizedTime = normalizeWorkoutReminderTime(time)
        if (normalizedTime == null) {
            _state.value = _state.value.copy(errorMessage = "Use a valid 24-hour time, such as 09:00.")
            return
        }
        val previousTime = _state.value.workoutReminderTime
        if (_state.value.workoutRemindersEnabled) {
            reminderSyncJob?.cancel()
            when (workoutReminderScheduler.schedule(normalizedTime, _state.value.workoutReminderDays)) {
                WorkoutReminderScheduleResult.Scheduled -> {
                    lastSyncedReminderConfig = ReminderScheduleConfig(
                        enabled = true,
                        time = normalizedTime,
                        days = _state.value.workoutReminderDays,
                    )
                    _state.value = _state.value.copy(workoutReminderTime = normalizedTime, errorMessage = null)
                    persistPreferencesWithReminderFailureRecovery(previousTime) { preferences ->
                        preferences.copy(notifications = preferences.notifications.copy(workoutReminderTime = normalizedTime))
                    }
                }
                WorkoutReminderScheduleResult.PermissionRequired -> reminderPermissionLost()
                WorkoutReminderScheduleResult.InvalidSchedule -> {
                    _state.value = _state.value.copy(errorMessage = "Select at least one reminder day.")
                }
                is WorkoutReminderScheduleResult.Failed -> {
                    workoutReminderScheduler.schedule(previousTime, _state.value.workoutReminderDays)
                    _state.value = _state.value.copy(errorMessage = "The workout reminders could not be scheduled.")
                }
            }
        } else {
            _state.value = _state.value.copy(workoutReminderTime = normalizedTime, errorMessage = null)
            persistPreferences { preferences ->
                preferences.copy(notifications = preferences.notifications.copy(workoutReminderTime = normalizedTime))
            }
        }
    }

    fun updateWorkoutReminderDays(days: Set<DayOfWeek>) {
        if (days.isEmpty()) {
            _state.value = _state.value.copy(errorMessage = "Select at least one reminder day.")
            return
        }
        val previousDays = _state.value.workoutReminderDays
        if (_state.value.workoutRemindersEnabled) {
            reminderSyncJob?.cancel()
            when (workoutReminderScheduler.schedule(_state.value.workoutReminderTime, days)) {
                WorkoutReminderScheduleResult.Scheduled -> {
                    lastSyncedReminderConfig = ReminderScheduleConfig(
                        enabled = true,
                        time = _state.value.workoutReminderTime,
                        days = days,
                    )
                    _state.value = _state.value.copy(workoutReminderDays = days, errorMessage = null)
                    persistPreferencesWithReminderFailureRecovery(previousDays) { preferences ->
                        preferences.copy(notifications = preferences.notifications.copy(workoutReminderDays = days))
                    }
                }
                WorkoutReminderScheduleResult.PermissionRequired -> reminderPermissionLost()
                WorkoutReminderScheduleResult.InvalidSchedule -> {
                    _state.value = _state.value.copy(errorMessage = "Select at least one reminder day.")
                }
                is WorkoutReminderScheduleResult.Failed -> {
                    workoutReminderScheduler.schedule(_state.value.workoutReminderTime, previousDays)
                    _state.value = _state.value.copy(errorMessage = "The workout reminders could not be scheduled.")
                }
            }
        } else {
            _state.value = _state.value.copy(workoutReminderDays = days, errorMessage = null)
            persistPreferences { preferences ->
                preferences.copy(notifications = preferences.notifications.copy(workoutReminderDays = days))
            }
        }
    }

    private fun scheduleWorkoutReminders(requestPermissionOnFailure: Boolean) {
        reminderSyncJob?.cancel()
        val currentState = _state.value
        val days = effectiveWorkoutReminderDays(currentState.workoutReminderDays)
        when (workoutReminderScheduler.schedule(currentState.workoutReminderTime, days)) {
            WorkoutReminderScheduleResult.Scheduled -> {
                lastSyncedReminderConfig = ReminderScheduleConfig(
                    enabled = true,
                    time = currentState.workoutReminderTime,
                    days = days,
                )
                _state.value = currentState.copy(
                    workoutRemindersEnabled = true,
                    workoutReminderDays = days,
                    errorMessage = null,
                )
                persistPreferences(
                    update = { preferences ->
                        preferences.copy(
                            notifications = preferences.notifications.copy(
                                workoutReminders = true,
                                workoutReminderTime = currentState.workoutReminderTime,
                                workoutReminderDays = days,
                            ),
                        )
                    },
                    onPersistenceFailure = workoutReminderScheduler::cancel,
                )
            }
            WorkoutReminderScheduleResult.PermissionRequired -> {
                _state.value = currentState.copy(workoutRemindersEnabled = false)
                if (requestPermissionOnFailure) {
                    waitingForReminderPermission = true
                    _state.value = _state.value.copy(
                        notificationPermissionRequest = currentState.notificationPermissionRequest + 1,
                    )
                } else {
                    _state.value = _state.value.copy(
                        errorMessage = "Notifications permission is required for workout reminders.",
                    )
                }
            }
            WorkoutReminderScheduleResult.InvalidSchedule -> {
                _state.value = currentState.copy(errorMessage = "Select at least one reminder day.")
            }
            is WorkoutReminderScheduleResult.Failed -> {
                _state.value = currentState.copy(errorMessage = "The workout reminders could not be scheduled.")
            }
        }
    }

    private fun persistPreferencesWithReminderFailureRecovery(
        previousValue: String,
        update: (KineticPreferences) -> KineticPreferences,
    ) {
        persistPreferences(
            update = update,
            onPersistenceFailure = {
                workoutReminderScheduler.schedule(
                    time = previousValue,
                    days = _state.value.workoutReminderDays,
                )
            },
        )
    }

    private fun persistPreferencesWithReminderFailureRecovery(
        previousValue: Set<DayOfWeek>,
        update: (KineticPreferences) -> KineticPreferences,
    ) {
        persistPreferences(
            update = update,
            onPersistenceFailure = {
                workoutReminderScheduler.schedule(_state.value.workoutReminderTime, previousValue)
            },
        )
    }

    private fun reminderPermissionLost() {
        workoutReminderScheduler.cancel()
        _state.value = _state.value.copy(
            workoutRemindersEnabled = false,
            errorMessage = "Notifications permission is required for workout reminders.",
        )
    }

    fun exportWorkoutHistory() {
        dataOperations.exportWorkoutHistory()
    }

    fun exportKineticBackup() = dataOperations.exportKineticBackup()

    fun prepareKineticRestore(contents: String) = dataOperations.prepareKineticRestore(contents)

    fun confirmKineticRestore() = dataOperations.confirmKineticRestore()

    fun dismissBackupStatus() = dataOperations.dismissBackupStatus()

    fun backupSaveStarted() = dataOperations.backupSaveStarted()

    fun reportBackupSaved() = dataOperations.reportBackupSaved()

    fun reportBackupSaveCancelled() = dataOperations.reportBackupSaveCancelled()

    fun reportBackupFileError(message: String) = dataOperations.reportBackupFileError(message)

    fun clearAllData() {
        dataOperations.clearAllData()
    }

    fun dismissClearAllDataStatus() {
        dataOperations.dismissClearAllDataStatus()
    }

    fun prepareHevyImport(csv: String) {
        dataOperations.prepareHevyImport(csv)
    }

    fun confirmHevyImport() {
        dataOperations.confirmHevyImport()
    }

    fun cancelHevyImport() {
        dataOperations.cancelHevyImport()
    }

    fun reportHevyFileError(message: String) {
        dataOperations.reportHevyFileError(message)
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }
}
