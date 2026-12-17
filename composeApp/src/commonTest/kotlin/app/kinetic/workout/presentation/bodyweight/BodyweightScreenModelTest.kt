package app.kinetic.workout.presentation.bodyweight

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.BodyMeasurementValue
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition
import app.kinetic.workout.domain.model.MeasurementTrackingData
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.BodyweightStatistic
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.BodyweightEntryRepository
import app.kinetic.workout.domain.repository.MeasurementRepository
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.bodyweight.DeleteBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.GetBodyweightHistoryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.LogBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import app.kinetic.workout.domain.usecase.measurement.ArchiveMeasurementDefinitionUseCase
import app.kinetic.workout.domain.usecase.measurement.CreateMeasurementDefinitionUseCase
import app.kinetic.workout.domain.usecase.measurement.DeleteMeasurementCheckInUseCase
import app.kinetic.workout.domain.usecase.measurement.MeasurementUseCases
import app.kinetic.workout.domain.usecase.measurement.ObserveMeasurementsUseCase
import app.kinetic.workout.domain.usecase.measurement.SaveMeasurementCheckInUseCase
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
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BodyweightScreenModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads bodyweight history on init`() = runTest {
        val now = Clock.System.now()
        val oneDayAgo = now - kotlin.time.Duration.parse("PT24H")
        val entries = listOf(
            BodyweightEntry("1", now, 75.0, null),
            BodyweightEntry("2", oneDayAgo, 74.5, null),
        )
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(entries),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(),
        )

        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(2, state.entries.size)
        assertEquals(75.0, state.currentWeightKg)
        assertTrue(!state.isLoading)
    }

    @Test
    fun `loads user weight unit on init`() = runTest {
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
            preferences = KineticPreferences(
                user = UserPreferences(weightUnit = WeightUnit.LBS),
            ),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(),
            userUseCases = createFakeUserUseCases(user = user),
            measurementUseCases = createFakeMeasurementUseCases(),
        )

        advanceUntilIdle()

        assertEquals(WeightUnit.LBS, screenModel.state.value.weightUnit)
    }

    @Test
    fun `showLogDialog prefills current weight`() = runTest {
        val now = Clock.System.now()
        val entries = listOf(BodyweightEntry("1", now, 75.0, null))
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(entries),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(),
        )

        advanceUntilIdle()
        screenModel.showLogDialog()

        val state = screenModel.state.value
        assertTrue(state.showLogDialog)
        assertTrue(state.inputWeight.isNotEmpty())
    }

    @Test
    fun `saveEntry rejects empty input`() = runTest {
        val fakeRepo = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(repo = fakeRepo),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(),
        )

        advanceUntilIdle()
        screenModel.showLogDialog()
        screenModel.updateInputWeight("")
        screenModel.saveEntry()

        val state = screenModel.state.value
        assertEquals("Enter a weight", state.inputError)
        assertTrue(fakeRepo.loggedEntries.isEmpty())
    }

    @Test
    fun `saveEntry rejects zero or negative input`() = runTest {
        val fakeRepo = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(repo = fakeRepo),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(),
        )

        advanceUntilIdle()
        screenModel.showLogDialog()
        screenModel.updateInputWeight("0")
        screenModel.saveEntry()

        val state = screenModel.state.value
        assertEquals("Enter a valid positive number", state.inputError)
        assertTrue(fakeRepo.loggedEntries.isEmpty())
    }

    @Test
    fun `saveEntry rejects non finite input`() = runTest {
        val fakeRepo = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(repo = fakeRepo),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(),
        )
        advanceUntilIdle()
        screenModel.showLogDialog()

        screenModel.updateInputWeight("NaN")
        screenModel.saveEntry()

        assertEquals("Enter a valid positive number", screenModel.state.value.inputError)
        assertTrue(fakeRepo.loggedEntries.isEmpty())
    }

    @Test
    fun `saveEntry converts lbs to kg`() = runTest {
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
            preferences = KineticPreferences(
                user = UserPreferences(weightUnit = WeightUnit.LBS),
            ),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        val fakeRepo = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(repo = fakeRepo),
            userUseCases = createFakeUserUseCases(user = user),
            measurementUseCases = createFakeMeasurementUseCases(),
        )

        advanceUntilIdle()
        screenModel.showLogDialog()
        screenModel.updateInputWeight("220.5")
        screenModel.saveEntry()

        advanceUntilIdle()

        val saved = fakeRepo.loggedEntries.first()
        assertTrue(kotlin.math.abs(saved.weightKg - 100.0) < 0.5)
    }

    @Test
    fun `saveEntry ignores duplicate calls while saving`() = runTest {
        val fakeRepo = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(repo = fakeRepo),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(),
        )

        advanceUntilIdle()
        screenModel.showLogDialog()
        screenModel.updateInputWeight("75")
        screenModel.saveEntry()
        screenModel.saveEntry()

        advanceUntilIdle()

        assertEquals(1, fakeRepo.loggedEntries.size)
    }

    @Test
    fun `deleteEntry calls use case`() = runTest {
        val fakeRepo = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(repo = fakeRepo),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(),
        )

        advanceUntilIdle()
        screenModel.deleteEntry("entry-123")

        advanceUntilIdle()

        assertTrue(fakeRepo.deletedIds.contains("entry-123"))
    }

    @Test
    fun `new entry can be backdated`() = runTest {
        val repository = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(repo = repository),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(),
        )
        advanceUntilIdle()

        screenModel.showLogDialog()
        screenModel.updateInputWeight("75")
        screenModel.updateInputDate(LocalDate(2026, 1, 15))
        screenModel.saveEntry()
        advanceUntilIdle()

        assertEquals(
            LocalDate(2026, 1, 15),
            repository.loggedEntries.single().recordedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date,
        )
    }

    @Test
    fun `measurement check-in requires any one positive value and omits empty fields`() = runTest {
        val definitions = listOf(
            MeasurementDefinition("waist", "Waist", true, false, 0),
            MeasurementDefinition("neck", "Neck", true, false, 1),
        )
        val repository = FakeMeasurementRepository(MeasurementTrackingData(definitions, emptyList()))
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        screenModel.showMeasurementDialog()
        screenModel.saveMeasurementCheckIn()

        assertEquals("Enter at least one measurement", screenModel.state.value.measurementInputError)
        assertTrue(repository.savedCheckIns.isEmpty())

        screenModel.updateMeasurementInput("neck", "37.5")
        screenModel.saveMeasurementCheckIn()
        advanceUntilIdle()

        val saved = repository.savedCheckIns.single()
        assertEquals(listOf(BodyMeasurementValue("neck", 37.5)), saved.values)
        assertEquals(false, repository.savedAsUpdate.single())
    }

    @Test
    fun `measurement input uses inch preference and previous values remain hints`() = runTest {
        val waist = MeasurementDefinition("waist", "Waist", true, false, 0)
        val previous = MeasurementCheckIn(
            id = "previous",
            recordedAt = Instant.parse("2026-01-01T08:00:00Z"),
            notes = null,
            values = listOf(BodyMeasurementValue("waist", 80.0)),
        )
        val repository = FakeMeasurementRepository(MeasurementTrackingData(listOf(waist), listOf(previous)))
        val user = testUser().copy(
            preferences = KineticPreferences(user = UserPreferences(heightUnit = HeightUnit.IN)),
        )
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(user),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        screenModel.showMeasurementDialog()

        assertEquals("", screenModel.state.value.measurementInputs.getValue("waist"))
        assertEquals(80.0, screenModel.state.value.measurementPreviousValues.getValue("waist"))

        screenModel.updateMeasurementInput("waist", "32")
        screenModel.saveMeasurementCheckIn()
        advanceUntilIdle()

        assertEquals(81.28, repository.savedCheckIns.single().values.single().valueCm, 0.0001)
    }

    @Test
    fun `editing measurements keeps identity and uses only strictly earlier hints`() = runTest {
        val waist = MeasurementDefinition("waist", "Waist", true, false, 0)
        val earlier = MeasurementCheckIn(
            "earlier",
            Instant.parse("2026-01-01T08:00:00Z"),
            null,
            listOf(BodyMeasurementValue("waist", 80.0)),
        )
        val edited = MeasurementCheckIn(
            "edited",
            Instant.parse("2026-02-01T08:00:00Z"),
            "old note",
            listOf(BodyMeasurementValue("waist", 82.0)),
        )
        val future = MeasurementCheckIn(
            "future",
            Instant.parse("2026-03-01T08:00:00Z"),
            null,
            listOf(BodyMeasurementValue("waist", 84.0)),
        )
        val repository = FakeMeasurementRepository(
            MeasurementTrackingData(listOf(waist), listOf(future, edited, earlier)),
        )
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        screenModel.showMeasurementDialog(edited)

        assertEquals(80.0, screenModel.state.value.measurementPreviousValues.getValue("waist"))
        screenModel.updateMeasurementInput("waist", "83")
        screenModel.updateMeasurementNotes("updated")
        screenModel.saveMeasurementCheckIn()
        advanceUntilIdle()

        val saved = repository.savedCheckIns.single()
        assertEquals("edited", saved.id)
        assertEquals("updated", saved.notes)
        assertEquals(83.0, saved.values.single().valueCm)
        assertEquals(true, repository.savedAsUpdate.single())
    }

    @Test
    fun `custom measurement lifecycle deletion and selected trend route correctly`() = runTest {
        val waist = MeasurementDefinition("waist", "Waist", true, false, 0)
        val checkIns = listOf(
            MeasurementCheckIn(
                "later",
                Instant.parse("2026-02-01T08:00:00Z"),
                null,
                listOf(BodyMeasurementValue("waist", 82.0)),
            ),
            MeasurementCheckIn(
                "earlier",
                Instant.parse("2026-01-01T08:00:00Z"),
                null,
                listOf(BodyMeasurementValue("waist", 80.0)),
            ),
        )
        val repository = FakeMeasurementRepository(MeasurementTrackingData(listOf(waist), checkIns))
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        assertEquals(listOf("earlier", "later"), screenModel.selectedMeasurementTrend().map { it.checkInId })

        screenModel.showCustomMeasurementDialog()
        screenModel.updateCustomMeasurementName(" Left Calf ")
        screenModel.createCustomMeasurement()
        advanceUntilIdle()
        val custom = repository.createdDefinitions.single()
        assertEquals("Left Calf", custom.name)

        screenModel.archiveMeasurementDefinition(custom.id)
        screenModel.deleteMeasurementCheckIn("earlier")
        advanceUntilIdle()

        assertEquals(listOf(custom.id), repository.archivedIds)
        assertEquals(listOf("earlier"), repository.deletedCheckInIds)
    }

    @Test
    fun `new entry records selected time and stomach status`() = runTest {
        val repository = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(repo = repository),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(),
        )
        advanceUntilIdle()

        screenModel.showLogDialog()
        screenModel.updateInputWeight("75")
        screenModel.updateInputDate(LocalDate(2026, 1, 15))
        screenModel.updateInputTime(6, 45)
        screenModel.updateInputEmptyStomach(true)
        screenModel.saveEntry()
        advanceUntilIdle()

        val saved = repository.loggedEntries.single()
        val local = saved.recordedAt.toLocalDateTime(TimeZone.currentSystemDefault())
        assertEquals(LocalDate(2026, 1, 15), local.date)
        assertEquals(6, local.hour)
        assertEquals(45, local.minute)
        assertEquals(true, saved.isEmptyStomach)
    }

    @Test
    fun `weekly statistics honor selected calculation and first day of week`() {
        val entries = listOf(
            BodyweightEntry("monday", Instant.parse("2026-01-05T08:00:00Z"), 70.0),
            BodyweightEntry("tuesday", Instant.parse("2026-01-06T08:00:00Z"), 71.0),
            BodyweightEntry("wednesday", Instant.parse("2026-01-07T08:00:00Z"), 90.0),
            BodyweightEntry("sunday", Instant.parse("2026-01-11T08:00:00Z"), 72.0),
        )

        val mean = calculateWeeklyBodyweights(entries, BodyweightStatistic.MEAN, FirstDayOfWeek.MONDAY, TimeZone.UTC)
        val median = calculateWeeklyBodyweights(entries, BodyweightStatistic.MEDIAN, FirstDayOfWeek.MONDAY, TimeZone.UTC)
        val sundayWeeks = calculateWeeklyBodyweights(entries, BodyweightStatistic.MEAN, FirstDayOfWeek.SUNDAY, TimeZone.UTC)

        assertEquals(75.75, mean.single().weightKg)
        assertEquals(71.5, median.single().weightKg)
        assertEquals(2, sundayWeeks.size)
        assertEquals(LocalDate(2026, 1, 4), sundayWeeks.first().weekStart)
        assertEquals(LocalDate(2026, 1, 11), sundayWeeks.last().weekStart)
    }

    @Test
    fun `weekly statistics remain finite for large finite weights`() {
        val entries = listOf(
            BodyweightEntry("first", Instant.parse("2026-01-05T08:00:00Z"), Double.MAX_VALUE),
            BodyweightEntry("second", Instant.parse("2026-01-06T08:00:00Z"), Double.MAX_VALUE),
        )

        val mean = calculateWeeklyBodyweights(entries, BodyweightStatistic.MEAN, FirstDayOfWeek.MONDAY, TimeZone.UTC)
        val median = calculateWeeklyBodyweights(entries, BodyweightStatistic.MEDIAN, FirstDayOfWeek.MONDAY, TimeZone.UTC)

        assertEquals(Double.MAX_VALUE, mean.single().weightKg)
        assertEquals(Double.MAX_VALUE, median.single().weightKg)
    }

    @Test
    fun `weekly statistic selection persists in user preferences`() = runTest {
        val user = testUser()
        val userRepository = FakeUserRepository(user)
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(user = user, repo = userRepository),
            createFakeMeasurementUseCases(),
        )
        advanceUntilIdle()

        screenModel.updateBodyweightStatistic(BodyweightStatistic.MEDIAN)
        advanceUntilIdle()

        assertEquals(BodyweightStatistic.MEDIAN, screenModel.state.value.bodyweightStatistic)
        assertEquals(BodyweightStatistic.MEDIAN, userRepository.savedPreferences?.user?.bodyweightStatistic)
    }

    @Test
    fun `weekly statistic ignores another selection while persistence is in progress`() = runTest {
        val user = testUser()
        val userRepository = FakeUserRepository(user)
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(user = user, repo = userRepository),
            createFakeMeasurementUseCases(),
        )
        advanceUntilIdle()

        screenModel.updateBodyweightStatistic(BodyweightStatistic.MEDIAN)
        screenModel.updateBodyweightStatistic(BodyweightStatistic.MEAN)
        advanceUntilIdle()

        assertEquals(1, userRepository.preferenceUpdateCount)
        assertEquals(BodyweightStatistic.MEDIAN, screenModel.state.value.bodyweightStatistic)
        assertTrue(!screenModel.state.value.isUpdatingStatistic)
    }

    @Test
    fun `failed weekly statistic persistence restores previous selection`() = runTest {
        val user = testUser()
        val userRepository = FakeUserRepository(user, failPreferenceUpdates = true)
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(user = user, repo = userRepository),
            createFakeMeasurementUseCases(),
        )
        advanceUntilIdle()

        screenModel.updateBodyweightStatistic(BodyweightStatistic.MEDIAN)
        advanceUntilIdle()

        assertEquals(BodyweightStatistic.MEAN, screenModel.state.value.bodyweightStatistic)
        assertEquals("Failed to save weekly statistic", screenModel.state.value.errorMessage)
        assertTrue(!screenModel.state.value.isUpdatingStatistic)
    }

    @Test
    fun `editing entry preserves identity and updates date value and notes`() = runTest {
        val original = BodyweightEntry("stable-id", Instant.parse("2026-02-01T08:00:00Z"), 70.0, "old")
        val repository = FakeBodyweightEntryRepository(listOf(original))
        val measurementRepository = FakeMeasurementRepository()
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(repo = repository),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(measurementRepository),
        )
        advanceUntilIdle()

        screenModel.showEditDialog(original)
        screenModel.updateInputWeight("72")
        screenModel.updateInputNotes("updated")
        screenModel.updateInputDate(LocalDate(2026, 1, 20))
        screenModel.saveEntry()
        advanceUntilIdle()

        val updated = repository.updatedEntries.single()
        assertEquals("stable-id", updated.id)
        assertEquals(72.0, updated.weightKg)
        assertEquals("updated", updated.notes)
        assertEquals(LocalDate(2026, 1, 20), updated.recordedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date)
        assertTrue(repository.deletedIds.isEmpty())
        assertTrue(repository.loggedEntries.isEmpty())
        assertEquals(false, measurementRepository.savedAsUpdate.single())
        assertEquals(72.0, measurementRepository.savedCheckIns.single().weightKg)
    }

    @Test
    fun `editing only notes keeps canonical weight and measurement precision`() = runTest {
        val waist = MeasurementDefinition("waist", "Waist", true, false, 0)
        val checkIn = MeasurementCheckIn(
            id = "check-in",
            recordedAt = Instant.parse("2026-02-01T08:00:00Z"),
            notes = "old",
            values = listOf(BodyMeasurementValue("waist", 82.0)),
            weightKg = 80.0,
        )
        val measurementRepository = FakeMeasurementRepository(MeasurementTrackingData(listOf(waist), listOf(checkIn)))
        val bodyweightRepository = FakeBodyweightEntryRepository()
        val user = testUser().copy(
            preferences = KineticPreferences(user = UserPreferences(weightUnit = WeightUnit.LBS, heightUnit = HeightUnit.IN)),
        )
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(repo = bodyweightRepository),
            createFakeUserUseCases(user),
            createFakeMeasurementUseCases(measurementRepository),
        )
        advanceUntilIdle()

        screenModel.showCheckInDialog(checkIn)
        assertEquals("176.4", screenModel.state.value.inputWeight)
        assertEquals("32.28", screenModel.state.value.measurementInputs.getValue("waist"))
        screenModel.updateInputNotes("updated")
        screenModel.saveCheckIn()
        advanceUntilIdle()

        val saved = measurementRepository.savedCheckIns.single()
        assertEquals("updated", saved.notes)
        assertEquals(80.0, saved.weightKg)
        assertEquals(82.0, saved.values.single().valueCm)
        assertEquals(80.0, bodyweightRepository.loggedEntries.single().weightKg)
    }

    @Test
    fun `editing measurement-only check-in does not copy the latest bodyweight`() = runTest {
        val bodyweight = BodyweightEntry("weight", Instant.parse("2026-03-01T08:00:00Z"), 75.0, null)
        val measurement = MeasurementCheckIn(
            id = "measurement",
            recordedAt = Instant.parse("2026-02-01T08:00:00Z"),
            values = listOf(BodyMeasurementValue("waist", 82.0)),
        )
        val measurementRepository = FakeMeasurementRepository(
            MeasurementTrackingData(
                definitions = listOf(MeasurementDefinition("waist", "Waist", true, false, 0)),
                checkIns = listOf(measurement),
            ),
        )
        val bodyweightRepository = FakeBodyweightEntryRepository(listOf(bodyweight))
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(repo = bodyweightRepository),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(measurementRepository),
        )
        advanceUntilIdle()

        screenModel.showMeasurementDialog(measurement)
        assertEquals("", screenModel.state.value.inputWeight)
        screenModel.saveMeasurementCheckIn()
        advanceUntilIdle()

        assertNull(measurementRepository.savedCheckIns.single().weightKg)
        assertEquals(true, measurementRepository.savedAsUpdate.single())
        assertTrue(bodyweightRepository.updatedEntries.isEmpty())
        assertTrue(bodyweightRepository.loggedEntries.isEmpty())
    }

    @Test
    fun `editing consolidated weight without legacy entry creates bodyweight history row`() = runTest {
        val checkIn = MeasurementCheckIn(
            id = "check-in",
            recordedAt = Instant.parse("2026-02-01T08:00:00Z"),
            weightKg = 74.0,
        )
        val measurementRepository = FakeMeasurementRepository(
            MeasurementTrackingData(emptyList(), listOf(checkIn)),
        )
        val bodyweightRepository = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(repo = bodyweightRepository),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(measurementRepository),
        )
        advanceUntilIdle()

        screenModel.showCheckInDialog(checkIn)
        screenModel.updateInputWeight("75")
        screenModel.saveCheckIn()
        advanceUntilIdle()

        assertEquals("check-in", bodyweightRepository.loggedEntries.single().id)
        assertTrue(bodyweightRepository.updatedEntries.isEmpty())
    }

    @Test
    fun `bodyweight synchronization failure keeps check-in editor open`() = runTest {
        val bodyweightRepository = FakeBodyweightEntryRepository(failWrites = true)
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(repo = bodyweightRepository),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(),
        )
        advanceUntilIdle()

        screenModel.showCheckInDialog()
        screenModel.updateInputWeight("75")
        screenModel.saveCheckIn()
        advanceUntilIdle()

        assertTrue(screenModel.state.value.showCheckInDialog)
        assertEquals("Failed to save check-in", screenModel.state.value.checkInInputError)
    }

    @Test
    fun `retrying after bodyweight synchronization failure reuses the saved check-in`() = runTest {
        val measurementRepo = FakeMeasurementRepository()
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(repo = FakeBodyweightEntryRepository(failWrites = true)),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(measurementRepo),
        )
        advanceUntilIdle()

        screenModel.showCheckInDialog()
        screenModel.updateInputWeight("75")
        screenModel.saveCheckIn()
        advanceUntilIdle()
        screenModel.saveCheckIn()
        advanceUntilIdle()

        assertEquals(2, measurementRepo.savedCheckIns.size)
        assertEquals(1, measurementRepo.savedCheckIns.map { it.id }.distinct().size)
    }

    @Test
    fun `archiving the selected measurement moves selection to an active one`() = runTest {
        val waist = MeasurementDefinition("waist", "Waist", true, false, 0)
        val calf = MeasurementDefinition("calf", "Calf", false, false, 1)
        val repository = FakeMeasurementRepository(MeasurementTrackingData(listOf(waist, calf), emptyList()))
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()
        screenModel.selectMeasurement("calf")

        screenModel.archiveMeasurementDefinition("calf")
        advanceUntilIdle()

        assertEquals("waist", screenModel.state.value.selectedMeasurementId)
    }

    @Test
    fun `saveCheckIn with photos and notes succeeds without weight or measurements`() = runTest {
        val measurementRepo = FakeMeasurementRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(measurementRepo),
        )
        advanceUntilIdle()

        screenModel.showCheckInDialog()
        screenModel.addCheckInPhotos(listOf("/files/photo1.jpg", "/files/photo2.jpg"))
        screenModel.updateInputNotes("Weekly progress photos")
        screenModel.saveCheckIn()
        advanceUntilIdle()

        val saved = measurementRepo.savedCheckIns.single()
        assertEquals(2, saved.photoUris.size)
        assertEquals("/files/photo1.jpg", saved.photoUris[0])
        assertEquals("/files/photo2.jpg", saved.photoUris[1])
        assertEquals("Weekly progress photos", saved.notes)
        assertNull(saved.weightKg)
        assertTrue(saved.values.isEmpty())
        assertNull(screenModel.state.value.checkInInputError)
    }

    @Test
    fun `saveCheckIn with all parameters combined saves weight, measurements, photos, notes`() = runTest {
        val def = MeasurementDefinition("waist", "Waist", false, false, 0)
        val measurementRepo = FakeMeasurementRepository(MeasurementTrackingData(listOf(def), emptyList()))
        val bodyweightRepo = FakeBodyweightEntryRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(repo = bodyweightRepo),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(measurementRepo),
        )
        advanceUntilIdle()

        screenModel.showCheckInDialog()
        screenModel.updateInputWeight("75.5")
        screenModel.updateInputEmptyStomach(true)
        screenModel.updateMeasurementInput("waist", "82.0")
        screenModel.addCheckInPhotos(listOf("/files/front.jpg"))
        screenModel.updateInputNotes("Full monthly check-in")
        screenModel.saveCheckIn()
        advanceUntilIdle()

        val saved = measurementRepo.savedCheckIns.single()
        assertEquals(75.5, saved.weightKg)
        assertEquals(true, saved.isEmptyStomach)
        assertEquals(1, saved.values.size)
        assertEquals("waist", saved.values[0].definitionId)
        assertEquals(82.0, saved.values[0].valueCm)
        assertEquals(listOf("/files/front.jpg"), saved.photoUris)
        assertEquals("Full monthly check-in", saved.notes)

        // Verifies weight was also synced to bodyweight repository
        val loggedWeight = bodyweightRepo.loggedEntries.single()
        assertEquals(75.5, loggedWeight.weightKg)
        assertEquals(true, loggedWeight.isEmptyStomach)
    }

    @Test
    fun `saveCheckIn fails validation when no parameters are entered`() = runTest {
        val measurementRepo = FakeMeasurementRepository()
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(measurementRepo),
        )
        advanceUntilIdle()

        screenModel.showCheckInDialog()
        screenModel.updateInputWeight("")
        screenModel.updateInputNotes("")
        screenModel.saveCheckIn()
        advanceUntilIdle()

        assertTrue(measurementRepo.savedCheckIns.isEmpty())
        assertEquals("Enter weight, measurements, photos, or notes to save check-in", screenModel.state.value.checkInInputError)
    }

    @Test
    fun `addCheckInPhotos and removeCheckInPhoto manage draft photo attachments`() = runTest {
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = createFakeBodyweightUseCases(),
            userUseCases = createFakeUserUseCases(),
            measurementUseCases = createFakeMeasurementUseCases(),
        )
        advanceUntilIdle()

        screenModel.showCheckInDialog()
        screenModel.addCheckInPhotos(listOf("path1.jpg", "path2.jpg"))
        assertEquals(listOf("path1.jpg", "path2.jpg"), screenModel.state.value.inputPhotos)

        screenModel.removeCheckInPhoto("path1.jpg")
        assertEquals(listOf("path2.jpg"), screenModel.state.value.inputPhotos)

        screenModel.previewPhoto("path2.jpg")
        assertEquals("path2.jpg", screenModel.state.value.previewingPhotoPath)

        screenModel.previewPhoto(null)
        assertNull(screenModel.state.value.previewingPhotoPath)
    }

    @Test
    fun `custom measurement duplicate name keeps draft and shows unique-name error`() = runTest {
        val repository = FakeMeasurementRepository().apply {
            createResult = AppResult.Error(DomainError.MeasurementError.DuplicateDefinition)
        }
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        screenModel.showCustomMeasurementDialog()
        screenModel.updateCustomMeasurementName(" Waist ")
        screenModel.createCustomMeasurement()
        advanceUntilIdle()

        val state = screenModel.state.value
        assertTrue(state.showCustomMeasurementDialog)
        assertTrue(!state.isSavingDefinition)
        assertEquals(" Waist ", state.customMeasurementName)
        assertEquals("Use a unique measurement name", state.customMeasurementError)
        assertTrue(repository.createdDefinitions.isEmpty())
        assertEquals("Waist", repository.createAttempts.single().name)
    }

    @Test
    fun `custom measurement invalid definition shows enter-a-name error and keeps draft`() = runTest {
        val repository = FakeMeasurementRepository().apply {
            createResult = AppResult.Error(DomainError.MeasurementError.InvalidDefinition)
        }
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        screenModel.showCustomMeasurementDialog()
        screenModel.updateCustomMeasurementName("Forearm")
        screenModel.createCustomMeasurement()
        advanceUntilIdle()

        val state = screenModel.state.value
        assertTrue(state.showCustomMeasurementDialog)
        assertEquals("Forearm", state.customMeasurementName)
        assertEquals("Enter a name", state.customMeasurementError)
        assertTrue(repository.createdDefinitions.isEmpty())
    }

    @Test
    fun `custom measurement storage failure is distinct and retry succeeds with retained draft`() = runTest {
        val repository = FakeMeasurementRepository().apply {
            createResult = AppResult.Error(DomainError.StorageError)
        }
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        screenModel.showCustomMeasurementDialog()
        screenModel.updateCustomMeasurementName("Forearm")
        screenModel.createCustomMeasurement()
        advanceUntilIdle()

        var state = screenModel.state.value
        assertTrue(state.showCustomMeasurementDialog)
        assertEquals("Forearm", state.customMeasurementName)
        assertEquals("Could not save measurement. Try again.", state.customMeasurementError)
        assertTrue(repository.createdDefinitions.isEmpty())

        repository.createResult = AppResult.Success(Unit)
        screenModel.createCustomMeasurement()
        advanceUntilIdle()

        state = screenModel.state.value
        assertTrue(!state.showCustomMeasurementDialog)
        assertEquals("", state.customMeasurementName)
        assertNull(state.customMeasurementError)
        assertEquals(2, repository.createAttempts.size)
        assertEquals("Forearm", repository.createdDefinitions.single().name)
    }

    @Test
    fun `custom measurement blank name is rejected without a repository call`() = runTest {
        val repository = FakeMeasurementRepository()
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        screenModel.showCustomMeasurementDialog()
        screenModel.updateCustomMeasurementName("   ")
        screenModel.createCustomMeasurement()
        advanceUntilIdle()

        assertEquals("Enter a name", screenModel.state.value.customMeasurementError)
        assertTrue(screenModel.state.value.showCustomMeasurementDialog)
        assertTrue(repository.createAttempts.isEmpty())
    }

    @Test
    fun `custom measurement rapid repeat dismissal and edits are ignored while saving`() = runTest {
        val repository = FakeMeasurementRepository()
        val screenModel = BodyweightScreenModel(
            createFakeBodyweightUseCases(),
            createFakeUserUseCases(),
            createFakeMeasurementUseCases(repository),
        )
        advanceUntilIdle()

        screenModel.showCustomMeasurementDialog()
        screenModel.updateCustomMeasurementName("Calf")
        screenModel.createCustomMeasurement()
        screenModel.createCustomMeasurement()
        screenModel.hideCustomMeasurementDialog()
        screenModel.showCustomMeasurementDialog()
        screenModel.updateCustomMeasurementName("Changed")

        var state = screenModel.state.value
        assertTrue(state.isSavingDefinition)
        assertTrue(state.showCustomMeasurementDialog)
        assertEquals("Calf", state.customMeasurementName)

        advanceUntilIdle()

        state = screenModel.state.value
        assertTrue(!state.isSavingDefinition)
        assertTrue(!state.showCustomMeasurementDialog)
        assertEquals(1, repository.createAttempts.size)
        assertEquals("Calf", repository.createdDefinitions.single().name)
    }

    private fun createFakeUserUseCases(
        user: User? = null,
        repo: FakeUserRepository = FakeUserRepository(user),
    ): UserUseCases {
        return UserUseCases(
            getUser = GetUserUseCase(repo),
            observeUser = ObserveUserUseCase(repo),
            saveUser = SaveUserUseCase(repo),
            updatePreferences = UpdatePreferencesUseCase(repo),
        )
    }

    private fun createFakeMeasurementUseCases(
        repo: FakeMeasurementRepository = FakeMeasurementRepository(),
    ): MeasurementUseCases = MeasurementUseCases(
        observe = ObserveMeasurementsUseCase(repo),
        createDefinition = CreateMeasurementDefinitionUseCase(repo),
        archiveDefinition = ArchiveMeasurementDefinitionUseCase(repo),
        saveCheckIn = SaveMeasurementCheckInUseCase(repo),
        deleteCheckIn = DeleteMeasurementCheckInUseCase(repo),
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

    private fun createFakeBodyweightUseCases(
        entries: List<BodyweightEntry> = emptyList(),
        repo: FakeBodyweightEntryRepository = FakeBodyweightEntryRepository(entries),
    ): BodyweightUseCases {
        return BodyweightUseCases(
            logEntry = LogBodyweightEntryUseCase(repo),
            getHistory = GetBodyweightHistoryUseCase(repo),
            deleteEntry = DeleteBodyweightEntryUseCase(repo),
        )
    }
}

private class FakeBodyweightEntryRepository(
    initialEntries: List<BodyweightEntry> = emptyList(),
    private val failWrites: Boolean = false,
) : BodyweightEntryRepository {
    private val entriesFlow = MutableStateFlow(initialEntries)
    val loggedEntries = mutableListOf<BodyweightEntry>()
    val deletedIds = mutableListOf<String>()
    val updatedEntries = mutableListOf<BodyweightEntry>()

    override fun observeHistory(): Flow<List<BodyweightEntry>> = entriesFlow

    override suspend fun logEntry(entry: BodyweightEntry): AppResult<Unit> {
        if (failWrites) return AppResult.Error(DomainError.StorageError)
        if (entry.weightKg <= 0) return AppResult.Error(DomainError.BodyweightError.InvalidWeight)
        loggedEntries.add(entry)
        return AppResult.Success(Unit)
    }

    override suspend fun deleteEntry(id: String): AppResult<Unit> {
        deletedIds.add(id)
        return AppResult.Success(Unit)
    }

    override suspend fun updateEntry(entry: BodyweightEntry): AppResult<Unit> {
        if (failWrites) return AppResult.Error(DomainError.StorageError)
        updatedEntries += entry
        return AppResult.Success(Unit)
    }
}

private class FakeMeasurementRepository(
    initialData: MeasurementTrackingData = MeasurementTrackingData(emptyList(), emptyList()),
) : MeasurementRepository {
    private val data = MutableStateFlow(initialData)
    val createdDefinitions = mutableListOf<MeasurementDefinition>()
    val createAttempts = mutableListOf<MeasurementDefinition>()
    var createResult: AppResult<Unit> = AppResult.Success(Unit)
    val archivedIds = mutableListOf<String>()
    val savedCheckIns = mutableListOf<MeasurementCheckIn>()
    val savedAsUpdate = mutableListOf<Boolean>()
    val deletedCheckInIds = mutableListOf<String>()

    override fun observeTrackingData(): Flow<MeasurementTrackingData> = data
    override suspend fun createDefinition(definition: MeasurementDefinition): AppResult<Unit> {
        createAttempts += definition
        if (createResult is AppResult.Error) return createResult
        createdDefinitions += definition
        data.value = data.value.copy(definitions = data.value.definitions + definition)
        return AppResult.Success(Unit)
    }
    override suspend fun archiveDefinition(id: String): AppResult<Unit> {
        archivedIds += id
        data.value = data.value.copy(definitions = data.value.definitions.map {
            if (it.id == id) it.copy(isArchived = true) else it
        })
        return AppResult.Success(Unit)
    }
    override suspend fun saveCheckIn(checkIn: MeasurementCheckIn, isUpdate: Boolean): AppResult<Unit> {
        savedCheckIns += checkIn
        savedAsUpdate += isUpdate
        return AppResult.Success(Unit)
    }
    override suspend fun deleteCheckIn(id: String): AppResult<Unit> {
        deletedCheckInIds += id
        return AppResult.Success(Unit)
    }
}

private class FakeUserRepository(
    private val user: User? = null,
    private val failPreferenceUpdates: Boolean = false,
) : UserRepository {
    var savedPreferences: KineticPreferences? = null
    var preferenceUpdateCount: Int = 0

    override fun observeUser(): Flow<User?> = flowOf(user)
    override suspend fun getUser(): AppResult<User> = user?.let { AppResult.Success(it) }
        ?: AppResult.Error(DomainError.UserError.NotFound)
    override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)
    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> {
        preferenceUpdateCount += 1
        if (failPreferenceUpdates) return AppResult.Error(DomainError.UserError.NotFound)
        return user?.let {
            savedPreferences = preferences
            AppResult.Success(it.copy(preferences = preferences))
        }
            ?: AppResult.Error(DomainError.UserError.NotFound)
    }
}
