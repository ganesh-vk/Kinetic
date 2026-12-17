package app.kinetic.workout.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.BodyMeasurementValue
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition
import app.kinetic.workout.domain.model.MeasurementTrackingData
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.repository.BodyweightEntryRepository
import app.kinetic.workout.domain.repository.MeasurementRepository
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.bodyweight.DeleteBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.GetBodyweightHistoryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.LogBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.measurement.ArchiveMeasurementDefinitionUseCase
import app.kinetic.workout.domain.usecase.measurement.CreateMeasurementDefinitionUseCase
import app.kinetic.workout.domain.usecase.measurement.DeleteMeasurementCheckInUseCase
import app.kinetic.workout.domain.usecase.measurement.MeasurementUseCases
import app.kinetic.workout.domain.usecase.measurement.ObserveMeasurementsUseCase
import app.kinetic.workout.domain.usecase.measurement.SaveMeasurementCheckInUseCase
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import app.kinetic.workout.presentation.bodyweight.BodyweightScreenModel
import app.kinetic.workout.ui.screens.bodyweight.BodyweightScreen
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BodyweightTrackingPolishUiTest {
    @get:Rule val compose = createComposeRule()
    private var model: BodyweightScreenModel? = null
    private var photoFile: File? = null

    @After
    fun tearDown() {
        compose.runOnUiThread { model?.onDispose() }
        model = null
        photoFile?.delete()
        photoFile = null
    }

    @Test
    @Suppress("LongMethod") // Visible compact contract plus same-day edit and confirmed delete share one fixture.
    fun compactRowsShowDateAndWeightOnlyAndEditCorrectSameDayEntry() {
        val waist = MeasurementDefinition("waist", "Waist", true, false, 0)
        val weighted = MeasurementCheckIn(
            id = "same-day-weighted",
            recordedAt = Instant.parse("2026-02-01T12:00:00Z"),
            notes = "Weighted note",
            values = listOf(BodyMeasurementValue("waist", 80.0)),
            weightKg = 80.0,
            isEmptyStomach = true,
            photoUris = listOf("/missing/photo.jpg"),
        )
        val weightless = MeasurementCheckIn(
            id = "same-day-weightless",
            recordedAt = Instant.parse("2026-02-01T13:00:00Z"),
            notes = "Weightless note",
            values = listOf(BodyMeasurementValue("waist", 81.0)),
        )
        val legacy = BodyweightEntry("legacy-weighted", Instant.parse("2026-01-03T12:00:00Z"), 75.0, "Legacy note")
        val bodyweightRepo = PolishFakeBodyweightRepository(listOf(legacy))
        val measurementRepo = PolishFakeMeasurementRepository(
            MeasurementTrackingData(listOf(waist), listOf(weighted, weightless)),
        )
        val screenModel = setContent(bodyweightRepo, measurementRepo)
        compose.waitForState(screenModel) { it.checkIns.size == 3 }

        compose.onNodeWithText(formatDate(legacy.recordedAt)).performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText(formatDate(weighted.recordedAt)).assertCountEquals(2)
        compose.onNode(hasText("75 KG") and hasAnyAncestor(hasTestTag("body-check-in-legacy-weighted")))
            .performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("80 KG") and hasAnyAncestor(hasTestTag("body-check-in-same-day-weighted")))
            .assertIsDisplayed()
        compose.onNode(hasText("KG", substring = true) and hasAnyAncestor(hasTestTag("body-check-in-same-day-weightless")))
            .assertDoesNotExist()
        compose.onNodeWithText("Legacy note").assertDoesNotExist()
        compose.onNodeWithText("Weighted note").assertDoesNotExist()
        compose.onNodeWithText("Weightless note").assertDoesNotExist()
        compose.onNodeWithText("Empty stomach").assertDoesNotExist()
        compose.onNodeWithContentDescription("Progress photo").assertDoesNotExist()
        compose.onNode(hasText("Waist", substring = true)).assertDoesNotExist()
        compose.onNode(hasText("12:00", substring = true) and hasAnyAncestor(hasTestTag("body-check-in-same-day-weighted")))
            .assertDoesNotExist()

        compose.onNode(hasContentDescription("Edit check-in") and hasAnyAncestor(hasTestTag("body-check-in-same-day-weightless")))
            .performClick()
        compose.onNodeWithText("Edit check-in").assertIsDisplayed()
        compose.onNodeWithText("Weightless note").performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("same-day-weightless", screenModel.state.value.editingCheckInId)
            assertEquals("", screenModel.state.value.inputWeight)
            assertEquals("81", screenModel.state.value.measurementInputs.getValue("waist"))
        }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Edit check-in").assertDoesNotExist()

        compose.onNode(hasContentDescription("Delete check-in") and hasAnyAncestor(hasTestTag("body-check-in-legacy-weighted")))
            .performScrollTo().performClick()
        compose.onNodeWithText("Delete check-in?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Delete check-in?").assertDoesNotExist()
        assertTrue(bodyweightRepo.deletedIds.isEmpty())

        compose.onNode(hasContentDescription("Delete check-in") and hasAnyAncestor(hasTestTag("body-check-in-legacy-weighted")))
            .performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.waitForState(screenModel) { bodyweightRepo.deletedIds.contains("legacy-weighted") }
        compose.runOnIdle { assertTrue(measurementRepo.deletedCheckInIds.contains("legacy-weighted")) }
        compose.onNodeWithText("75 KG").assertDoesNotExist()
    }

    @Test
    fun editDialogPhotoRemainsPreviewable() {
        val photoPath = createPhotoFile()
        val checkIn = MeasurementCheckIn(
            id = "with-photo",
            recordedAt = Instant.parse("2026-02-01T12:00:00Z"),
            weightKg = 80.0,
            photoUris = listOf(photoPath),
        )
        val screenModel = setContent(
            PolishFakeBodyweightRepository(),
            PolishFakeMeasurementRepository(MeasurementTrackingData(emptyList(), listOf(checkIn))),
        )
        compose.waitForState(screenModel) { it.checkIns.size == 1 }
        compose.onNodeWithContentDescription("Progress photo").assertDoesNotExist()

        compose.onNode(hasContentDescription("Edit check-in") and hasAnyAncestor(hasTestTag("body-check-in-with-photo")))
            .performClick()
        compose.onNodeWithText("Edit check-in").assertIsDisplayed()
        compose.waitUntil(timeoutMillis = 5000) {
            compose.onAllNodesWithContentDescription("Draft photo").fetchSemanticsNodes().isNotEmpty()
        }
        // The thumbnail's top-right corner is occupied by the separate remove action.
        compose.onNodeWithContentDescription("Draft photo").performScrollTo().performTouchInput {
            click(Offset(width * 0.25f, height * 0.75f))
        }
        compose.waitUntil(timeoutMillis = 5000) {
            compose.onAllNodesWithContentDescription("Full photo preview").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Full photo preview").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithContentDescription("Full photo preview").assertDoesNotExist()
    }

    @Test
    fun weeklySummaryShowsLatestFiveWeeksCompactlyAndSwitchesStatistic() {
        val entries = weeklyEntries()
        val screenModel = setContent(
            PolishFakeBodyweightRepository(entries),
            PolishFakeMeasurementRepository(),
        )
        compose.waitForState(screenModel) { it.weeklyWeights.size == 6 }
        compose.onNodeWithText("Trends").performClick()
        compose.onNodeWithText("Weekly summary").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mean").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Median").assertIsNotSelected()

        val shownWeeks = entries.drop(1).map { weekStartText(it.recordedAt) }.distinct()
        shownWeeks.forEach { week ->
            compose.onAllNodesWithText(week).assertCountEquals(1)
            compose.onNodeWithText(week).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText(weekStartText(entries.first().recordedAt)).assertDoesNotExist()
        compose.onAllNodesWithText("Week of", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("entries", substring = true).assertCountEquals(0)

        val latestWeek = shownWeeks.last()
        val dateBounds = compose.onNodeWithText(latestWeek).getUnclippedBoundsInRoot()
        val weightBounds = compose.onNodeWithText("80.33 KG").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue(weightBounds.right > dateBounds.right)
        compose.onNodeWithText("74 KG").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Median").performScrollTo().performClick()
        compose.waitForState(screenModel) {
            it.bodyweightStatistic.name == "MEDIAN" && !it.isUpdatingStatistic
        }
        compose.onNodeWithText("Median").assertIsSelected()
        compose.onNodeWithText("Mean").assertIsNotSelected()
        compose.onNodeWithText("76 KG").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("80.33 KG").assertDoesNotExist()
    }

    @Test
    fun weeklySummaryShowsEmptyStateInTrends() {
        val screenModel = setContent(PolishFakeBodyweightRepository(), PolishFakeMeasurementRepository())
        compose.waitForState(screenModel) { !it.isLoading && it.weeklyWeights.isEmpty() }
        compose.onNodeWithText("Trends").performClick()
        compose.onNodeWithText("Weekly summary").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("No weekly trends yet").assertIsDisplayed()
        compose.onNodeWithText("Mean").assertIsSelected()
    }

    private fun weeklyEntries(): List<BodyweightEntry> = listOf(
        BodyweightEntry("2026-01-05", Instant.parse("2026-01-05T12:00:00Z"), 70.0),
        BodyweightEntry("2026-01-12", Instant.parse("2026-01-12T12:00:00Z"), 71.0),
        BodyweightEntry("2026-01-19", Instant.parse("2026-01-19T12:00:00Z"), 72.0),
        BodyweightEntry("2026-01-26", Instant.parse("2026-01-26T12:00:00Z"), 73.0),
        BodyweightEntry("2026-02-02", Instant.parse("2026-02-02T12:00:00Z"), 74.0),
        BodyweightEntry("2026-02-09-a", Instant.parse("2026-02-09T12:00:00Z"), 75.0),
        BodyweightEntry("2026-02-09-b", Instant.parse("2026-02-10T12:00:00Z"), 76.0),
        BodyweightEntry("2026-02-09-c", Instant.parse("2026-02-11T12:00:00Z"), 90.0),
    )

    @Test
    fun addMeasurementDialogButtonSubmitCreatesTrimmedDefinition() {
        val repo = PolishFakeMeasurementRepository()
        val screenModel = setContent(PolishFakeBodyweightRepository(), repo)
        compose.waitForState(screenModel) { !it.isLoading }
        openAddMeasurementDialog(screenModel)
        compose.onNodeWithText("Name").assertIsFocused()
        compose.onNodeWithText("Name").performTextInput("  Forearm  ")
        compose.onNodeWithText("Add").performClick()
        compose.waitForState(screenModel) { !it.showCustomMeasurementDialog }
        compose.runOnIdle {
            assertEquals(listOf("Forearm"), repo.createdDefinitions.map { it.name })
            assertEquals(1, repo.createAttempts.size)
        }
    }

    @Test
    fun addMeasurementDialogImeDoneSubmitsLikeButton() {
        val repo = PolishFakeMeasurementRepository()
        val screenModel = setContent(PolishFakeBodyweightRepository(), repo)
        compose.waitForState(screenModel) { !it.isLoading }
        openAddMeasurementDialog(screenModel)
        compose.onNodeWithText("Name").performTextInput("Upper arm")
        compose.onNodeWithText("Name").performImeAction()
        compose.waitForState(screenModel) { !it.showCustomMeasurementDialog }
        compose.runOnIdle {
            assertEquals(listOf("Upper arm"), repo.createdDefinitions.map { it.name })
        }
    }

    @Test
    fun addMeasurementDialogCancelDiscardsInputAndReopenStartsEmpty() {
        val repo = PolishFakeMeasurementRepository()
        val screenModel = setContent(PolishFakeBodyweightRepository(), repo)
        compose.waitForState(screenModel) { !it.isLoading }
        openAddMeasurementDialog(screenModel)
        compose.onNodeWithText("Name").performTextInput("Nope")
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForState(screenModel) { !it.showCustomMeasurementDialog }
        compose.runOnIdle { assertTrue(repo.createAttempts.isEmpty()) }

        compose.onNodeWithText("Add measurement").performScrollTo().performClick()
        compose.waitForState(screenModel) { it.showCustomMeasurementDialog }
        compose.runOnIdle {
            assertEquals("", screenModel.state.value.customMeasurementName)
            assertEquals(null, screenModel.state.value.customMeasurementError)
        }
        compose.onNodeWithText("Cancel").performClick()
    }

    @Test
    fun addMeasurementDialogPendingSaveDisablesControlsAndIgnoresRepeatDismiss() {
        val gate = CompletableDeferred<Unit>()
        val repo = PolishFakeMeasurementRepository().apply { createGate = gate }
        val screenModel = setContent(PolishFakeBodyweightRepository(), repo)
        compose.waitForState(screenModel) { !it.isLoading }
        openAddMeasurementDialog(screenModel)
        compose.onNodeWithText("Name").performTextInput("Gated")
        compose.onNodeWithText("Add").performClick()
        compose.waitForState(screenModel) { it.isSavingDefinition }
        compose.onNodeWithText("Name").assertIsNotEnabled()
        compose.onNodeWithText("Add").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertIsNotEnabled()
        compose.runOnIdle {
            screenModel.createCustomMeasurement()
            screenModel.hideCustomMeasurementDialog()
            assertEquals(1, repo.createAttempts.size)
            assertTrue(screenModel.state.value.showCustomMeasurementDialog)
            assertEquals("Gated", screenModel.state.value.customMeasurementName)
        }
        gate.complete(Unit)
        compose.waitForState(screenModel) { !it.showCustomMeasurementDialog }
        compose.runOnIdle {
            assertEquals(listOf("Gated"), repo.createdDefinitions.map { it.name })
        }
    }

    @Test
    fun addMeasurementDialogDuplicateErrorIsDistinctAndRetainsDraft() {
        val waist = MeasurementDefinition("waist", "Waist", true, false, 0)
        val repo = PolishFakeMeasurementRepository(
            MeasurementTrackingData(listOf(waist), emptyList()),
        ).apply { createResult = AppResult.Error(DomainError.MeasurementError.DuplicateDefinition) }
        val screenModel = setContent(PolishFakeBodyweightRepository(), repo)
        compose.waitForState(screenModel) { !it.isLoading }
        openAddMeasurementDialog(screenModel)
        compose.onNodeWithText("Name").performTextInput("Waist")
        compose.onNodeWithText("Add").performClick()
        compose.waitForState(screenModel) {
            !it.isSavingDefinition && it.customMeasurementError == "Use a unique measurement name"
        }
        compose.onNodeWithText("Use a unique measurement name").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(screenModel.state.value.showCustomMeasurementDialog)
            assertEquals("Waist", screenModel.state.value.customMeasurementName)
            assertTrue(repo.createdDefinitions.isEmpty())
        }
        compose.onNodeWithText("Cancel").performClick()
    }

    @Test
    fun addMeasurementDialogStorageErrorIsRetryableWithRetainedDraft() {
        val repo = PolishFakeMeasurementRepository().apply {
            createResult = AppResult.Error(DomainError.StorageError)
        }
        val screenModel = setContent(PolishFakeBodyweightRepository(), repo)
        compose.waitForState(screenModel) { !it.isLoading }
        openAddMeasurementDialog(screenModel)
        compose.onNodeWithText("Name").performTextInput("Forearm")
        compose.onNodeWithText("Add").performClick()
        compose.waitForState(screenModel) {
            !it.isSavingDefinition && it.customMeasurementError == "Could not save measurement. Try again."
        }
        compose.onNodeWithText("Could not save measurement. Try again.").assertIsDisplayed()

        repo.createResult = AppResult.Success(Unit)
        compose.onNodeWithText("Add").performClick()
        compose.waitForState(screenModel) { !it.showCustomMeasurementDialog }
        compose.runOnIdle {
            assertEquals(2, repo.createAttempts.size)
            assertEquals(listOf("Forearm"), repo.createdDefinitions.map { it.name })
        }
    }

    private fun openAddMeasurementDialog(screenModel: BodyweightScreenModel) {
        compose.onNodeWithText("Trends").performClick()
        compose.onNodeWithText("Add measurement").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForState(screenModel) { it.showCustomMeasurementDialog }
        compose.onNodeWithText("Name").assertIsDisplayed()
    }

    private fun setContent(
        bodyweightRepo: PolishFakeBodyweightRepository,
        measurementRepo: PolishFakeMeasurementRepository,
        userRepo: PolishFakeUserRepository = PolishFakeUserRepository(testUser()),
    ): BodyweightScreenModel {
        val screenModel = BodyweightScreenModel(
            bodyweightUseCases = BodyweightUseCases(
                LogBodyweightEntryUseCase(bodyweightRepo),
                GetBodyweightHistoryUseCase(bodyweightRepo),
                DeleteBodyweightEntryUseCase(bodyweightRepo),
            ),
            userUseCases = UserUseCases(
                GetUserUseCase(userRepo),
                ObserveUserUseCase(userRepo),
                SaveUserUseCase(userRepo),
                UpdatePreferencesUseCase(userRepo),
            ),
            measurementUseCases = MeasurementUseCases(
                ObserveMeasurementsUseCase(measurementRepo),
                CreateMeasurementDefinitionUseCase(measurementRepo),
                ArchiveMeasurementDefinitionUseCase(measurementRepo),
                SaveMeasurementCheckInUseCase(measurementRepo),
                DeleteMeasurementCheckInUseCase(measurementRepo),
            ),
        )
        model = screenModel
        compose.setContent {
            MaterialTheme {
                BodyweightScreen(screenModel = screenModel, onBack = {})
            }
        }
        return screenModel
    }

    private fun createPhotoFile(): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "bodyweight-polish-photo-${System.nanoTime()}.jpg")
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        photoFile = file
        return file.absolutePath
    }

    private fun formatDate(instant: Instant): String =
        formatDate(instant.toLocalDateTime(TimeZone.currentSystemDefault()).date)

    private fun formatDate(date: kotlinx.datetime.LocalDate): String {
        val day = date.dayOfMonth.toString().padStart(2, '0')
        val month = date.monthNumber.toString().padStart(2, '0')
        val year = (date.year % 100).toString().padStart(2, '0')
        return "$day/$month/$year"
    }

    private fun weekStartText(instant: Instant): String {
        val localDate = instant.toLocalDateTime(TimeZone.currentSystemDefault()).date
        return formatDate(localDate.minus(localDate.dayOfWeek.ordinal, DateTimeUnit.DAY))
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.waitForState(
    screenModel: BodyweightScreenModel,
    condition: (app.kinetic.workout.presentation.bodyweight.BodyweightUiState) -> Boolean,
) {
    waitUntil(timeoutMillis = 5000) {
        val state = screenModel.state.value
        !state.isLoading && condition(state)
    }
}

private fun testUser(preferences: KineticPreferences = KineticPreferences()): User = User(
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

private class PolishFakeBodyweightRepository(
    initialEntries: List<BodyweightEntry> = emptyList(),
) : BodyweightEntryRepository {
    private val entries = MutableStateFlow(initialEntries)
    val deletedIds = mutableListOf<String>()

    override fun observeHistory(): Flow<List<BodyweightEntry>> = entries

    override suspend fun logEntry(entry: BodyweightEntry): AppResult<Unit> {
        entries.value = entries.value.filterNot { it.id == entry.id } + entry
        return AppResult.Success(Unit)
    }

    override suspend fun updateEntry(entry: BodyweightEntry): AppResult<Unit> {
        entries.value = entries.value.map { if (it.id == entry.id) entry else it }
        return AppResult.Success(Unit)
    }

    override suspend fun deleteEntry(id: String): AppResult<Unit> {
        deletedIds += id
        entries.value = entries.value.filterNot { it.id == id }
        return AppResult.Success(Unit)
    }
}

private class PolishFakeMeasurementRepository(
    initialData: MeasurementTrackingData = MeasurementTrackingData(emptyList(), emptyList()),
) : MeasurementRepository {
    private val data = MutableStateFlow(initialData)
    val createdDefinitions = mutableListOf<MeasurementDefinition>()
    val createAttempts = mutableListOf<MeasurementDefinition>()
    var createResult: AppResult<Unit> = AppResult.Success(Unit)
    var createGate: CompletableDeferred<Unit>? = null
    val deletedCheckInIds = mutableListOf<String>()

    override fun observeTrackingData(): Flow<MeasurementTrackingData> = data

    override suspend fun createDefinition(definition: MeasurementDefinition): AppResult<Unit> {
        createAttempts += definition
        createGate?.await()
        if (createResult is AppResult.Error) return createResult
        createdDefinitions += definition
        data.value = data.value.copy(definitions = data.value.definitions + definition)
        return AppResult.Success(Unit)
    }

    override suspend fun archiveDefinition(id: String): AppResult<Unit> {
        data.value = data.value.copy(
            definitions = data.value.definitions.map { if (it.id == id) it.copy(isArchived = true) else it },
        )
        return AppResult.Success(Unit)
    }

    override suspend fun saveCheckIn(checkIn: MeasurementCheckIn, isUpdate: Boolean): AppResult<Unit> {
        data.value = data.value.copy(
            checkIns = data.value.checkIns.filterNot { it.id == checkIn.id } + checkIn,
        )
        return AppResult.Success(Unit)
    }

    override suspend fun deleteCheckIn(id: String): AppResult<Unit> {
        deletedCheckInIds += id
        data.value = data.value.copy(checkIns = data.value.checkIns.filterNot { it.id == id })
        return AppResult.Success(Unit)
    }
}

private class PolishFakeUserRepository(
    private val user: User? = null,
) : UserRepository {
    override fun observeUser(): Flow<User?> = flowOf(user)

    override suspend fun getUser(): AppResult<User> = user?.let { AppResult.Success(it) }
        ?: AppResult.Error(DomainError.UserError.NotFound)

    override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)

    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> =
        user?.let { AppResult.Success(it.copy(preferences = preferences)) }
            ?: AppResult.Error(DomainError.UserError.NotFound)
}
