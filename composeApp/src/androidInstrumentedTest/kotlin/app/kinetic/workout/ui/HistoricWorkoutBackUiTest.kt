package app.kinetic.workout.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.session.StartSessionUseCase
import app.kinetic.workout.domain.usecase.session.LogSetUseCase
import app.kinetic.workout.domain.usecase.session.CompleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetSessionByIdUseCase
import app.kinetic.workout.domain.usecase.session.ObserveActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetHistoryUseCase
import app.kinetic.workout.domain.usecase.session.DeleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.UpdateExerciseNotesUseCase
import app.kinetic.workout.domain.usecase.session.UpdateSessionUseCase
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import app.kinetic.workout.presentation.history.HistoricWorkoutEditorScreenModel
import app.kinetic.workout.ui.screens.history.HistoricWorkoutEditorScreen
import app.kinetic.workout.ui.screens.history.HistoricExerciseReorderScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoricWorkoutBackUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var model: HistoricWorkoutEditorScreenModel? = null
    private var backCount = 0
    private var repository: UiSessionRepository? = null
    private var exercises: UiExerciseRepository? = null
    private var templates: UiTemplateRepository? = null
    private val bench = Exercise("history-ui-bench", "Bench")
    private val sessionId = mutableStateOf<String?>("historic-ui")
    private val showReorder = mutableStateOf(false)

    @Before fun setUp() {
        val session = WorkoutSession("historic-ui", name = "Original", startedAt = NOW,
            endedAt = NOW + 60.seconds, status = SessionStatus.COMPLETED,
            exercises = listOf(ExerciseInSession(exercise = bench, order = 0,
                sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 50.0)))))
        val sessionRepo = UiSessionRepository(session)
        repository = sessionRepo
        val exerciseRepo = UiExerciseRepository(bench)
        exercises = exerciseRepo
        val templateRepo = UiTemplateRepository(exerciseRepo)
        templates = templateRepo
        val userRepo = UiUserRepository()
        model = HistoricWorkoutEditorScreenModel(
            SessionUseCases(StartSessionUseCase(sessionRepo), LogSetUseCase(sessionRepo),
                CompleteSessionUseCase(sessionRepo), GetActiveSessionUseCase(sessionRepo),
                GetSessionByIdUseCase(sessionRepo), ObserveActiveSessionUseCase(sessionRepo),
                GetHistoryUseCase(sessionRepo), DeleteSessionUseCase(sessionRepo),
                UpdateExerciseNotesUseCase(sessionRepo), UpdateSessionUseCase(sessionRepo)),
            sessionRepo,
            exerciseRepo,
            UserUseCases(GetUserUseCase(userRepo), ObserveUserUseCase(userRepo),
                SaveUserUseCase(userRepo), UpdatePreferencesUseCase(userRepo)),
            TemplateUseCases(GetAllTemplatesUseCase(templateRepo), GetTemplateByIdUseCase(templateRepo),
                CreateTemplateUseCase(templateRepo), UpdateTemplateUseCase(templateRepo), DeleteTemplateUseCase(templateRepo)),
        )
        compose.setContent { MaterialTheme {
            if (showReorder.value) {
                HistoricExerciseReorderScreen(model!!.state.collectAsState().value, model!!,
                    onBack = { showReorder.value = false })
            } else {
                HistoricWorkoutEditorScreen(model!!, sessionId.value, onBack = { backCount++ },
                    onNavigateToExerciseReorder = { showReorder.value = true })
            }
        } }
        compose.waitUntil(5000) { model!!.state.value.session != null && !model!!.state.value.isLoading }
    }

    @After fun tearDown() { model?.onDispose() }

    @Test fun cleanToolbarBackAndRevertedSystemBackLeaveWithoutDialog() {
        compose.onNodeWithText("Save changes").assertIsDisplayed()
        compose.onNodeWithTag("history-editor-list").performScrollToNode(hasText("Save as template"))
        compose.onNodeWithText("Save as template").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle { assertEquals(1, backCount) }
        assertTrue(compose.onAllNodesWithText("Save changes?").fetchSemanticsNodes().isEmpty())
        compose.runOnIdle { model!!.updateSessionName("Edit"); model!!.updateSessionName("Original") }
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.runOnIdle { assertEquals(2, backCount); assertTrue(!model!!.state.value.isDirty) }
        assertTrue(compose.onAllNodesWithText("Save changes?").fetchSemanticsNodes().isEmpty())
    }

    @Test fun dirtyToolbarBackKeepEditingThenSystemBackDiscardDoesNotWrite() {
        compose.runOnIdle {
            model!!.updateSessionName("Unsaved")
            model!!.updateExercise(bench.copy(name = "Draft bench"))
        }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Save changes?").assertIsDisplayed()
        compose.onNodeWithText("Save").assertHasClickAction()
        compose.onNodeWithText("Discard").assertHasClickAction()
        compose.onNodeWithText("Cancel").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(0, backCount); assertTrue(model!!.state.value.isDirty) }
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText("Save changes?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        // Gesture navigation dispatches through the same activity Back dispatcher.
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.onNodeWithText("Save changes?").assertIsDisplayed()
        compose.onNodeWithText("Discard").performClick()
        compose.runOnIdle {
            assertEquals(1, backCount)
            assertTrue(!model!!.state.value.isDirty)
            assertEquals("Original", model!!.state.value.session!!.name)
        }
        val saved = repository!!.persisted
        assertEquals("Original", saved.name)
        assertEquals("Bench", exercises!!.persisted.name)
    }

    @Test fun saveActionIsInToolbarAndTemplateActionIsAtBottom() {
        compose.onNodeWithText("Save changes").assertIsDisplayed()
        compose.onNodeWithTag("history-editor-list").performScrollToNode(hasText("Save as template"))
        compose.onNodeWithText("Save as template").assertIsDisplayed().performClick()
        compose.onAllNodesWithText("Save as template").assertCountEquals(2)
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { model!!.updateSessionName("Saved") }
        compose.onNodeWithText("Save changes").performClick()
        compose.waitUntil(5000) { model!!.state.value.isSaved }
        assertEquals("Saved", repository!!.persisted.name)
    }

    @Test fun exitSaveFailureKeepsDraftAndAllowsRetry() {
        compose.runOnIdle {
            repository!!.saveError = DomainError.StorageError
            model!!.updateSessionName("Retry me")
        }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5000) { !model!!.state.value.isSaving && model!!.state.value.error != null }
        compose.onNodeWithText("Failed to save changes").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0, backCount)
            assertTrue(model!!.state.value.isDirty)
            assertEquals("Original", repository!!.persisted.name)
            repository!!.saveError = null
        }
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5000) { backCount == 1 }
        assertEquals("Retry me", repository!!.persisted.name)
    }

    @Test fun newWorkoutBackDiscardAndDuplicateReorderRemainUnwritten() {
        compose.runOnIdle { sessionId.value = null }
        compose.waitUntil(5000) { model!!.state.value.isNew }
        compose.onNodeWithText("Save workout").assertIsDisplayed()
        compose.runOnIdle { model!!.addExercise(bench); model!!.addExercise(bench) }
        compose.onNodeWithContentDescription("Reorder exercises").performClick()
        compose.onAllNodesWithText("Bench").assertCountEquals(2)
        compose.runOnIdle {
            val ids = model!!.state.value.session!!.exercises.map { it.sessionExerciseId }
            model!!.reorderExercises(ids.reversed())
            assertEquals(ids.reversed(), model!!.state.value.session!!.exercises.map { it.sessionExerciseId })
        }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Save workout").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(model!!.state.value.isDirty)
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.onNodeWithText("Save changes?").assertIsDisplayed()
        compose.onNodeWithText("Discard").performClick()
        compose.runOnIdle {
            assertEquals(1, backCount)
            assertTrue(model!!.state.value.session!!.exercises.isEmpty())
            assertEquals("Original", repository!!.persisted.name)
        }
    }

    @Test fun templateWithNewExerciseRetriesIndependentlyThenSurvivesDiscard() {
        val created = Exercise("history-ui-created", "Created exercise")
        compose.runOnIdle {
            templates!!.createError = DomainError.StorageError
            model!!.createExercise(created)
            model!!.updateSessionName("Unsaved workout")
            model!!.updateExercise(bench.copy(name = "Unsaved catalog edit"))
        }
        compose.onNodeWithTag("history-editor-list").performScrollToNode(hasText("Save as template"))
        compose.onNodeWithText("Save as template").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Failed to save template").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(templates!!.savedTemplates.isEmpty())
            assertTrue(exercises!!.catalog.value.none { it.id == created.id })
            assertTrue(model!!.state.value.isDirty)
            assertEquals(0, backCount)
            templates!!.createError = null
        }
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5000) { model!!.state.value.templateSaveMessage != null }
        compose.runOnIdle {
            assertEquals(1, templates!!.savedTemplates.size)
            assertEquals(created, exercises!!.catalog.value.first { it.id == created.id })
            assertEquals("Original", repository!!.persisted.name)
            assertEquals("Bench", exercises!!.persisted.name)
            assertTrue(model!!.state.value.isDirty && !model!!.state.value.isSaved)
            assertEquals(0, backCount)
        }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard").performClick()
        compose.runOnIdle {
            assertEquals(1, backCount)
            assertEquals("Original", model!!.state.value.session!!.name)
            assertEquals(1, templates!!.savedTemplates.size)
            assertEquals(created, exercises!!.catalog.value.first { it.id == created.id })
            assertEquals(created, model!!.state.value.availableExercises.first { it.id == created.id })
            assertEquals("Original", repository!!.persisted.name)
        }
    }

    private companion object { val NOW = Instant.parse("2026-10-03T08:00:00Z") }
}

