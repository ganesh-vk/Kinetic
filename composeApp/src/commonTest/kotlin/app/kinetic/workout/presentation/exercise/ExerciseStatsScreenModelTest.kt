package app.kinetic.workout.presentation.exercise

import app.kinetic.workout.domain.stats.ExerciseProgressionMetric
import app.kinetic.workout.domain.stats.TimeRangeFilter
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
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
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExerciseStatsScreenModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Test
    fun `record computation uses injected dispatcher and cancelled old exercise cannot publish`() = runTest {
        val work = ArrayDeque<Runnable>()
        val computation = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                work.addLast(block)
            }
        }
        val session = WorkoutSession(
            sessionId = "records", name = "Records", startedAt = Clock.System.now(),
            status = SessionStatus.COMPLETED,
            exercises = listOf(ExerciseInSession(exercise = testExercise, order = 0, sets = listOf(RecordedSet(reps = 5, weightKg = 50.0)))),
        )
        val model = ExerciseStatsScreenModel(
            createSessionUseCases(TestSessionRepository(listOf(session))),
            TestExerciseRepository(mapOf(testExercise.id to testExercise)),
            createUserUseCases(TestUserRepository()),
            computationDispatcher = computation,
        )
        model.loadStats(testExercise.id)
        runCurrent()
        assertEquals(1, work.size)
        assertTrue(model.state.value.isLoading)
        model.loadStats("missing")
        runCurrent()
        work.removeFirst().run()
        advanceUntilIdle()
        assertFalse(model.state.value.isLoading)
        assertNull(model.state.value.exercise)
        model.onDispose()
    }

    private val testExercise = Exercise(
        id = "bench-press",
        name = "Bench Press",
        primaryMuscleGroup = MuscleGroup.CHEST,
        secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS),
        category = ExerciseCategory.STRENGTH,
        equipment = setOf(Equipment.BARBELL),
        trackingType = ExerciseTrackingType.WEIGHT_REPS,
    )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loadStats populates exercise stats, defaults to Heaviest Weight, and calculates PRs`() = runTest {
        val completedSession = WorkoutSession(
            sessionId = "s1",
            name = "Chest Day",
            startedAt = Clock.System.now(),
            status = SessionStatus.COMPLETED,
            exercises = listOf(
                ExerciseInSession(
                    exercise = testExercise,
                    order = 0,
                    sets = listOf(
                        RecordedSet(reps = 8, weightKg = 60.0, setType = SetType.Warmup),
                        RecordedSet(reps = 5, weightKg = 100.0, setType = SetType.Normal),
                        RecordedSet(reps = 8, weightKg = 80.0, setType = SetType.Normal),
                    ),
                ),
            ),
        )

        val fakeExerciseRepo = TestExerciseRepository(mapOf(testExercise.id to testExercise))
        val fakeSessionRepo = TestSessionRepository(listOf(completedSession))
        val fakeUserRepo = TestUserRepository()

        val screenModel = ExerciseStatsScreenModel(
            sessionUseCases = createSessionUseCases(fakeSessionRepo),
            exerciseRepository = fakeExerciseRepo,
            userUseCases = createUserUseCases(fakeUserRepo),
            computationDispatcher = testDispatcher,
        )

        screenModel.loadStats(testExercise.id)
        advanceUntilIdle()

        val state = screenModel.state.value
        assertFalse(state.isLoading)
        assertEquals(testExercise.name, state.exercise?.name)
        assertEquals(ExerciseTab.SUMMARY, state.selectedTab)
        assertEquals(TimeRangeFilter.THREE_MONTHS, state.selectedTimeRange)
        assertEquals(ExerciseProgressionMetric.TOP_SET, state.selectedProgressionMetric)

        // Heaviest weight is 100.0 kg (warmup ignored)
        assertNotNull(state.personalRecord)
        assertEquals(100.0, state.personalRecord?.weightKg)
        assertEquals(5, state.personalRecord?.reps)

        // Best 1RM
        assertNotNull(state.bestOneRepMaxKg)

        // Best Set Volume: 80 * 8 = 640 kg (vs 100 * 5 = 500)
        assertEquals(640.0, state.bestSetVolumeKg)
        assertEquals(80.0, state.bestSetVolumeWeightKg)
        assertEquals(8, state.bestSetVolumeReps)

        // Total reps: 5 + 8 = 13 (warmup excluded)
        assertEquals(13L, state.totalReps)
        assertEquals(1, state.totalSessions)

        // Volume: 100 * 5 + 80 * 8 = 1140 kg (warmup 60 * 8 excluded)
        assertEquals(1140.0, state.totalVolume)
        assertEquals(1140.0, state.volumeHistory.last().volumeKg)
    }

    @Test
    fun `selectProgressionMetric updates selected metric and recomputes progression points`() = runTest {
        val completedSession = WorkoutSession(
            sessionId = "s1",
            name = "Push",
            startedAt = Clock.System.now(),
            status = SessionStatus.COMPLETED,
            exercises = listOf(
                ExerciseInSession(
                    exercise = testExercise,
                    order = 0,
                    sets = listOf(
                        RecordedSet(reps = 5, weightKg = 100.0, setType = SetType.Normal),
                    ),
                ),
            ),
        )

        val fakeExerciseRepo = TestExerciseRepository(mapOf(testExercise.id to testExercise))
        val fakeSessionRepo = TestSessionRepository(listOf(completedSession))
        val fakeUserRepo = TestUserRepository()

        val screenModel = ExerciseStatsScreenModel(
            sessionUseCases = createSessionUseCases(fakeSessionRepo),
            exerciseRepository = fakeExerciseRepo,
            userUseCases = createUserUseCases(fakeUserRepo),
            computationDispatcher = testDispatcher,
        )

        screenModel.loadStats(testExercise.id)
        advanceUntilIdle()

        assertEquals(ExerciseProgressionMetric.TOP_SET, screenModel.state.value.selectedProgressionMetric)
        assertEquals(100.0, screenModel.state.value.progressionPoints.single().valueKg)

        // Switch to TOTAL_REPS
        screenModel.selectProgressionMetric(ExerciseProgressionMetric.TOTAL_REPS)
        assertEquals(ExerciseProgressionMetric.TOTAL_REPS, screenModel.state.value.selectedProgressionMetric)
        assertEquals(5.0, screenModel.state.value.progressionPoints.single().valueKg)

        // Switch to TOTAL_VOLUME
        screenModel.selectProgressionMetric(ExerciseProgressionMetric.TOTAL_VOLUME)
        assertEquals(ExerciseProgressionMetric.TOTAL_VOLUME, screenModel.state.value.selectedProgressionMetric)
        assertEquals(500.0, screenModel.state.value.progressionPoints.single().valueKg)
    }

    @Test
    fun `selectTimeRange updates filter and resets selected point index`() = runTest {
        val fakeExerciseRepo = TestExerciseRepository(mapOf(testExercise.id to testExercise))
        val fakeSessionRepo = TestSessionRepository(emptyList())
        val fakeUserRepo = TestUserRepository()

        val screenModel = ExerciseStatsScreenModel(
            sessionUseCases = createSessionUseCases(fakeSessionRepo),
            exerciseRepository = fakeExerciseRepo,
            userUseCases = createUserUseCases(fakeUserRepo),
            computationDispatcher = testDispatcher,
        )

        screenModel.loadStats(testExercise.id)
        advanceUntilIdle()

        screenModel.selectPointIndex(2)
        assertEquals(2, screenModel.state.value.selectedPointIndex)

        screenModel.selectTimeRange(TimeRangeFilter.ALL_TIME)
        assertEquals(TimeRangeFilter.ALL_TIME, screenModel.state.value.selectedTimeRange)
        assertNull(screenModel.state.value.selectedPointIndex)
    }

    @Test
    fun `updateExercise persists changes and reloads stats`() = runTest {
        val fakeExerciseRepo = TestExerciseRepository(mapOf(testExercise.id to testExercise))
        val fakeSessionRepo = TestSessionRepository(emptyList())
        val fakeUserRepo = TestUserRepository()

        val screenModel = ExerciseStatsScreenModel(
            sessionUseCases = createSessionUseCases(fakeSessionRepo),
            exerciseRepository = fakeExerciseRepo,
            userUseCases = createUserUseCases(fakeUserRepo),
            computationDispatcher = testDispatcher,
        )

        screenModel.loadStats(testExercise.id)
        advanceUntilIdle()

        val updated = testExercise.copy(name = "Barbell Flat Bench Press")
        screenModel.updateExercise(updated)
        advanceUntilIdle()

        assertEquals("Barbell Flat Bench Press", screenModel.state.value.exercise?.name)
    }

    @Test
    fun `rejected tracking change explains why instead of asking to retry`() = runTest {
        val screenModel = ExerciseStatsScreenModel(
            sessionUseCases = createSessionUseCases(TestSessionRepository(emptyList())),
            exerciseRepository = TestExerciseRepository(
                mapOf(testExercise.id to testExercise),
                updateError = DomainError.ExerciseError.IncompatibleTrackingType,
            ),
            userUseCases = createUserUseCases(TestUserRepository()),
            computationDispatcher = testDispatcher,
        )
        screenModel.loadStats(testExercise.id)
        advanceUntilIdle()

        screenModel.updateExercise(testExercise.copy(trackingType = ExerciseTrackingType.DURATION))
        advanceUntilIdle()

        assertEquals("Tracking can't change after sets are logged.", screenModel.state.value.message)
    }

    @Test
    fun `total reps cannot overflow`() = runTest {
        val completedSession = WorkoutSession(
            sessionId = "s1",
            name = "Chest Day",
            startedAt = Clock.System.now(),
            status = SessionStatus.COMPLETED,
            exercises = listOf(
                ExerciseInSession(
                    exercise = testExercise,
                    order = 0,
                    sets = listOf(
                        RecordedSet(reps = Int.MAX_VALUE, weightKg = 1.0),
                        RecordedSet(reps = Int.MAX_VALUE, weightKg = 1.0),
                    ),
                ),
            ),
        )
        val screenModel = ExerciseStatsScreenModel(
            sessionUseCases = createSessionUseCases(TestSessionRepository(listOf(completedSession))),
            exerciseRepository = TestExerciseRepository(mapOf(testExercise.id to testExercise)),
            userUseCases = createUserUseCases(TestUserRepository()),
            computationDispatcher = testDispatcher,
        )

        screenModel.loadStats(testExercise.id)
        advanceUntilIdle()

        assertEquals(Int.MAX_VALUE.toLong() * 2L, screenModel.state.value.totalReps)
    }

    @Test
    fun `update failure remains visible and does not report success`() = runTest {
        val screenModel = ExerciseStatsScreenModel(
            sessionUseCases = createSessionUseCases(TestSessionRepository()),
            exerciseRepository = TestExerciseRepository(
                exercises = mapOf(testExercise.id to testExercise),
                updateError = DomainError.ExerciseError.NotFound,
            ),
            userUseCases = createUserUseCases(TestUserRepository()),
            computationDispatcher = testDispatcher,
        )
        var succeeded = false
        screenModel.loadStats(testExercise.id)
        advanceUntilIdle()

        screenModel.updateExercise(testExercise.copy(name = "Changed")) { succeeded = true }
        advanceUntilIdle()

        assertFalse(succeeded)
        assertTrue(screenModel.state.value.message?.contains("Could not update") == true)
    }

    private fun createSessionUseCases(repo: WorkoutSessionRepository): SessionUseCases = SessionUseCases(
        start = StartSessionUseCase(repo),
        logSet = LogSetUseCase(repo),
        complete = CompleteSessionUseCase(repo),
        getActive = GetActiveSessionUseCase(repo),
        getById = GetSessionByIdUseCase(repo),
        observeActive = ObserveActiveSessionUseCase(repo),
        getHistory = GetHistoryUseCase(repo),
        delete = DeleteSessionUseCase(repo),
        updateNotes = UpdateExerciseNotesUseCase(repo),
        update = UpdateSessionUseCase(repo),
    )

    private fun createUserUseCases(repo: UserRepository): UserUseCases = UserUseCases(
        getUser = GetUserUseCase(repo),
        observeUser = ObserveUserUseCase(repo),
        saveUser = SaveUserUseCase(repo),
        updatePreferences = UpdatePreferencesUseCase(repo),
    )
}

private class TestExerciseRepository(
    exercises: Map<String, Exercise> = emptyMap(),
    private val updateError: DomainError.ExerciseError? = null,
) : ExerciseRepository {
    private val store = exercises.toMutableMap()

    override fun getAllExercises(): Flow<List<Exercise>> = flowOf(store.values.toList())
    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        store[id]?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun searchExercises(query: String): List<Exercise> =
        store.values.filter { it.name.contains(query, ignoreCase = true) }
    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> {
        store[exercise.id] = exercise
        return AppResult.Success(Unit)
    }
    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> {
        updateError?.let { return AppResult.Error(it) }
        store[exercise.id] = exercise
        return AppResult.Success(Unit)
    }
    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> =
        AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> {
        store.remove(exercise.id)
        return AppResult.Success(Unit)
    }
}

private class TestUserRepository(
    private val user: User? = null,
) : UserRepository {
    private val userFlow = MutableStateFlow(user)

    override fun observeUser(): Flow<User?> = userFlow
    override suspend fun getUser(): AppResult<User> = userFlow.value?.let { AppResult.Success(it) }
        ?: AppResult.Error(DomainError.UserError.NotFound)
    override suspend fun saveUser(user: User): AppResult<User> {
        userFlow.value = user
        return AppResult.Success(user)
    }
    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> {
        val updated = userFlow.value?.copy(preferences = preferences) ?: return AppResult.Error(DomainError.UserError.NotFound)
        userFlow.value = updated
        return AppResult.Success(updated)
    }
}

private class TestSessionRepository(
    sessions: List<WorkoutSession> = emptyList(),
) : WorkoutSessionRepository {
    private val sessionsFlow = MutableStateFlow(sessions)

    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> =
        AppResult.Success(SessionImportResult(sessions.size, 0))
    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<WorkoutTemplate>,
    ): AppResult<SessionImportResult> = importCompletedSessions(sessions)
    override suspend fun getActiveSession(): WorkoutSession? = null
    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> =
        sessionsFlow.value.find { it.sessionId == sessionId }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.SessionError.NotFound)
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = sessionsFlow
    override suspend fun startSession(templateId: String?, name: String, description: String?, startedAt: Instant?, planId: String?): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun completeSession(sessionId: String, endedAt: Instant?): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession> =
        AppResult.Success(session)
    override suspend fun deleteSession(sessionId: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>): AppResult<Unit> =
        AppResult.Success(Unit)
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = null
}
