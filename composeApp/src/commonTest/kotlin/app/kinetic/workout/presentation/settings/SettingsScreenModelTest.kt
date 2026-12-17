package app.kinetic.workout.presentation.settings

import app.kinetic.workout.core.theme.GhosttyThemes
import app.kinetic.workout.core.theme.GhosttyTheme
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.data.importer.HevyCsvParser
import app.kinetic.workout.data.importer.HevyImporter
import app.kinetic.workout.domain.repository.AppDataRepository
import app.kinetic.workout.domain.repository.BodyweightEntryRepository
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.RestDurationSource
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.DayOfWeek
import app.kinetic.workout.domain.model.preferences.NotificationPreferences
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.ThemePreferences
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.UiPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.AppBackupUseCases
import app.kinetic.workout.domain.usecase.appdata.ClearAllAppDataUseCase
import app.kinetic.workout.domain.usecase.appdata.ExportAppBackupUseCase
import app.kinetic.workout.domain.usecase.appdata.RestoreAppBackupUseCase
import app.kinetic.workout.domain.usecase.bodyweight.DeleteBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.GetBodyweightHistoryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.LogBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import kotlinx.datetime.Instant
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import app.kinetic.workout.timer.TimerServiceManager
import app.kinetic.workout.notification.WorkoutReminderScheduleResult
import app.kinetic.workout.notification.WorkoutReminderScheduler
import app.kinetic.workout.notification.DEFAULT_WORKOUT_REMINDER_TIME
import app.kinetic.workout.notification.parseWorkoutReminderSchedule
import app.kinetic.workout.ui.theme.ThemeStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsScreenModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeUserRepository: FakeUserRepository

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeUserRepository = FakeUserRepository()
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads user preferences on init`() = runTest {
        val user = User(
            id = "test-user",
            username = "testuser",
            displayName = "Test User",
            firstName = "Test",
            lastName = "User",
            bio = null,
            profilePhotoUrl = null,
            birthDate = null,
            gender = null,
            experienceLevel = ExperienceLevel.INTERMEDIATE,
            bodyWeight = null,
            height = null,
            preferences = KineticPreferences(
                ui = UiPreferences(theme = ThemePreferences(selectedTheme = "Tokyo Night")),
                user = UserPreferences(weightUnit = WeightUnit.LBS),
                workout = WorkoutPreferences(
                    plateMathEnabled = true,
                    defaultBarWeightKg = 15.0,
                    oneRepMaxCalculation = OneRepMaxFormula.LANDER,
                ),
            ),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        fakeUserRepository.setUser(user)

        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals("Tokyo Night", state.theme.selectedTheme)
        assertEquals(WeightUnit.LBS, state.weightUnit)
        assertEquals(true, state.plateMathEnabled)
        assertEquals(15.0, state.defaultBarWeightKg)
        assertEquals(OneRepMaxFormula.LANDER, state.oneRepMaxFormula)
    }

    @Test
    fun `failed theme update rolls settings state back`() = runTest {
        fakeUserRepository.setUser(
            User(
                id = "test-user",
                username = "testuser",
                displayName = "Test User",
                firstName = null,
                lastName = null,
                bio = null,
                profilePhotoUrl = null,
                birthDate = null,
                gender = null,
                experienceLevel = ExperienceLevel.BEGINNER,
                bodyWeight = null,
                height = null,
                preferences = KineticPreferences(),
                createdAt = Clock.System.now(),
                updatedAt = Clock.System.now(),
                version = 1,
            ),
        )
        fakeUserRepository.failPreferenceUpdates = true
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()
        screenModel.selectTheme("Tokyo Night")
        advanceUntilIdle()

        assertEquals("Catppuccin Frappe", screenModel.state.value.theme.selectedTheme)
        assertEquals("Catppuccin Frappe", fakeUserRepository.currentUser?.preferences?.ui?.theme?.selectedTheme)
        assertEquals("Failed to save setting. Please try again.", screenModel.state.value.errorMessage)
    }

    @Test
    fun `profile height persists in cm and BMI uses the latest bodyweight`() = runTest {
        fakeUserRepository.setUser(testUser())
        val bodyweightRepository = FakeBodyweightEntryRepository(
            listOf(
                BodyweightEntry("older", Instant.fromEpochMilliseconds(1_000), 75.0),
                BodyweightEntry("latest", Instant.fromEpochMilliseconds(2_000), 80.0),
            ),
        )
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            bodyweightUseCases = createBodyweightUseCases(bodyweightRepository),
        )

        advanceUntilIdle()
        screenModel.updateHeightUnit(HeightUnit.IN)
        advanceUntilIdle()
        screenModel.saveProfile("Test User", null, "70.8661", HeightUnit.IN)
        advanceUntilIdle()

        assertEquals(180.0, fakeUserRepository.currentUser?.height ?: 0.0, 0.001)
        assertEquals(1, fakeUserRepository.profileUpdateCalls)
        assertEquals(24.7, screenModel.state.value.estimatedBmi ?: 0.0, 0.001)
        assertEquals(HeightUnit.IN, screenModel.state.value.heightUnit)
        assertEquals(HeightUnit.IN, fakeUserRepository.currentUser?.preferences?.user?.heightUnit)
    }

    @Test
    fun `invalid profile height is rejected without persistence`() = runTest {
        fakeUserRepository.setUser(testUser())
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()
        screenModel.saveProfile("Test User", null, "12", HeightUnit.CM)
        advanceUntilIdle()

        assertEquals(null, fakeUserRepository.currentUser?.height)
        assertEquals("Enter a height between 50 and 300 cm.", screenModel.state.value.errorMessage)
    }

    @Test
    fun `profile save trims name and persists name and date together`() = runTest {
        val user = User(
            id = "test-user",
            username = "testuser",
            displayName = "Old Name",
            firstName = null,
            lastName = null,
            bio = null,
            profilePhotoUrl = null,
            birthDate = LocalDate(1990, 1, 1),
            gender = null,
            experienceLevel = ExperienceLevel.BEGINNER,
            bodyWeight = null,
            height = null,
            preferences = KineticPreferences(),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        fakeUserRepository.setUser(user)
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()
        screenModel.saveProfile("  New Name  ", LocalDate(1992, 4, 12))
        advanceUntilIdle()

        val saved = fakeUserRepository.currentUser
        assertEquals(1, fakeUserRepository.profileUpdateCalls)
        assertEquals("New Name", saved?.displayName)
        assertEquals(LocalDate(1992, 4, 12), saved?.birthDate)
        assertEquals(KineticPreferences(), saved?.preferences)
    }

    @Test
    fun `simultaneous settings and theme preference updates retain both fields`() = runTest {
        val user = User(
            id = "test-user",
            username = "testuser",
            displayName = "Test User",
            firstName = null,
            lastName = null,
            bio = null,
            profilePhotoUrl = null,
            birthDate = null,
            gender = null,
            experienceLevel = ExperienceLevel.BEGINNER,
            bodyWeight = null,
            height = null,
            preferences = KineticPreferences(),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        fakeUserRepository.setUser(user)
        val themeStateHolder = ThemeStateHolder(userUseCases = createUserUseCases())
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()
        screenModel.updateWeightUnit(WeightUnit.LBS)
        screenModel.selectTheme("Tokyo Night")
        screenModel.updateFirstDayOfWeek(FirstDayOfWeek.SUNDAY)
        advanceUntilIdle()

        val savedPreferences = fakeUserRepository.currentUser?.preferences
        assertEquals(WeightUnit.LBS, savedPreferences?.user?.weightUnit)
        assertEquals(FirstDayOfWeek.SUNDAY, savedPreferences?.user?.firstDayOfWeek)
        assertEquals("Tokyo Night", savedPreferences?.ui?.theme?.selectedTheme)
        assertEquals("Tokyo Night", themeStateHolder.themePreferences.value.selectedTheme)
    }

    @Test
    fun `blank profile name exposes a failure without persisting`() = runTest {
        val user = User(
            id = "test-user",
            username = "testuser",
            displayName = "Test User",
            firstName = null,
            lastName = null,
            bio = null,
            profilePhotoUrl = null,
            birthDate = null,
            gender = null,
            experienceLevel = ExperienceLevel.BEGINNER,
            bodyWeight = null,
            height = null,
            preferences = KineticPreferences(),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        fakeUserRepository.setUser(user)
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()
        screenModel.saveProfile("   ", LocalDate(1992, 4, 12))

        assertEquals("Name cannot be blank.", screenModel.state.value.errorMessage)
        assertEquals(0, fakeUserRepository.profileUpdateCalls)
    }

    @Test
    fun `follow system persists to repository`() = runTest {
        val user = User(
            id = "test-user",
            username = "testuser",
            displayName = "Test User",
            firstName = null,
            lastName = null,
            bio = null,
            profilePhotoUrl = null,
            birthDate = null,
            gender = null,
            experienceLevel = ExperienceLevel.BEGINNER,
            bodyWeight = null,
            height = null,
            preferences = KineticPreferences(),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        fakeUserRepository.setUser(user)

        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()

        screenModel.followSystemTheme(true)
        advanceUntilIdle()

        assertEquals(true, screenModel.state.value.theme.followSystem)
        assertEquals(true, fakeUserRepository.lastUpdatedPreferences?.ui?.theme?.followSystem)
    }

    @Test
    fun `calculator preferences persist to repository`() = runTest {
        val user = User(
            id = "test-user",
            username = "testuser",
            displayName = "Test User",
            firstName = null,
            lastName = null,
            bio = null,
            profilePhotoUrl = null,
            birthDate = null,
            gender = null,
            experienceLevel = ExperienceLevel.BEGINNER,
            bodyWeight = null,
            height = null,
            preferences = KineticPreferences(),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        fakeUserRepository.setUser(user)

        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()

        screenModel.updatePlateMathEnabled(true)
        advanceUntilIdle()
        screenModel.updateDefaultBarWeightKg(15.0)
        advanceUntilIdle()
        screenModel.updateOneRepMaxFormula(OneRepMaxFormula.BRZYCKI)
        advanceUntilIdle()
        screenModel.updateWarmupSetSuggestions(false)
        advanceUntilIdle()

        assertEquals(true, screenModel.state.value.plateMathEnabled)
        assertEquals(15.0, screenModel.state.value.defaultBarWeightKg)
        assertEquals(OneRepMaxFormula.BRZYCKI, screenModel.state.value.oneRepMaxFormula)
        assertEquals(false, screenModel.state.value.warmupSetSuggestions)
        assertEquals(true, fakeUserRepository.lastUpdatedPreferences?.workout?.plateMathEnabled)
        assertEquals(15.0, fakeUserRepository.lastUpdatedPreferences?.workout?.defaultBarWeightKg)
        assertEquals(OneRepMaxFormula.BRZYCKI, fakeUserRepository.lastUpdatedPreferences?.workout?.oneRepMaxCalculation)
        assertEquals(false, fakeUserRepository.lastUpdatedPreferences?.workout?.warmupSetSuggestions)
    }

    @Test
    fun `rest timer settings persist`() = runTest {
        fakeUserRepository.setUser(testUser())
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
        )

        advanceUntilIdle()
        screenModel.updateDefaultRestTime(120)
        advanceUntilIdle()

        assertEquals(120, screenModel.state.value.defaultRestTimeSeconds)
        assertEquals(120, fakeUserRepository.currentUser?.preferences?.timer?.defaultRestTimeSeconds)
        screenModel.updateAutoStartStopwatch(true)
        advanceUntilIdle()
        assertEquals(true, screenModel.state.value.autoStartStopwatch)
        assertEquals(false, fakeUserRepository.currentUser?.preferences?.timer?.autoStartRestTimer)
        assertEquals(true, fakeUserRepository.currentUser?.preferences?.timer?.autoStartStopwatch)
        screenModel.updateAutoStartStopwatch(false)
        screenModel.updateDefaultRestTime(0)
        advanceUntilIdle()
        assertEquals(false, screenModel.state.value.autoStartStopwatch)
        assertEquals(false, fakeUserRepository.currentUser?.preferences?.timer?.autoStartStopwatch)
        assertEquals(0, screenModel.state.value.defaultRestTimeSeconds)
        assertEquals(0, fakeUserRepository.currentUser?.preferences?.timer?.defaultRestTimeSeconds)
        screenModel.updateDefaultRestTime(-1)
        advanceUntilIdle()
        assertEquals(0, screenModel.state.value.defaultRestTimeSeconds)
        assertEquals(RestDurationSource.EXERCISE, screenModel.state.value.restDurationSource)
        screenModel.updateRestDurationSource(RestDurationSource.TEMPLATE)
        advanceUntilIdle()
        assertEquals(RestDurationSource.TEMPLATE, screenModel.state.value.restDurationSource)
        assertEquals(RestDurationSource.TEMPLATE, fakeUserRepository.currentUser?.preferences?.timer?.restDurationSource)
    }

    @Test
    fun `enabling workout reminders persists and schedules selected time and days`() = runTest {
        val scheduler = FakeWorkoutReminderScheduler()
        fakeUserRepository.setUser(reminderTestUser())
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            workoutReminderScheduler = scheduler,
            reminderDispatcher = testDispatcher,
        )

        advanceUntilIdle()
        screenModel.updateWorkoutReminderTime("18:30")
        screenModel.updateWorkoutReminderDays(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        screenModel.updateWorkoutRemindersEnabled(true)
        advanceUntilIdle()

        val scheduled = scheduler.schedules.last()
        assertEquals("18:30", scheduled.time)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), scheduled.days)
        assertEquals(true, screenModel.state.value.workoutRemindersEnabled)
        assertEquals(true, fakeUserRepository.currentUser?.preferences?.notifications?.workoutReminders)
        assertEquals("18:30", fakeUserRepository.currentUser?.preferences?.notifications?.workoutReminderTime)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), fakeUserRepository.currentUser?.preferences?.notifications?.workoutReminderDays)
    }

    @Test
    fun `workout reminder permission is requested before persistence`() = runTest {
        val scheduler = FakeWorkoutReminderScheduler(permissionGranted = false)
        fakeUserRepository.setUser(reminderTestUser())
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            workoutReminderScheduler = scheduler,
            reminderDispatcher = testDispatcher,
        )

        advanceUntilIdle()
        screenModel.updateWorkoutRemindersEnabled(true)
        advanceUntilIdle()

        assertEquals(1, screenModel.state.value.notificationPermissionRequest)
        assertEquals(false, screenModel.state.value.workoutRemindersEnabled)
        assertEquals(false, fakeUserRepository.currentUser?.preferences?.notifications?.workoutReminders)

        scheduler.permissionGranted = true
        screenModel.onWorkoutReminderPermissionResult(granted = true)
        advanceUntilIdle()

        assertEquals(true, screenModel.state.value.workoutRemindersEnabled)
        assertEquals(true, fakeUserRepository.currentUser?.preferences?.notifications?.workoutReminders)
    }

    @Test
    fun `notification permission request is consumed once so re-entering settings does not prompt again`() = runTest {
        val scheduler = FakeWorkoutReminderScheduler(permissionGranted = false)
        fakeUserRepository.setUser(reminderTestUser())
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            workoutReminderScheduler = scheduler,
            reminderDispatcher = testDispatcher,
        )

        advanceUntilIdle()
        assertEquals(false, screenModel.consumeNotificationPermissionRequest())

        screenModel.updateWorkoutRemindersEnabled(true)
        assertEquals(true, screenModel.consumeNotificationPermissionRequest())
        assertEquals(false, screenModel.consumeNotificationPermissionRequest())

        screenModel.onWorkoutReminderPermissionResult(granted = false)
        assertEquals(false, screenModel.consumeNotificationPermissionRequest())

        screenModel.updateWorkoutRemindersEnabled(true)
        assertEquals(true, screenModel.consumeNotificationPermissionRequest())
    }

    @Test
    fun `enabled workout reminders are restored and rescheduled from persisted preferences`() = runTest {
        val scheduler = FakeWorkoutReminderScheduler()
        fakeUserRepository.setUser(
            reminderTestUser(
                KineticPreferences(
                    notifications = NotificationPreferences(
                        workoutReminders = true,
                        workoutReminderTime = "07:15",
                        workoutReminderDays = setOf(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY),
                    ),
                ),
            ),
        )
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            workoutReminderScheduler = scheduler,
            reminderDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        val scheduled = scheduler.schedules.last()
        assertEquals("07:15", scheduled.time)
        assertEquals(setOf(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY), scheduled.days)
        assertEquals(true, screenModel.state.value.workoutRemindersEnabled)
    }

    @Test
    fun `disabling workout reminders cancels alarms and persists off state`() = runTest {
        val scheduler = FakeWorkoutReminderScheduler()
        fakeUserRepository.setUser(reminderTestUser())
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            workoutReminderScheduler = scheduler,
            reminderDispatcher = testDispatcher,
        )

        advanceUntilIdle()
        screenModel.updateWorkoutRemindersEnabled(true)
        advanceUntilIdle()
        screenModel.updateWorkoutRemindersEnabled(false)
        advanceUntilIdle()

        assertEquals(1, scheduler.cancelCalls)
        assertEquals(false, screenModel.state.value.workoutRemindersEnabled)
        assertEquals(false, fakeUserRepository.currentUser?.preferences?.notifications?.workoutReminders)
    }

    @Test
    fun `failed reminder time replacement restores the previous schedule`() = runTest {
        val scheduler = FakeWorkoutReminderScheduler()
        fakeUserRepository.setUser(reminderTestUser())
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            workoutReminderScheduler = scheduler,
            reminderDispatcher = testDispatcher,
        )

        advanceUntilIdle()
        screenModel.updateWorkoutRemindersEnabled(true)
        advanceUntilIdle()
        scheduler.failNextSchedule = true

        screenModel.updateWorkoutReminderTime("18:30")

        assertEquals(DEFAULT_WORKOUT_REMINDER_TIME, screenModel.state.value.workoutReminderTime)
        assertEquals(DEFAULT_WORKOUT_REMINDER_TIME, scheduler.schedules.last().time)
        assertEquals("The workout reminders could not be scheduled.", screenModel.state.value.errorMessage)
    }

    @Test
    fun `clear all data reports success and cancels a prepared import`() = runTest {
        val clearRepository = FakeAppDataRepository()
        val timerServiceManager = FakeTimerServiceManager()
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = ClearAllAppDataUseCase(clearRepository),
            timerServiceManager = timerServiceManager,
            importDispatcher = testDispatcher,
        )

        screenModel.prepareHevyImport(
            "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\"\n" +
                "\"Upper\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Bench Press (Barbell)\",0,normal,70,5",
        )
        advanceUntilIdle()
        assertIs<HevyImportUiState.Preview>(screenModel.state.value.hevyImportState)

        screenModel.clearAllData()
        advanceUntilIdle()

        assertEquals(1, clearRepository.clearCalls)
        assertEquals(1, timerServiceManager.stopCalls)
        assertEquals(ClearAllDataUiState.Success, screenModel.state.value.clearAllDataState)
        assertEquals(HevyImportUiState.Idle, screenModel.state.value.hevyImportState)
    }

    @Test
    fun `clear all data ignores duplicate requests while busy`() = runTest {
        val clearRepository = FakeAppDataRepository()
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = ClearAllAppDataUseCase(clearRepository),
            timerServiceManager = FakeTimerServiceManager(),
        )

        screenModel.clearAllData()
        assertEquals(ClearAllDataUiState.Clearing, screenModel.state.value.clearAllDataState)
        screenModel.clearAllData()
        advanceUntilIdle()

        assertEquals(1, clearRepository.clearCalls)
        assertEquals(ClearAllDataUiState.Success, screenModel.state.value.clearAllDataState)
    }

    @Test
    fun `clear all data exposes repository failure`() = runTest {
        val clearRepository = FakeAppDataRepository(
            AppResult.Error(DomainError.DataError.ClearFailed),
        )
        val timerServiceManager = FakeTimerServiceManager()
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = ClearAllAppDataUseCase(clearRepository),
            timerServiceManager = timerServiceManager,
        )

        screenModel.clearAllData()
        advanceUntilIdle()

        val failure = assertIs<ClearAllDataUiState.Failure>(screenModel.state.value.clearAllDataState)
        assertEquals("Failed to clear app data. Please try again.", failure.message)
        assertEquals(0, timerServiceManager.stopCalls)
    }

    @Test
    fun `previews and imports a Hevy CSV`() = runTest {
        val sessionRepository = FakeSessionRepository()
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(sessionRepository),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            importDispatcher = testDispatcher,
        )

        screenModel.prepareHevyImport(
            "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\"\n" +
                "\"Upper\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Bench Press (Barbell)\",0,normal,70,5",
        )
        advanceUntilIdle()

        val preview = assertIs<HevyImportUiState.Preview>(screenModel.state.value.hevyImportState)
        assertEquals(1, preview.workoutCount)
        assertEquals(1, preview.setCount)

        screenModel.confirmHevyImport()
        screenModel.confirmHevyImport()
        advanceUntilIdle()

        val success = assertIs<HevyImportUiState.Success>(screenModel.state.value.hevyImportState)
        assertEquals(1, success.importedWorkoutCount)
        assertEquals(1, sessionRepository.importCalls)
    }

    @Test
    fun `shows an error when Hevy persistence throws`() = runTest {
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(FakeSessionRepository(importFailure = IllegalStateException("failure"))),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            importDispatcher = testDispatcher,
        )

        screenModel.prepareHevyImport(
            "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\"\n" +
                "\"Upper\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Bench Press (Barbell)\",0,normal,70,5",
        )
        advanceUntilIdle()

        screenModel.confirmHevyImport()
        advanceUntilIdle()

        assertIs<HevyImportUiState.Error>(screenModel.state.value.hevyImportState)
    }

    @Test
    fun `reports when the platform share sheet cannot be opened`() = runTest {
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(
                FakeSessionRepository(history = listOf(exportableSession())),
            ),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            importDispatcher = testDispatcher,
            shareFile = { false },
        )

        advanceUntilIdle()
        screenModel.exportWorkoutHistory()
        advanceUntilIdle()

        assertEquals(false, screenModel.state.value.isExporting)
        assertEquals(
            "Could not open the share sheet. Check that a share app is available and try again.",
            screenModel.state.value.errorMessage,
        )
    }

    @Test
    fun `reports when there is no completed workout history to export`() = runTest {
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = createClearAllDataUseCase(),
            timerServiceManager = FakeTimerServiceManager(),
            importDispatcher = testDispatcher,
            shareFile = { error("share should not be called") },
        )

        advanceUntilIdle()
        screenModel.exportWorkoutHistory()
        advanceUntilIdle()

        assertEquals(false, screenModel.state.value.isExporting)
        assertEquals("No completed workouts are available to export.", screenModel.state.value.errorMessage)
    }

    @Test
    fun `backup export stays busy until the platform save finishes or is cancelled`() = runTest {
        val repository = FakeAppDataRepository(backupContents = "backup-json")
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = ClearAllAppDataUseCase(repository),
            appBackupUseCases = createBackupUseCases(repository),
            timerServiceManager = FakeTimerServiceManager(),
        )

        screenModel.exportKineticBackup()
        advanceUntilIdle()

        assertEquals(BackupUiState.Saving, screenModel.state.value.backupState)
        assertEquals("backup-json", screenModel.state.value.backupToSave)
        screenModel.backupSaveStarted()
        screenModel.exportWorkoutHistory()
        assertEquals(false, screenModel.state.value.isExporting)
        screenModel.reportBackupSaveCancelled()
        assertEquals(BackupUiState.Idle, screenModel.state.value.backupState)
    }

    @Test
    fun `confirmed backup restore stops transient timer state after success`() = runTest {
        val repository = FakeAppDataRepository()
        val timer = FakeTimerServiceManager()
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = ClearAllAppDataUseCase(repository),
            appBackupUseCases = createBackupUseCases(repository),
            timerServiceManager = timer,
        )

        screenModel.prepareKineticRestore("selected-backup")
        screenModel.confirmKineticRestore()
        advanceUntilIdle()

        assertEquals("selected-backup", repository.restoredContents)
        assertEquals(1, timer.stopCalls)
        assertIs<BackupUiState.Success>(screenModel.state.value.backupState)
    }

    @Test
    fun `restore keeps restored workout reminders scheduled after cancelling the old ones`() = runTest {
        val scheduler = FakeWorkoutReminderScheduler()
        fakeUserRepository.setUser(
            reminderTestUser(
                KineticPreferences(
                    notifications = NotificationPreferences(
                        workoutReminders = true,
                        workoutReminderTime = "07:15",
                        workoutReminderDays = setOf(DayOfWeek.TUESDAY),
                    ),
                ),
            ),
        )
        val repository = FakeAppDataRepository()
        val screenModel = SettingsScreenModel(
            userUseCases = createUserUseCases(),
            hevyImporter = createHevyImporter(),
            clearAllAppDataUseCase = ClearAllAppDataUseCase(repository),
            appBackupUseCases = createBackupUseCases(repository),
            timerServiceManager = FakeTimerServiceManager(),
            workoutReminderScheduler = scheduler,
            reminderDispatcher = testDispatcher,
        )
        advanceUntilIdle()
        val schedulesBeforeRestore = scheduler.schedules.size

        screenModel.prepareKineticRestore("selected-backup")
        screenModel.confirmKineticRestore()
        advanceUntilIdle()

        assertEquals(1, scheduler.cancelCalls)
        assertEquals(schedulesBeforeRestore + 1, scheduler.schedules.size)
        assertEquals("07:15", scheduler.schedules.last().time)
        assertEquals(true, screenModel.state.value.workoutRemindersEnabled)
    }

    @Test
    fun `custom theme save rename and delete update selection and observed theme`() = runTest {
        fakeUserRepository.setUser(reminderTestUser())
        val model = themeTestModel()
        val holder = ThemeStateHolder(createUserUseCases())
        advanceUntilIdle()
        val source = GhosttyThemes.default.copy(background = "#000000").export()
        var saved = false
        model.saveCustomTheme("Midnight", source, null) { saved = true }
        advanceUntilIdle()
        assertEquals(true, saved)
        assertEquals("Midnight", holder.themePreferences.value.selectedTheme)
        assertEquals("#000000", holder.themePreferences.value.resolve(false).background)
        val recreated = ThemeStateHolder(createUserUseCases())
        advanceUntilIdle()
        assertEquals(holder.themePreferences.value, recreated.themePreferences.value)
        model.selectTheme("Midnight", "dark")
        advanceUntilIdle()
        model.saveCustomTheme("Tokyo Black", source, "Midnight") {}
        advanceUntilIdle()
        assertEquals("Tokyo Black", model.state.value.theme.darkTheme)
        assertEquals(false, "Midnight" in model.state.value.theme.customThemes)
        model.deleteCustomTheme("Tokyo Black")
        advanceUntilIdle()
        assertEquals(ThemePreferences(), model.state.value.theme)
    }

    @Test
    fun `custom save failure and invalid input preserve the saved theme and keep editor open`() = runTest {
        fakeUserRepository.setUser(reminderTestUser())
        val model = themeTestModel()
        advanceUntilIdle()
        var saved = false
        model.saveCustomTheme("Broken", "background = wrong", null) { saved = true }
        advanceUntilIdle()
        assertEquals(false, saved)
        assertEquals(true, model.state.value.themeError != null)
        model.saveCustomTheme("catppuccin frappe", GhosttyThemes.default.export(), null) { saved = true }
        advanceUntilIdle()
        assertEquals("A theme with this name already exists.", model.state.value.themeError)
        fakeUserRepository.failPreferenceUpdates = true
        model.saveCustomTheme("Custom", GhosttyThemes.default.export(), null) { saved = true }
        advanceUntilIdle()
        assertEquals(false, saved)
        assertEquals(false, model.state.value.isSavingTheme)
        assertEquals(ThemePreferences(), model.state.value.theme)
        assertEquals("Couldn’t save theme. Try again.", model.state.value.themeError)
        fakeUserRepository.failPreferenceUpdates = false
        model.saveCustomTheme("Custom", GhosttyThemes.default.export(), null) { saved = true }
        advanceUntilIdle()
        assertEquals(true, saved)
        assertEquals(GhosttyThemes.default, GhosttyTheme.parse(model.state.value.theme.customThemes.getValue("Custom")).getOrThrow())
    }

    @Test
    fun `selecting a fixed theme disables system switching`() = runTest {
        fakeUserRepository.setUser(reminderTestUser())
        val model = themeTestModel()
        advanceUntilIdle()
        model.followSystemTheme(true)
        model.selectTheme("Tokyo Night", "dark")
        advanceUntilIdle()
        assertEquals(true, model.state.value.theme.followSystem)
        assertEquals("Tokyo Night", model.state.value.theme.darkTheme)
        model.selectTheme("Catppuccin Latte")
        advanceUntilIdle()
        assertEquals(false, model.state.value.theme.followSystem)
        assertEquals("Catppuccin Latte", model.state.value.theme.selectedTheme)
    }

    private fun themeTestModel() = SettingsScreenModel(
        userUseCases = createUserUseCases(),
        hevyImporter = createHevyImporter(),
        clearAllAppDataUseCase = createClearAllDataUseCase(),
        timerServiceManager = FakeTimerServiceManager(),
    )

    private fun exportableSession(): WorkoutSession = WorkoutSession(
        sessionId = "export-session",
        name = "Export workout",
        exercises = listOf(
            ExerciseInSession(
                exercise = Exercise(id = "bench", name = "Bench Press"),
                order = 0,
                sets = listOf(
                    RecordedSet(reps = 5, weightKg = 80.0, setType = SetType.Normal),
                ),
            ),
        ),
        startedAt = Instant.fromEpochMilliseconds(0),
        endedAt = Instant.fromEpochMilliseconds(60_000),
        status = SessionStatus.COMPLETED,
    )

    private fun createUserUseCases(): UserUseCases {
        return UserUseCases(
            getUser = GetUserUseCase(fakeUserRepository),
            observeUser = ObserveUserUseCase(fakeUserRepository),
            saveUser = SaveUserUseCase(fakeUserRepository),
            updatePreferences = UpdatePreferencesUseCase(fakeUserRepository),
        )
    }

    private fun createClearAllDataUseCase(): ClearAllAppDataUseCase =
        ClearAllAppDataUseCase(FakeAppDataRepository())

    private fun createBackupUseCases(repository: AppDataRepository): AppBackupUseCases = AppBackupUseCases(
        ExportAppBackupUseCase(repository),
        RestoreAppBackupUseCase(repository),
    )

    private fun createHevyImporter(sessionRepository: FakeSessionRepository = FakeSessionRepository()): HevyImporter =
        HevyImporter(HevyCsvParser(), FakeExerciseRepository(), sessionRepository)

    private fun createBodyweightUseCases(repository: FakeBodyweightEntryRepository): BodyweightUseCases =
        BodyweightUseCases(
            logEntry = LogBodyweightEntryUseCase(repository),
            getHistory = GetBodyweightHistoryUseCase(repository),
            deleteEntry = DeleteBodyweightEntryUseCase(repository),
        )

    private fun reminderTestUser(preferences: KineticPreferences = KineticPreferences()): User = User(
        id = "test-user",
        username = "testuser",
        displayName = "Test User",
        firstName = null,
        lastName = null,
        bio = null,
        profilePhotoUrl = null,
        birthDate = null,
        gender = null,
        experienceLevel = ExperienceLevel.BEGINNER,
        bodyWeight = null,
        height = null,
        preferences = preferences,
        createdAt = Clock.System.now(),
        updatedAt = Clock.System.now(),
        version = 1,
    )

    private fun testUser(): User = User(
        id = "test-user",
        username = "testuser",
        displayName = "Test User",
        firstName = null,
        lastName = null,
        bio = null,
        profilePhotoUrl = null,
        birthDate = null,
        gender = null,
        experienceLevel = ExperienceLevel.BEGINNER,
        bodyWeight = null,
        height = null,
        preferences = KineticPreferences(),
        createdAt = Clock.System.now(),
        updatedAt = Clock.System.now(),
        version = 1,
    )
}

private class FakeBodyweightEntryRepository(
    initialEntries: List<BodyweightEntry> = emptyList(),
) : BodyweightEntryRepository {
    private val entriesFlow = MutableStateFlow(initialEntries)

    override fun observeHistory(): Flow<List<BodyweightEntry>> = entriesFlow

    override suspend fun logEntry(entry: BodyweightEntry): AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun deleteEntry(id: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakeUserRepository : UserRepository {
    private val userFlow = MutableStateFlow<User?>(null)
    val currentUser: User?
        get() = userFlow.value
    var profileUpdateCalls: Int = 0
        private set
    var lastUpdatedPreferences: KineticPreferences? = null
        private set
    var failPreferenceUpdates: Boolean = false

    fun setUser(user: User) {
        userFlow.value = user
    }

    override fun observeUser(): Flow<User?> = userFlow

    override suspend fun getUser(): AppResult<User> {
        return userFlow.value?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.UserError.NotFound)
    }

    override suspend fun saveUser(user: User): AppResult<User> {
        userFlow.value = user
        return AppResult.Success(user)
    }

    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> {
        if (failPreferenceUpdates) return AppResult.Error(DomainError.UserError.InvalidPreferences)
        lastUpdatedPreferences = preferences
        val currentUser = userFlow.value
        if (currentUser != null) {
            val updatedUser = currentUser.copy(preferences = preferences)
            userFlow.value = updatedUser
            return AppResult.Success(updatedUser)
        }
        return AppResult.Error(DomainError.UserError.NotFound)
    }

    override suspend fun updatePreferences(update: (KineticPreferences) -> KineticPreferences): AppResult<User> {
        val currentUser = userFlow.value ?: return AppResult.Error(DomainError.UserError.NotFound)
        return updatePreferences(update(currentUser.preferences))
    }

    override suspend fun updateProfile(displayName: String, birthDate: LocalDate?): AppResult<User> {
        profileUpdateCalls++
        val currentUser = userFlow.value ?: return AppResult.Error(DomainError.UserError.NotFound)
        val updatedUser = currentUser.copy(displayName = displayName, birthDate = birthDate)
        userFlow.value = updatedUser
        return AppResult.Success(updatedUser)
    }

    override suspend fun updateProfileAtGeneration(
        displayName: String,
        birthDate: LocalDate?,
        heightCm: Double?,
        generation: Long,
    ): AppResult<User> {
        profileUpdateCalls++
        val currentUser = userFlow.value ?: return AppResult.Error(DomainError.UserError.NotFound)
        val updatedUser = currentUser.copy(displayName = displayName, birthDate = birthDate, height = heightCm)
        userFlow.value = updatedUser
        return AppResult.Success(updatedUser)
    }
}

private class FakeAppDataRepository(
    private val clearResult: AppResult<Unit> = AppResult.Success(Unit),
    private val backupContents: String = "backup",
    private val restoreResult: AppResult<Unit> = AppResult.Success(Unit),
) : AppDataRepository {
    var clearCalls: Int = 0
        private set
    var restoredContents: String? = null
        private set

    override suspend fun clearAllAppData(): AppResult<Unit> {
        clearCalls++
        return clearResult
    }
    override suspend fun exportBackup(): AppResult<String> = AppResult.Success(backupContents)

    override suspend fun restoreBackup(contents: String): AppResult<Unit> {
        restoredContents = contents
        return restoreResult
    }
}

private class FakeTimerServiceManager : TimerServiceManager {
    var stopCalls: Int = 0

    override fun startTimer(durationMilliseconds: Long) = Unit
    override fun stopTimer() {
        stopCalls++
    }
    override fun pauseTimer(remainingMilliseconds: Long?) = Unit
    override fun resumeTimer() = Unit
}

private class FakeWorkoutReminderScheduler(
    var permissionGranted: Boolean = true,
) : WorkoutReminderScheduler {
    data class Scheduled(val time: String, val days: Set<DayOfWeek>)

    override val isSupported: Boolean = true
    val schedules = mutableListOf<Scheduled>()
    var cancelCalls: Int = 0
    var failNextSchedule: Boolean = false

    override fun hasNotificationPermission(): Boolean = permissionGranted

    override fun schedule(time: String, days: Set<DayOfWeek>): WorkoutReminderScheduleResult {
        if (!permissionGranted) return WorkoutReminderScheduleResult.PermissionRequired
        if (failNextSchedule) {
            failNextSchedule = false
            return WorkoutReminderScheduleResult.Failed("failed")
        }
        if (parseWorkoutReminderSchedule(time, days) == null) return WorkoutReminderScheduleResult.InvalidSchedule
        schedules += Scheduled(time, days)
        return WorkoutReminderScheduleResult.Scheduled
    }

    override fun cancel() {
        cancelCalls++
    }
}

private class FakeSessionRepository(
    private val importFailure: Throwable? = null,
    private val history: List<WorkoutSession> = emptyList(),
) : WorkoutSessionRepository {
    var importCalls = 0
        private set

    override suspend fun getActiveSession(): WorkoutSession? = null
    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = flowOf(history)
    override suspend fun startSession(
        templateId: String?,
        name: String,
        description: String?,
        startedAt: Instant?,
        planId: String?,
    ): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun completeSession(sessionId: String, endedAt: Instant?): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession> = AppResult.Success(session)
    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> {
        importCalls++
        importFailure?.let { throw it }
        return AppResult.Success(SessionImportResult(sessions.size, 0))
    }
    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<app.kinetic.workout.domain.model.WorkoutTemplate>,
    ): AppResult<SessionImportResult> = importCompletedSessions(sessions)
    override suspend fun deleteSession(sessionId: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = null
}

private class FakeExerciseRepository : ExerciseRepository {
    override fun getAllExercises(): Flow<List<app.kinetic.workout.domain.model.Exercise>> = flowOf(emptyList())
    override suspend fun getExerciseById(id: String) = AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun searchExercises(query: String) = emptyList<app.kinetic.workout.domain.model.Exercise>()
    override suspend fun createExercise(exercise: app.kinetic.workout.domain.model.Exercise) = AppResult.Success(Unit)
    override suspend fun updateExercise(exercise: app.kinetic.workout.domain.model.Exercise) = AppResult.Success(Unit)
    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String) =
        AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun deleteExercise(exercise: app.kinetic.workout.domain.model.Exercise) = AppResult.Success(Unit)
}