private class UiSessionRepository(var persisted: WorkoutSession) : WorkoutSessionRepository {
    var saveError: DomainError? = null
    override suspend fun getActiveSession(): WorkoutSession? = null
    override suspend fun getSessionById(sessionId: String) = AppResult.Success(persisted)
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = flowOf(listOf(persisted))
    override suspend fun startSession(templateId: String?, name: String, description: String?,
        startedAt: Instant?, planId: String?) = AppResult.Success(persisted)
    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet) = AppResult.Success(persisted)
    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int) = AppResult.Success(persisted)
    override suspend fun completeSession(sessionId: String, endedAt: Instant?) = AppResult.Success(persisted)
    override suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession> =
        AppResult.Success(session).also { persisted = session }
    override suspend fun saveHistoricDraft(session: WorkoutSession, originalExercises: Map<String, Exercise?>,
        editedExercises: Map<String, Exercise>, isNew: Boolean): AppResult<WorkoutSession> =
        saveError?.let { AppResult.Error(it) } ?: updateSession(session)
    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>) = AppResult.Success(SessionImportResult(0, 0))
    override suspend fun importCompletedSessionsAndTemplates(sessions: List<WorkoutSession>, templates: List<WorkoutTemplate>) =
        AppResult.Success(SessionImportResult(0, 0))
    override suspend fun deleteSession(sessionId: String) = AppResult.Success(Unit)
    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int) = AppResult.Success(persisted)
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String) = AppResult.Success(persisted)
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>) = AppResult.Success(Unit)
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?) = AppResult.Success(persisted)
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = null
}

