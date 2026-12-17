package app.kinetic.workout.presentation.workout

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.plan.CreatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.DeletePlanUseCase
import app.kinetic.workout.domain.usecase.plan.GetAllPlansUseCase
import app.kinetic.workout.domain.usecase.plan.GetPlanByIdUseCase
import app.kinetic.workout.domain.usecase.plan.UpdatePlanUseCase
import app.kinetic.workout.domain.usecase.session.CompleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.DeleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetHistoryUseCase
import app.kinetic.workout.domain.usecase.session.GetSessionByIdUseCase
import app.kinetic.workout.domain.usecase.session.LogSetUseCase
import app.kinetic.workout.domain.usecase.session.ObserveActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.StartSessionUseCase
import app.kinetic.workout.domain.usecase.session.UpdateExerciseNotesUseCase
import app.kinetic.workout.domain.usecase.session.UpdateSessionUseCase
import app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutSummaryScreenModelTest {
    private val press = Exercise("press", "Press")
    private val plan = WorkoutPlan(
        id = "plan",
        name = "Block",
        days = listOf(WorkoutPlanDay(1, template = WorkoutTemplate("upper", "Upper"))),
        durationWeeks = 4,
        blockStartedOn = LocalDate(2026, 1, 1),
        deloadWeeks = setOf(2),
        createdAt = Instant.parse("2025-12-01T00:00:00Z"),
    )
    private val training = session("training", day = 0, weightKg = 100.0)
    private val deload = session("deload", day = 7, weightKg = 60.0)
    private val current = session("current", day = 14, weightKg = 110.0)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a deload recap is tagged and has no comparisons`() = runTest {
        val state = summaryOf(deload)

        assertTrue(state.isDeload)
        assertNull(state.previousWorkoutAt)
        assertNull(state.volumeChangePercent)
        assertNull(state.volumeChangeKg)
        assertNull(state.exerciseComparisons.single().previousVolumeKg)
    }

    @Test
    fun `a training recap after a deload compares with the last training workout`() = runTest {
        val state = summaryOf(current)

        assertFalse(state.isDeload)
        assertEquals(training.startedAt, state.previousWorkoutAt)
        assertEquals(80.0, state.volumeChangeKg)
        assertEquals(800.0, state.exerciseComparisons.single().previousVolumeKg)
    }

    @Test
    fun `recap totals and comparisons exclude warmup sets`() = runTest {
        fun withWarmup(session: WorkoutSession) = session.copy(
            planId = null,
            exercises = session.exercises.map {
                it.copy(sets = listOf(RecordedSet(0, SetType.Warmup, reps = 10, weightKg = 40.0)) + it.sets)
            },
        )
        val previous = withWarmup(training)
        val recap = withWarmup(current)

        val state = summaryOf(recap, history = listOf(recap, previous))

        assertEquals(880.0, state.totalVolume)
        assertEquals(1, state.totalSets)
        assertEquals(1, state.completedSets)
        assertEquals(80.0, state.volumeChangeKg)
        assertEquals(1, state.exerciseComparisons.single().currentSets)
        assertEquals(1, state.exerciseComparisons.single().previousSets)
        assertEquals(880.0, state.exerciseComparisons.single().currentVolumeKg)
        assertEquals(800.0, state.exerciseComparisons.single().previousVolumeKg)
    }

    private suspend fun TestScope.summaryOf(
        session: WorkoutSession,
        history: List<WorkoutSession> = listOf(current, deload, training),
    ): WorkoutSummaryUiState {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = WorkoutSummaryScreenModel(
            computationDispatcher = StandardTestDispatcher(testScheduler),
            sessionUseCases = sessionUseCases(SummarySessionRepository(history)),
            templateUseCases = templateUseCases(SummaryTemplateRepository()),
            userUseCases = userUseCases(SummaryUserRepository()),
            planUseCases = planUseCases(SummaryPlanRepository(listOf(plan))),
            timeZone = { TimeZone.UTC },
        )
        model.loadSummary(session.sessionId)
        advanceUntilIdle()
        return model.state.value.also { model.onDispose() }
    }

    private fun session(id: String, day: Int, weightKg: Double) = WorkoutSession(
        sessionId = id,
        templateId = "upper",
        planId = plan.id,
        name = "Upper",
        startedAt = Instant.parse("2026-01-01T12:00:00Z") + day.days,
        status = SessionStatus.COMPLETED,
        exercises = listOf(
            ExerciseInSession(exercise = press, order = 0, sets = listOf(RecordedSet(1, reps = 8, weightKg = weightKg))),
        ),
    )

    private fun sessionUseCases(repository: WorkoutSessionRepository) = SessionUseCases(
        start = StartSessionUseCase(repository),
        logSet = LogSetUseCase(repository),
        complete = CompleteSessionUseCase(repository),
        getActive = GetActiveSessionUseCase(repository),
        getById = GetSessionByIdUseCase(repository),
        observeActive = ObserveActiveSessionUseCase(repository),
        getHistory = GetHistoryUseCase(repository),
        delete = DeleteSessionUseCase(repository),
        updateNotes = UpdateExerciseNotesUseCase(repository),
        update = UpdateSessionUseCase(repository),
    )

    private fun templateUseCases(repository: WorkoutTemplateRepository) = TemplateUseCases(
        getAll = GetAllTemplatesUseCase(repository),
        getById = GetTemplateByIdUseCase(repository),
        create = CreateTemplateUseCase(repository),
        update = UpdateTemplateUseCase(repository),
        delete = DeleteTemplateUseCase(repository),
    )

    private fun userUseCases(repository: UserRepository) = UserUseCases(
        getUser = GetUserUseCase(repository),
        observeUser = ObserveUserUseCase(repository),
        saveUser = SaveUserUseCase(repository),
        updatePreferences = UpdatePreferencesUseCase(repository),
    )

    private fun planUseCases(repository: WorkoutPlanRepository) = PlanUseCases(
        getAll = GetAllPlansUseCase(repository),
        getById = GetPlanByIdUseCase(repository),
        create = CreatePlanUseCase(repository),
        update = UpdatePlanUseCase(repository),
        delete = DeletePlanUseCase(repository),
    )
}

private class SummarySessionRepository(private val history: List<WorkoutSession>) : WorkoutSessionRepository {
    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> =
        history.firstOrNull { it.sessionId == sessionId }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.SessionError.NotFound)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = flowOf(history)
    override suspend fun getActiveSession(): WorkoutSession? = null
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override suspend fun startSession(templateId: String?, name: String, description: String?, startedAt: Instant?, planId: String?) =
        TODO()
    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet) = TODO()
    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int) = TODO()
    override suspend fun completeSession(sessionId: String, endedAt: Instant?) = TODO()
    override suspend fun updateSession(session: WorkoutSession) = TODO()
    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> = TODO()
    override suspend fun importCompletedSessionsAndTemplates(sessions: List<WorkoutSession>, templates: List<WorkoutTemplate>) = TODO()
    override suspend fun deleteSession(sessionId: String) = TODO()
    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int) = TODO()
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String) = TODO()
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>) = TODO()
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?) = TODO()
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = null
}

private class SummaryTemplateRepository : WorkoutTemplateRepository {
    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = flowOf(emptyList())
    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> = AppResult.Error(DomainError.TemplateError.NotFound)
    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun deleteTemplate(id: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class SummaryUserRepository : UserRepository {
    override fun observeUser(): Flow<User?> = flowOf(null)
    override suspend fun getUser(): AppResult<User> = AppResult.Error(DomainError.UserError.NotFound)
    override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)
    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> =
        AppResult.Error(DomainError.UserError.NotFound)
}

private class SummaryPlanRepository(private val plans: List<WorkoutPlan>) : WorkoutPlanRepository {
    override fun getAllPlans(): Flow<List<WorkoutPlan>> = flowOf(plans)
    override suspend fun getPlanById(id: String): AppResult<WorkoutPlan> =
        plans.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.PlanError.NotFound)
    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun deletePlan(id: String): AppResult<Unit> = AppResult.Success(Unit)
}