private class UiExerciseRepository(val persisted: Exercise) : ExerciseRepository {
    val catalog = MutableStateFlow(listOf(persisted))
    override fun getAllExercises(): Flow<List<Exercise>> = catalog
    override suspend fun getExerciseById(id: String): AppResult<Exercise> = AppResult.Success(persisted)
    override suspend fun searchExercises(query: String): List<Exercise> = emptyList()
    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> = error("must remain draft")
    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> = error("must remain draft")
    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> =
        AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> = error("unused")
}

private class UiTemplateRepository(private val exercises: UiExerciseRepository) : WorkoutTemplateRepository {
    var createError: DomainError? = null
    val savedTemplates = mutableListOf<WorkoutTemplate>()
    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = flowOf(emptyList())
    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> = AppResult.Error(DomainError.TemplateError.NotFound)
    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> =
        createError?.let { AppResult.Error(it) } ?: AppResult.Success(Unit).also { savedTemplates += template }
    override suspend fun createTemplateWithNewExercises(template: WorkoutTemplate, newExercises: Map<String, Exercise>): AppResult<Unit> {
        createError?.let { return AppResult.Error(it) }
        exercises.catalog.value = exercises.catalog.value + newExercises.values
        return createTemplate(template)
    }
    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun deleteTemplate(id: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class UiUserRepository : UserRepository {
    override fun observeUser(): Flow<User?> = flowOf(null)
    override suspend fun getUser(): AppResult<User> = AppResult.Error(DomainError.UserError.NotFound)
    override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)
    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> =
        AppResult.Error(DomainError.UserError.NotFound)
}
