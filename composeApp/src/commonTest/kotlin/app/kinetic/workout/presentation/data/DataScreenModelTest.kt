package app.kinetic.workout.presentation.data

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.AnalyticsCacheDao
import app.kinetic.workout.data.local.entity.AnalyticsCacheEntity
import app.kinetic.workout.data.repository.AnalyticsCacheRepositoryImpl
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.presentation.exercise.ExerciseProgressionMetric
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.AnalyticsCacheRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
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
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DataScreenModelTest {
    @Test
    fun `local midnight promotes December through January fifth and restores January within the cached week`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var now = Instant.parse("2027-01-01T07:59:59Z")
        val december = ReportMonth(2026, Month.DECEMBER)
        val january = ReportMonth(2027, Month.JANUARY)
        val workout = completedSession("dec", "t", "Workout", 20.0, Instant.parse("2026-12-27T12:00:00Z"))
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(workout))),
            userUseCases = emptyUserUseCases(MutableStateFlow<User?>(testUser(FirstDayOfWeek.MONDAY))),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            now = { now },
            timeZone = { TimeZone.of("America/Los_Angeles") },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        try {
            advanceUntilIdle()
            assertEquals(false, model.state.value.promoteReport)
            assertEquals(1000L, model.millisUntilTomorrow())
            now = Instant.parse("2027-01-01T08:00:00Z")
            model.refreshForCurrentDate()
            advanceUntilIdle()
            assertTrue(model.state.value.promoteReport)
            assertEquals(december, model.state.value.monthlyReport?.month)
            assertEquals(1, model.state.value.monthlyReport?.workoutCount)
            assertEquals(january, model.state.value.monthlyReport?.rolling12Months?.last()?.month)
            assertEquals(january.start(), model.state.value.planAdherence?.period?.startDate)

            model.nextReportMonth()
            advanceUntilIdle()
            now = Instant.parse("2027-01-06T07:59:59Z")
            model.refreshForCurrentDate(browsingReport = true)
            advanceUntilIdle()
            assertEquals(january, model.state.value.monthlyReport?.month)
            assertEquals(december, model.state.value.overviewMonth)
            model.refreshForCurrentDate()
            assertEquals(december, model.state.value.reportMonth)
            advanceUntilIdle()
            assertTrue(model.state.value.promoteReport)
            assertEquals(december, model.state.value.monthlyReport?.month)

            now = Instant.parse("2027-01-06T08:00:00Z")
            model.refreshForCurrentDate()
            advanceUntilIdle()
            assertEquals(false, model.state.value.promoteReport)
            assertEquals(january, model.state.value.monthlyReport?.month)
            assertEquals(0, model.state.value.monthlyReport?.workoutCount)
        } finally {
            model.onDispose()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a new user can open the promoted leap February and navigate to March`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(emptyList())),
            userUseCases = emptyUserUseCases(MutableStateFlow<User?>(testUser(FirstDayOfWeek.MONDAY))),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            now = { Instant.parse("2024-03-03T12:00:00Z") },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        try {
            advanceUntilIdle()
            val february = ReportMonth(2024, Month.FEBRUARY)
            assertEquals(february, model.state.value.earliestReportMonth)
            assertEquals(february, model.state.value.monthlyReport?.month)
            model.nextReportMonth()
            advanceUntilIdle()
            assertEquals(february.next(), model.state.value.monthlyReport?.month)
        } finally {
            model.onDispose()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `warmup sets do not become recent records`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Clock.System.now()
        val session = WorkoutSession(
            sessionId = "session-1",
            name = "Test Workout",
            startedAt = now,
            endedAt = now,
            status = SessionStatus.COMPLETED,
            exercises = listOf(
                ExerciseInSession(
                    exercise = Exercise(id = "ex-1", name = "Bench Press"),
                    order = 0,
                    sets = listOf(
                        RecordedSet(id = 1, reps = 10, weightKg = 200.0, setType = SetType.Warmup),
                        RecordedSet(id = 2, reps = 5, weightKg = 100.0, setType = SetType.Normal),
                    ),
                ),
            ),
            version = 1,
        )
        val screenModel = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(session))),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(1, state.recentRecords.size)
        assertEquals(100.0, state.recentRecords.first().weightKg)
        assertEquals(5, state.recentRecords.first().reps)
        screenModel.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `warmup-only history has no recent records`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Clock.System.now()
        val session = WorkoutSession(
            sessionId = "session-1",
            name = "Test Workout",
            startedAt = now,
            endedAt = now,
            status = SessionStatus.COMPLETED,
            exercises = listOf(
                ExerciseInSession(
                    exercise = Exercise(id = "ex-1", name = "Bench Press"),
                    order = 0,
                    sets = listOf(
                        RecordedSet(id = 1, reps = 10, weightKg = 150.0, setType = SetType.Warmup),
                    ),
                ),
            ),
            version = 1,
        )
        val screenModel = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(session))),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()

        assertTrue(screenModel.state.value.recentRecords.isEmpty())
        screenModel.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `monthly and recent records track formula edits history replacements and clearing`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Instant.parse("2026-09-20T12:00:00Z")
        val initial = testUser(FirstDayOfWeek.MONDAY)
        val user = MutableStateFlow<User?>(initial)
        fun historyWith(weight: Double) = completedSession("s", "t", "Workout", weight, now).let { session ->
            listOf(session.copy(exercises = session.exercises.map {
                it.copy(sets = listOf(RecordedSet(weightKg = weight, reps = 5)))
            }))
        }
        val history = MutableStateFlow(historyWith(100.0))
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history), userUseCases = emptyUserUseCases(user),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(), now = { now }, timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        fun checkRecords(expected: Double) {
            advanceUntilIdle()
            val state = model.state.value
            assertEquals(expected, checkNotNull(state.recentRecords.single().estimatedOneRepMaxKg), 0.001)
            assertEquals(expected, checkNotNull(state.monthlyReport?.personalRecords?.single()?.estimatedOneRepMaxKg), 0.001)
        }
        checkRecords(100.0 * (1 + 5 / 30.0))
        user.value = initial.copy(preferences = initial.preferences.copy(
            workout = initial.preferences.workout.copy(oneRepMaxCalculation = OneRepMaxFormula.BRZYCKI),
        ))
        checkRecords(112.5)
        history.value = historyWith(80.0)
        checkRecords(90.0)
        history.value = emptyList()
        advanceUntilIdle()
        assertTrue(model.state.value.recentRecords.isEmpty())
        assertTrue(model.state.value.monthlyReport?.personalRecords.orEmpty().isEmpty())
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `large progression uses latest selection and discards queued points on history replacement`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Instant.parse("2026-09-20T12:00:00Z")
        val history = MutableStateFlow(List(250) { index ->
            completedMultiExerciseSession("s$index", "t", "Workout", listOf("a" to 10.0, "b" to 20.0), now)
        })
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history), userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(), now = { now }, timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        model.selectProgressionExercise("a")
        model.selectAllWorkoutsProgression()
        model.selectProgressionExercise("b")
        model.selectProgressionMetric(ExerciseProgressionMetric.TOTAL_VOLUME)
        advanceUntilIdle()
        assertEquals(5_000.0, model.state.value.progressionData.single().value)
        model.selectAllWorkoutsProgression()
        history.value = listOf(completedSession("new", null, "New", 42.0, now))
        advanceUntilIdle()
        assertEquals(42.0, model.state.value.progressionData.single().value)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `recent records follow weight unit changes without new history`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val kgUser = testUser(FirstDayOfWeek.MONDAY)
        val user = MutableStateFlow<User?>(kgUser)
        val screenModel = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(completedSession("s", "t", "Workout", 100.0)))),
            userUseCases = emptyUserUseCases(user),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        assertEquals(WeightUnit.KG, screenModel.state.value.recentRecords.single().weightUnit)

        user.value = kgUser.copy(
            preferences = kgUser.preferences.copy(
                user = kgUser.preferences.user.copy(weightUnit = WeightUnit.LBS),
            ),
        )
        advanceUntilIdle()

        assertEquals(WeightUnit.LBS, screenModel.state.value.recentRecords.single().weightUnit)
        screenModel.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `exercise selector aliases follow catalog edits and refresh the derived analytics cache`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Instant.parse("2026-09-20T12:00:00Z")
        val original = completedSession("session", "template", "Workout", 100.0, now).let { session ->
            session.copy(exercises = session.exercises.map { it.copy(exercise = it.exercise.copy(aliases = listOf("Chest Press"))) })
        }
        val history = MutableStateFlow(listOf(original))
        val cache = CountingAnalyticsCacheRepository()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = cache,
            now = { now },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        assertEquals(listOf("Chest Press"), model.state.value.exerciseFrequency.single().aliases)
        val volume = model.state.value.totalVolume
        history.value = listOf(original.copy(exercises = original.exercises.map {
            it.copy(exercise = it.exercise.copy(aliases = listOf("Pectoral Press")))
        }))
        advanceUntilIdle()
        assertEquals(listOf("Pectoral Press"), model.state.value.exerciseFrequency.single().aliases)
        assertEquals(volume, model.state.value.totalVolume)
        assertEquals(2, cache.getCount)
        assertEquals(2, cache.putCount)
        assertEquals(2, cache.keys.distinct().size)
        assertTrue(cache.keys.all { it.startsWith("data-analytics-v12:") })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `weekly consistency buckets follow the configured first day of week`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val sunday = Instant.parse("2026-09-20T12:00:00Z")
        val saturday = Instant.parse("2026-09-19T12:00:00Z")
        val user = MutableStateFlow<User?>(testUser(FirstDayOfWeek.MONDAY))
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(
                completedSession("saturday", "t", "Workout", 10.0, saturday),
                completedSession("sunday", "t", "Workout", 20.0, sunday),
            ))),
            userUseCases = emptyUserUseCases(user),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            now = { sunday },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        assertEquals(Instant.parse("2026-09-14T00:00:00Z"), model.state.value.consistencyHistory.last().weekStart)
        assertEquals(2, model.state.value.consistencyHistory.last().workoutCount)

        user.value = testUser(FirstDayOfWeek.SUNDAY)
        advanceUntilIdle()
        assertEquals(
            listOf(Instant.parse("2026-09-13T00:00:00Z"), Instant.parse("2026-09-20T00:00:00Z")),
            model.state.value.consistencyHistory.map { it.weekStart },
        )
        assertEquals(listOf(1, 1), model.state.value.consistencyHistory.map { it.workoutCount })
        assertEquals(20.0, model.state.value.weeklyVolumeHistory.last().volumeKg)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `current week buckets roll over when refreshed after a week boundary`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val sunday = Instant.parse("2026-09-20T12:00:00Z")
        var now = sunday
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(completedSession("sunday", "t", "Workout", 20.0, sunday)))),
            userUseCases = emptyUserUseCases(MutableStateFlow<User?>(testUser(FirstDayOfWeek.MONDAY))),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            now = { now },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        assertEquals(Instant.parse("2026-09-14T00:00:00Z"), model.state.value.consistencyHistory.last().weekStart)

        now = Instant.parse("2026-09-21T08:00:00Z")
        model.refreshForCurrentDate()
        advanceUntilIdle()

        assertEquals(Instant.parse("2026-09-21T00:00:00Z"), model.state.value.consistencyHistory.last().weekStart)
        assertEquals(0, model.state.value.consistencyHistory.last().workoutCount)
        assertEquals(1, model.state.value.consistencyHistory[model.state.value.consistencyHistory.size - 2].workoutCount)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `legacy exercise frequency cache values default missing aliases safely`() {
        val frequency = Json.decodeFromString<ExerciseFrequency>("""{"exerciseId":"bench","exerciseName":"Bench Press","sessionCount":3,"lastPerformed":"2026-09-20T12:00:00Z"}""")
        assertEquals(emptyList(), frequency.aliases)
        assertEquals("bench", frequency.exerciseId)
    }

    @Test
    fun `chart selections and unchanged history do not traverse recorded sets again`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Instant.parse("2026-09-20T12:00:00Z")
        val sets = CountingRecordedSets(listOf(RecordedSet(reps = 5, weightKg = 20.0)))
        val session = completedMultiExerciseSession(
            "session", "template", "Workout", listOf("bench" to 100.0, "bench" to 100.0), now,
        ).let { it.copy(exercises = it.exercises.map { row -> row.copy(sets = sets) }) }
        val history = MutableSharedFlow<List<WorkoutSession>>(replay = 1)
        history.emit(listOf(session))
        val cache = CountingAnalyticsCacheRepository()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = cache,
            now = { now },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        assertEquals(200.0, model.state.value.progressionData.single().value)
        sets.readCount = 0

        AnalyticsRange.entries.forEach { range ->
            model.selectAnalyticsRange(range)
            listOf<() -> Unit>(
                { model.selectProgressionExercise("bench") },
                { model.selectProgressionTemplate("template") },
                { model.selectAllWorkoutsProgression() },
            ).forEach { select ->
                select()
                assertEquals(200.0, model.state.value.progressionData.single().value)
            }
        }
        assertEquals(0, sets.readCount)
        history.emit(listOf(session.copy()))
        advanceUntilIdle()
        assertEquals(0, sets.readCount)
        assertEquals(1, cache.getCount)
        assertEquals(1, cache.putCount)

        val changed = session.copy(exercises = session.exercises.map { row ->
            row.copy(sets = listOf(RecordedSet(reps = 5, weightKg = 30.0)))
        })
        history.emit(listOf(changed))
        advanceUntilIdle()
        assertEquals(300.0, model.state.value.progressionData.single().value)
        model.selectProgressionExercise("bench")
        assertEquals(300.0, model.state.value.progressionData.single().value)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `unchanged completed history reuses in-memory analytics`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val history = MutableSharedFlow<List<WorkoutSession>>(replay = 1)
        val cache = CountingAnalyticsCacheRepository()
        val sessions = List(250) { index ->
            completedSession(
                sessionId = "session-$index",
                templateId = "template-${index % 5}",
                name = "Workout ${index % 5}",
                volumeKg = index.toDouble(),
                startedAt = Clock.System.now().minus(index.days),
            )
        }
        history.emit(sessions)
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = cache,
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        assertEquals(1, cache.getCount)
        assertEquals(1, cache.putCount)

        history.emit(
            sessions + WorkoutSession(
                sessionId = "active",
                name = "Active",
                startedAt = Instant.fromEpochMilliseconds(0),
            ),
        )
        advanceUntilIdle()

        assertEquals(1, cache.getCount)
        assertEquals(1, cache.putCount)

        history.emit(sessions.dropLast(1))
        advanceUntilIdle()

        assertEquals(2, cache.getCount)
        assertEquals(2, cache.putCount)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `same fingerprint for changed history recalculates in-memory analytics`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val original = completedSession(
            sessionId = "session-1",
            templateId = null,
            name = "Aa",
            volumeKg = 10.0,
            startedAt = Instant.fromEpochMilliseconds(0),
        )
        val history = MutableStateFlow(listOf(original))
        val cache = CountingAnalyticsCacheRepository()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = cache,
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()

        assertEquals("workout:aa", model.state.value.progressionTemplateOptions.single().templateId)

        // "Aa" and "BB" intentionally have the same Kotlin/JVM String hash code.
        history.value = listOf(original.copy(name = "BB"))
        advanceUntilIdle()

        assertEquals("workout:bb", model.state.value.progressionTemplateOptions.single().templateId)
        assertEquals(1, cache.getCount)
        assertEquals(2, cache.putCount)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `stale analytics calculation cannot write cache`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val coordinator = UserDataWriteCoordinator()
        val dao = BlockingAnalyticsCacheDao()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = AnalyticsCacheRepositoryImpl(dao, coordinator),
            writeCoordinator = coordinator,
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        runCurrent()
        assertTrue(dao.getStarted.isCompleted)

        coordinator.withClear { }
        dao.releaseGet.complete(Unit)
        advanceUntilIdle()

        assertEquals(0, dao.putCount)
        assertEquals(false, model.state.value.isLoading)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `progression selector includes completed workouts from multiple plans and unlinked sources`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val history = MutableStateFlow(
            listOf(
                completedSession("plan-a-session", "plan-a-template", "Plan A Workout", 10.0),
                completedSession("plan-b-session", "plan-b-template", "Plan B Workout", 20.0),
                completedSession("imported-session", null, "Imported Workout", 30.0),
            ),
        )
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()

        assertEquals(
            setOf("plan-a-template", "plan-b-template", "workout:imported workout"),
            model.state.value.progressionTemplateOptions.map { it.templateId }.toSet(),
        )
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `selecting a progression workout updates the chart`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedSession("plan-a-session", "plan-a-template", "Plan A Workout", 10.0),
                        completedSession("plan-b-session", "plan-b-template", "Plan B Workout", 20.0),
                        completedSession("imported-session", null, "Imported Workout", 30.0),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        model.selectProgressionTemplate("plan-b-template")

        assertEquals(ProgressionMode.TEMPLATE, model.state.value.progressionMode)
        assertEquals("plan-b-template", model.state.value.selectedProgressionTemplateId)
        assertEquals(20.0, model.state.value.progressionData.sumOf { it.value })
        model.selectProgressionTemplate("workout:imported workout")
        assertEquals(30.0, model.state.value.progressionData.sumOf { it.value })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `removed progression sources clear invalid selection and chart`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val planA = completedSession("plan-a-session", "plan-a-template", "Plan A Workout", 10.0)
        val planB = completedSession("plan-b-session", "plan-b-template", "Plan B Workout", 20.0)
        val history = MutableStateFlow(listOf(planA, planB))
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        model.selectProgressionTemplate("plan-b-template")
        model.selectProgressionTemplate("deleted-template")
        assertEquals("plan-b-template", model.state.value.selectedProgressionTemplateId)

        history.value = listOf(planA)
        advanceUntilIdle()
        assertEquals("plan-a-template", model.state.value.selectedProgressionTemplateId)
        assertEquals(10.0, model.state.value.progressionData.sumOf { it.value })

        history.value = emptyList()
        advanceUntilIdle()
        assertEquals(null, model.state.value.selectedProgressionTemplateId)
        assertTrue(model.state.value.progressionTemplateOptions.isEmpty())
        assertTrue(model.state.value.progressionData.all { it.value == 0.0 })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `stale exercise selection cannot replace history fallback`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val planA = completedSession("plan-a-session", "plan-a-template", "Plan A Workout", 10.0)
        val planB = completedSession("plan-b-session", "plan-b-template", "Plan B Workout", 20.0)
        val history = MutableStateFlow(listOf(planA, planB))
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(history),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        model.selectProgressionExercise("exercise-plan-b-session")
        assertEquals("exercise-plan-b-session", model.state.value.selectedProgressionExerciseId)
        assertEquals(20.0, model.state.value.progressionData.sumOf { it.value })

        history.value = listOf(planA)
        advanceUntilIdle()
        assertEquals("exercise-plan-a-session", model.state.value.selectedProgressionExerciseId)
        assertEquals(10.0, model.state.value.progressionData.sumOf { it.value })

        model.selectProgressionExercise("exercise-plan-b-session")
        assertEquals("exercise-plan-a-session", model.state.value.selectedProgressionExerciseId)
        assertEquals(10.0, model.state.value.progressionData.sumOf { it.value })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `analytics range defaults to three months and bounds the series`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = kotlinx.datetime.Clock.System.now()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedSession("fresh-session", "t1", "Plan A", 20.0, now),
                        completedSession("mid-session", "t1", "Plan A", 10.0, now.minus(30.days)),
                        completedSession("old-session", "t2", "Plan B", 5.0, now.minus(110.days)),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()

        assertEquals(AnalyticsRange.THREE_MONTHS, model.state.value.analyticsRange)
        assertEquals(13, model.state.value.weeklyVolumeHistory.size)
        assertEquals(1, model.state.value.progressionData.size)
        assertEquals(30.0, model.state.value.weeklyVolumeHistory.sumOf { it.volumeKg })
        assertEquals(2, model.state.value.weeklyVolumeHistory.sumOf { it.setCount })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `selecting an analytics range bounds weekly volume and volume progression`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = kotlinx.datetime.Clock.System.now()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedSession("fresh-session", "t1", "Plan A", 20.0, now),
                        completedSession("mid-session", "t1", "Plan A", 10.0, now.minus(30.days)),
                        completedSession("old-session", "t2", "Plan B", 5.0, now.minus(110.days)),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        model.selectAllWorkoutsProgression()
        assertEquals(ProgressionMode.VOLUME, model.state.value.progressionMode)
        assertEquals(13, model.state.value.weeklyVolumeHistory.size)
        assertEquals(30.0, model.state.value.weeklyVolumeHistory.sumOf { it.volumeKg })
        assertEquals(2, model.state.value.weeklyVolumeHistory.sumOf { it.setCount })

        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)
        assertEquals(4, model.state.value.weeklyVolumeHistory.size)
        assertEquals(20.0, model.state.value.weeklyVolumeHistory.sumOf { it.volumeKg })
        assertEquals(1, model.state.value.weeklyVolumeHistory.sumOf { it.setCount })
        assertEquals(1, model.state.value.progressionData.size)
        assertEquals(20.0, model.state.value.progressionData.sumOf { it.value })

        model.selectAnalyticsRange(AnalyticsRange.ALL_TIME)
        assertTrue(model.state.value.weeklyVolumeHistory.size in 16..17)
        assertEquals(35.0, model.state.value.weeklyVolumeHistory.sumOf { it.volumeKg })
        assertEquals(3, model.state.value.weeklyVolumeHistory.sumOf { it.setCount })
        assertEquals(3, model.state.value.progressionData.size)
        assertEquals(35.0, model.state.value.progressionData.sumOf { it.value })

        model.selectAnalyticsRange(AnalyticsRange.THREE_MONTHS)
        assertEquals(13, model.state.value.weeklyVolumeHistory.size)
        assertEquals(30.0, model.state.value.weeklyVolumeHistory.sumOf { it.volumeKg })
        assertEquals(2, model.state.value.weeklyVolumeHistory.sumOf { it.setCount })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `all time range remains valid when completed history is dated in the future`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val today = Instant.parse("2026-08-27T12:00:00Z")
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedSession(
                            "future-session",
                            "t1",
                            "Plan A",
                            20.0,
                            Instant.parse("2026-08-28T12:00:00Z"),
                        ),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            now = { today },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        model.selectAnalyticsRange(AnalyticsRange.ALL_TIME)
        advanceUntilIdle()

        assertEquals(LocalDate(2026, 8, 27), model.state.value.rangeAdherence?.period?.startDate)
        assertEquals(LocalDate(2026, 8, 27), model.state.value.rangeAdherence?.period?.endDateInclusive)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `analytics range applies to workout and exercise progression series`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = kotlinx.datetime.Clock.System.now()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedSession("fresh-session", "t1", "Plan A", 20.0, now),
                        completedSession("mid-session", "t1", "Plan A", 10.0, now.minus(30.days)),
                        completedSession("old-session", "t2", "Plan B", 5.0, now.minus(110.days)),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)

        model.selectProgressionTemplate("t1")
        assertEquals(1, model.state.value.progressionData.size)
        assertEquals(20.0, model.state.value.progressionData.sumOf { it.value })

        model.selectProgressionExercise(checkNotNull(model.state.value.selectedProgressionExerciseId))
        assertEquals(ProgressionMode.EXERCISE, model.state.value.progressionMode)
        assertEquals("exercise-fresh-session", model.state.value.selectedProgressionExerciseId)
        assertEquals(1, model.state.value.progressionData.size)
        assertEquals(20.0, model.state.value.progressionData.sumOf { it.value })

        model.selectProgressionExercise("exercise-mid-session")
        assertTrue(model.state.value.progressionData.isEmpty())
        assertEquals(0.0, model.state.value.progressionData.sumOf { it.value })

        model.selectAnalyticsRange(AnalyticsRange.ONE_YEAR)
        assertEquals(10.0, model.state.value.progressionData.sumOf { it.value })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `exercise progression counts only the matching exercise volume within a session`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = kotlinx.datetime.Clock.System.now()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedMultiExerciseSession(
                            "mixed-session",
                            "t1",
                            "Plan A",
                            listOf("exercise-a" to 10.0, "exercise-b" to 5.0),
                            now,
                        ),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()

        model.selectProgressionExercise("exercise-a")
        assertEquals(10.0, model.state.value.progressionData.sumOf { it.value })

        model.selectProgressionExercise("exercise-b")
        assertEquals(5.0, model.state.value.progressionData.sumOf { it.value })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `exercise progression emits only logged dates aggregates same day and retains zero`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = Clock.System.now()
        val sharedDay = now.minus(2.days)
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedMultiExerciseSession(
                            "target-a",
                            "t1",
                            "Plan A",
                            listOf("target" to 10.0, "unrelated" to 100.0),
                            sharedDay,
                        ),
                        completedMultiExerciseSession(
                            "target-b",
                            "t2",
                            "Plan B",
                            listOf("target" to 5.0),
                            sharedDay,
                        ),
                        completedMultiExerciseSession(
                            "unrelated-only",
                            "t3",
                            "Plan C",
                            listOf("unrelated" to 30.0),
                            now.minus(1.days),
                        ),
                        completedMultiExerciseSession(
                            "target-zero",
                            "t4",
                            "Plan D",
                            listOf("target" to 0.0),
                            now,
                        ),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        model.selectProgressionExercise("target")

        assertEquals(listOf(15.0, 0.0), model.state.value.progressionData.map { it.value })
        assertTrue(model.state.value.progressionData.zipWithNext().all { (first, second) -> first.date < second.date })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `progression range filters by calendar date rather than observation count`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = Clock.System.now()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedSession("fresh", "t", "Workout", 20.0, now),
                        completedSession("outside", "t", "Workout", 10.0, now.minus(29.days)),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        model.selectAllWorkoutsProgression()
        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)
        assertEquals(listOf(20.0), model.state.value.progressionData.map { it.value })

        model.selectAnalyticsRange(AnalyticsRange.ALL_TIME)
        assertEquals(listOf(10.0, 20.0), model.state.value.progressionData.map { it.value })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `training consistency always uses the latest twelve weeks across range changes`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = Clock.System.now()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    List(20) { index ->
                        completedSession(
                            "session-$index",
                            "t",
                            "Workout",
                            (index + 1).toDouble(),
                            now.minus((index * 7).days),
                        )
                    },
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()
        val expectedVolumes = (12 downTo 1).map(Int::toDouble)
        val expectedWeekStarts = model.state.value.weeklyVolumeHistory.takeLast(12).map { it.weekStart }
        assertEquals(expectedVolumes, model.state.value.consistencyHistory.map { it.volumeKg })
        assertEquals(expectedWeekStarts, model.state.value.consistencyHistory.map { it.weekStart })

        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)
        assertEquals(4, model.state.value.weeklyVolumeHistory.size)
        assertEquals(listOf(4.0, 3.0, 2.0, 1.0), model.state.value.weeklyVolumeHistory.map { it.volumeKg })
        assertEquals(expectedVolumes, model.state.value.consistencyHistory.map { it.volumeKg })
        assertEquals(expectedWeekStarts, model.state.value.consistencyHistory.map { it.weekStart })

        model.selectAnalyticsRange(AnalyticsRange.ALL_TIME)
        assertTrue(model.state.value.weeklyVolumeHistory.size > 12)
        assertEquals(expectedVolumes, model.state.value.consistencyHistory.map { it.volumeKg })
        assertEquals(expectedWeekStarts, model.state.value.consistencyHistory.map { it.weekStart })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `weekly sets muscles follow the selected analytics range`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = kotlinx.datetime.Clock.System.now()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedMuscleSession("fresh-session", now, MuscleGroup.CHEST, listOf(10.0, 10.0)),
                        completedMuscleSession("mid-session", now.minus(30.days), MuscleGroup.CHEST, listOf(5.0)),
                        completedMuscleSession("old-session", now.minus(110.days), MuscleGroup.BACK, listOf(7.0)),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()

        fun muscles() = model.state.value.muscleWeeklySets.map { it.muscleGroup }.toSet()
        assertEquals(setOf(MuscleGroup.CHEST), muscles())

        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)
        assertEquals(setOf(MuscleGroup.CHEST), muscles())

        model.selectAnalyticsRange(AnalyticsRange.ALL_TIME)
        assertEquals(setOf(MuscleGroup.CHEST, MuscleGroup.BACK), muscles())

        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)
        assertEquals(setOf(MuscleGroup.CHEST), muscles())
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `weekly sets empty when no sessions fall in the selected range`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val now = kotlinx.datetime.Clock.System.now()
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(
                flowOf(
                    listOf(
                        completedMuscleSession("old-session", now.minus(110.days), MuscleGroup.BACK, listOf(7.0)),
                    ),
                ),
            ),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()

        assertTrue(model.state.value.muscleWeeklySets.isEmpty())

        model.selectAnalyticsRange(AnalyticsRange.ONE_YEAR)
        assertEquals(MuscleGroup.BACK, model.state.value.muscleWeeklySets.single().muscleGroup)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `empty history keeps a single empty week for every analytics range`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )

        advanceUntilIdle()

        assertEquals(1, model.state.value.weeklyVolumeHistory.size)
        assertTrue(model.state.value.weeklyVolumeHistory.all { it.volumeKg == 0.0 && it.workoutCount == 0 })
        AnalyticsRange.entries.forEach { range ->
            model.selectAnalyticsRange(range)
            assertEquals(1, model.state.value.weeklyVolumeHistory.size)
            assertTrue(model.state.value.weeklyVolumeHistory.all { it.volumeKg == 0.0 })
            assertTrue(model.state.value.progressionData.isEmpty())
        }
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `exercise progression plots the default metric and switches only to metrics valid for the exercise`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Instant.parse("2026-09-20T12:00:00Z")
        val bench = Exercise(id = "bench", name = "Bench Press", equipment = setOf(Equipment.BARBELL))
        val plank = Exercise(id = "plank", name = "Plank", trackingType = ExerciseTrackingType.DURATION)
        fun session(id: String, startedAt: Instant, sets: List<RecordedSet>) = WorkoutSession(
            sessionId = id, templateId = "t", templateNameSnapshot = "Push", name = "Push",
            exercises = listOf(
                ExerciseInSession(exercise = bench, order = 0, sets = sets),
                ExerciseInSession(exercise = plank, order = 1, sets = listOf(
                    RecordedSet(reps = 0, weightKg = null, duration = 45.seconds),
                    RecordedSet(reps = 0, weightKg = null, duration = 30.seconds),
                )),
            ),
            startedAt = startedAt, status = SessionStatus.COMPLETED, version = 1,
        )
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(
                session("early", now.minus(1.days), listOf(
                    RecordedSet(setType = SetType.Warmup, reps = 5, weightKg = 120.0),
                    RecordedSet(reps = 5, weightKg = 100.0),
                    RecordedSet(reps = 10, weightKg = 80.0),
                )),
                session("same-day-a", now, listOf(RecordedSet(reps = 3, weightKg = 105.0))),
                session("same-day-b", now, listOf(RecordedSet(reps = 3, weightKg = 95.0))),
            ))),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            now = { now },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        model.selectProgressionExercise("bench")

        assertEquals(ExerciseProgressionMetric.TOP_SET, model.state.value.progressionMetric)
        assertEquals(5, model.state.value.progressionMetricOptions.size)
        // Warm-ups are ignored and peak metrics keep the day's best session.
        assertEquals(listOf(100.0, 105.0), model.state.value.progressionData.map { it.value })

        model.selectProgressionMetric(ExerciseProgressionMetric.TOTAL_REPS)
        assertEquals(listOf(15.0, 6.0), model.state.value.progressionData.map { it.value })
        model.selectProgressionMetric(ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX)
        assertEquals(100.0 * (1 + 5 / 30.0), model.state.value.progressionData.first().value, 0.001)
        model.selectProgressionMetric(ExerciseProgressionMetric.DURATION)
        assertEquals(ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX, model.state.value.progressionMetric)

        model.selectAllWorkoutsProgression()
        model.selectProgressionExercise("bench")
        assertEquals(ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX, model.state.value.progressionMetric)

        model.selectProgressionExercise("plank")
        assertEquals(ExerciseProgressionMetric.DURATION, model.state.value.progressionMetric)
        assertEquals(listOf(ExerciseProgressionMetric.DURATION), model.state.value.progressionMetricOptions)
        assertEquals(listOf(75.0, 150.0), model.state.value.progressionData.map { it.value })

        model.selectProgressionTemplate("t")
        assertEquals(ProgressionMode.TEMPLATE, model.state.value.progressionMode)
        // Session volume excludes the 120 x 5 warm-up.
        assertEquals(1300.0, model.state.value.progressionData.first().value)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `weekly sets average every week of the range and credit secondary muscles`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Instant.parse("2026-09-20T12:00:00Z")
        val press = Exercise(
            id = "press", name = "Press", primaryMuscleGroup = MuscleGroup.CHEST,
            secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS),
        )
        val sessions = listOf(now, now.minus(14.days)).mapIndexed { index, startedAt ->
            WorkoutSession(
                sessionId = "s$index", name = "Push", startedAt = startedAt, status = SessionStatus.COMPLETED,
                version = 1,
                exercises = listOf(ExerciseInSession(exercise = press, order = 0, sets = List(2) {
                    RecordedSet(setType = SetType.Warmup, reps = 10, weightKg = 20.0)
                } + List(6) { RecordedSet(reps = 8, weightKg = 50.0) })),
            )
        }
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(sessions)),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            now = { now },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)

        // Warm-ups are excluded; history spans three weeks, so twelve working sets average four per week.
        assertEquals(
            listOf(MuscleWeeklySets(MuscleGroup.CHEST, 4.0), MuscleWeeklySets(MuscleGroup.TRICEPS, 4.0)),
            model.state.value.muscleWeeklySets.sortedBy { it.muscleGroup.name },
        )
        // Totals, weekly volume and set counts exclude warm-ups too: 2 sessions x 6 x 8 x 50 kg.
        assertEquals(4800.0, model.state.value.totalVolume)
        assertEquals(12, model.state.value.totalSets)
        assertEquals(4800.0, model.state.value.weeklyVolumeHistory.sumOf { it.volumeKg })
        assertEquals(12, model.state.value.weeklyVolumeHistory.sumOf { it.setCount })
        model.selectAllWorkoutsProgression()
        assertEquals(listOf(2400.0, 2400.0), model.state.value.progressionData.map { it.value })
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `average weekly sets use working sets skip empty groups and sort by sets`() {
        val volumes = listOf(
            MuscleGroupVolume(MuscleGroup.BACK, 100.0, 10, workingSetCount = 8),
            MuscleGroupVolume(MuscleGroup.CHEST, 200.0, 30, workingSetCount = 26),
            MuscleGroupVolume(MuscleGroup.BICEPS, 10.0, 2, workingSetCount = 0),
        )
        assertEquals(
            listOf(MuscleWeeklySets(MuscleGroup.CHEST, 2.0), MuscleWeeklySets(MuscleGroup.BACK, 8 / 13.0)),
            averageWeeklySets(volumes, 13),
        )
        assertTrue(averageWeeklySets(volumes, 0).isEmpty())
    }

    @Test
    fun `previous period totals use the equal-length window before the range`() {
        val weekStart = Instant.parse("2026-01-05T00:00:00Z")
        val history = List(10) { index ->
            WeeklyVolume(weekStart.plus((index * 7).days), volumeKg = index * 10.0, workoutCount = 1, setCount = index)
        }
        // One month covers the last four weeks (6..9); the previous window is weeks 2..5.
        assertEquals(PeriodTotals(140.0, 14, 4), previousPeriodTotals(history, AnalyticsRange.ONE_MONTH))
        assertEquals(null, previousPeriodTotals(history, AnalyticsRange.ALL_TIME))
        assertEquals(null, previousPeriodTotals(history.takeLast(4), AnalyticsRange.ONE_MONTH))
        val emptyPrevious = history.mapIndexed { index, week -> if (index < 6) week.copy(workoutCount = 0) else week }
        assertEquals(null, previousPeriodTotals(emptyPrevious, AnalyticsRange.ONE_MONTH))
    }

    @Test
    fun `period change reports rounded percentages or counts and needs a baseline`() {
        assertEquals(12L, periodChange(112.0, 100.0, asPercent = true))
        assertEquals(-3L, periodChange(97.0, 100.0, asPercent = true))
        assertEquals(-3L, periodChange(5.0, 8.0, asPercent = false))
        assertEquals(0L, periodChange(4.0, 4.0, asPercent = false))
        assertEquals(null, periodChange(10.0, 0.0, asPercent = true))
    }

    @Test
    fun `overview exposes the previous period only for bounded ranges with earlier workouts`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Instant.parse("2026-09-20T12:00:00Z")
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(
                completedSession("current", "t", "Workout", 30.0, now),
                completedSession("previous", "t", "Workout", 20.0, now.minus(35.days)),
            ))),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            now = { now },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)
        assertEquals(PeriodTotals(20.0, 1, 1), model.state.value.previousPeriodTotals)
        model.selectAnalyticsRange(AnalyticsRange.ALL_TIME)
        assertEquals(null, model.state.value.previousPeriodTotals)
        model.selectAnalyticsRange(AnalyticsRange.THREE_MONTHS)
        assertEquals(null, model.state.value.previousPeriodTotals)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `period changes leave deload sessions out while totals include them`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val now = Instant.parse("2026-09-20T12:00:00Z")
        val plan = WorkoutPlan(
            id = "plan",
            name = "Block",
            days = listOf(WorkoutPlanDay(1, template = WorkoutTemplate("t", "Workout"))),
            durationWeeks = 4,
            blockStartedOn = LocalDate(2026, 9, 7),
            deloadWeeks = setOf(2),
            createdAt = Instant.parse("2026-09-01T00:00:00Z"),
        )
        val model = DataScreenModel(
            sessionUseCases = emptySessionUseCases(flowOf(listOf(
                completedSession("previous", "t", "Workout", 20.0, now.minus(35.days)),
                completedSession("training", "t", "Workout", 100.0, Instant.parse("2026-09-08T12:00:00Z")).copy(planId = plan.id),
                completedSession("deload", "t", "Workout", 60.0, Instant.parse("2026-09-15T12:00:00Z")).copy(planId = plan.id),
            ))),
            userUseCases = emptyUserUseCases(),
            analyticsCacheRepository = EmptyAnalyticsCacheRepository(),
            planUseCases = planUseCases(listOf(plan)),
            now = { now },
            timeZone = { TimeZone.UTC },
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()
        model.selectAnalyticsRange(AnalyticsRange.ONE_MONTH)

        val state = model.state.value
        assertEquals(3, state.totalWorkouts)
        assertEquals(180.0, state.totalVolume)
        assertEquals(160.0, state.weeklyVolumeHistory.sumOf { it.volumeKg })
        assertEquals(PeriodTotals(100.0, 1, 1), state.currentPeriodTotals)
        assertEquals(PeriodTotals(20.0, 1, 1), state.previousPeriodTotals)
        // This week holds only the deload, so there is no week-over-week change.
        assertEquals(null, state.weeklyVolumeChangePercent)
        model.onDispose()
        Dispatchers.resetMain()
    }

    @Test
    fun `comparison helpers skip deload-only periods`() {
        val start = Instant.parse("2026-01-05T00:00:00Z")
        fun weeks(vararg values: Pair<Double, Int>) = values.mapIndexed { index, (volume, workouts) ->
            WeeklyVolume(start.plus((index * 7).days), volumeKg = volume, workoutCount = workouts, setCount = workouts)
        }
        assertEquals(20, weeklyVolumeChangePercent(weeks(100.0 to 1, 180.0 to 2), weeks(100.0 to 1, 120.0 to 1)))
        assertEquals(null, weeklyVolumeChangePercent(weeks(100.0 to 1, 60.0 to 1), weeks(100.0 to 1, 0.0 to 0)))
        assertEquals(null, weeklyVolumeChangePercent(weeks(60.0 to 1, 120.0 to 1), weeks(0.0 to 0, 120.0 to 1)))
        assertEquals(-100, weeklyVolumeChangePercent(weeks(100.0 to 1, 0.0 to 0), weeks(100.0 to 1, 0.0 to 0)))
        val history = weeks(10.0 to 1, 10.0 to 1, 10.0 to 1, 60.0 to 1)
        val training = weeks(10.0 to 1, 10.0 to 1, 10.0 to 1, 0.0 to 0)
        assertEquals(PeriodTotals(30.0, 3, 3), currentPeriodTotals(history, training, AnalyticsRange.ONE_MONTH))
        val deloadOnly = weeks(0.0 to 0, 0.0 to 0, 0.0 to 0, 0.0 to 0)
        assertEquals(null, currentPeriodTotals(history, deloadOnly, AnalyticsRange.ONE_MONTH))
    }

    private fun planUseCases(plans: List<WorkoutPlan>): PlanUseCases {
        val repository = DataPlanRepository(plans)
        return PlanUseCases(
            getAll = GetAllPlansUseCase(repository),
            getById = GetPlanByIdUseCase(repository),
            create = CreatePlanUseCase(repository),
            update = UpdatePlanUseCase(repository),
            delete = DeletePlanUseCase(repository),
        )
    }

    private fun emptySessionUseCases(history: Flow<List<WorkoutSession>> = flowOf(emptyList())): SessionUseCases {
        val repository = EmptySessionRepository(history)
        return SessionUseCases(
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
    }

    private fun emptyUserUseCases(user: Flow<User?> = flowOf(null)): UserUseCases {
        val repository = EmptyUserRepository(user)
        return UserUseCases(
            getUser = GetUserUseCase(repository),
            observeUser = ObserveUserUseCase(repository),
            saveUser = SaveUserUseCase(repository),
            updatePreferences = UpdatePreferencesUseCase(repository),
        )
    }
}

private class BlockingAnalyticsCacheDao : AnalyticsCacheDao {
    val getStarted = CompletableDeferred<Unit>()
    val releaseGet = CompletableDeferred<Unit>()
    var putCount = 0

    override suspend fun get(cacheKey: String): String? {
        getStarted.complete(Unit)
        releaseGet.await()
        return null
    }

    override suspend fun put(cache: AnalyticsCacheEntity) {
        putCount++
    }

    override suspend fun invalidate() = Unit
}

private class EmptyUserRepository(private val user: Flow<User?> = flowOf(null)) : UserRepository {
    override fun observeUser(): Flow<User?> = user
    override suspend fun getUser() = app.kinetic.workout.core.result.AppResult.Error(
        app.kinetic.workout.core.result.DomainError.UserError.NotFound,
    )
    override suspend fun saveUser(user: User) = app.kinetic.workout.core.result.AppResult.Success(user)
    override suspend fun updatePreferences(preferences: KineticPreferences) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.UserError.NotFound)
}

private class DataPlanRepository(private val plans: List<WorkoutPlan>) : WorkoutPlanRepository {
    override fun getAllPlans(): Flow<List<WorkoutPlan>> = flowOf(plans)
    override suspend fun getPlanById(id: String) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.PlanError.NotFound)
    override suspend fun createPlan(plan: WorkoutPlan) = app.kinetic.workout.core.result.AppResult.Success(Unit)
    override suspend fun updatePlan(plan: WorkoutPlan) = app.kinetic.workout.core.result.AppResult.Success(Unit)
    override suspend fun deletePlan(id: String) = app.kinetic.workout.core.result.AppResult.Success(Unit)
}

private class EmptyAnalyticsCacheRepository : AnalyticsCacheRepository {
    override suspend fun get(cacheKey: String): String? = null
    override suspend fun put(cacheKey: String, payload: String) = Unit
    override suspend fun invalidate() = Unit
}

private class CountingAnalyticsCacheRepository : AnalyticsCacheRepository {
    var getCount = 0
    var putCount = 0
    val keys = mutableListOf<String>()

    override suspend fun get(cacheKey: String): String? {
        getCount++
        keys += cacheKey
        return null
    }

    override suspend fun put(cacheKey: String, payload: String) {
        putCount++
    }

    override suspend fun invalidate() = Unit
}

private class EmptySessionRepository(
    private val history: Flow<List<WorkoutSession>>,
) : WorkoutSessionRepository {
    override suspend fun getActiveSession(): WorkoutSession? = null
    override suspend fun getSessionById(sessionId: String) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = history
    override suspend fun startSession(
        templateId: String?,
        name: String,
        description: String?,
        startedAt: Instant?,
        planId: String?,
    ) = app.kinetic.workout.core.result.AppResult.Error(
        app.kinetic.workout.core.result.DomainError.SessionError.NotFound,
    )
    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)
    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)
    override suspend fun completeSession(sessionId: String, endedAt: Instant?) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)
    override suspend fun updateSession(session: WorkoutSession) =
        app.kinetic.workout.core.result.AppResult.Success(session)
    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>) =
        app.kinetic.workout.core.result.AppResult.Success(SessionImportResult(sessions.size, 0))
    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<app.kinetic.workout.domain.model.WorkoutTemplate>,
    ) = importCompletedSessions(sessions)
    override suspend fun deleteSession(sessionId: String) =
        app.kinetic.workout.core.result.AppResult.Success(Unit)
    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>) =
        app.kinetic.workout.core.result.AppResult.Success(Unit)
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?) =
        app.kinetic.workout.core.result.AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = null
}

private fun testUser(firstDayOfWeek: FirstDayOfWeek): User = User(
    id = "user", username = null, displayName = "User", firstName = null, lastName = null, bio = null,
    profilePhotoUrl = null, birthDate = null, gender = null, experienceLevel = ExperienceLevel.BEGINNER,
    bodyWeight = null, height = null,
    preferences = KineticPreferences().let { it.copy(user = it.user.copy(firstDayOfWeek = firstDayOfWeek)) },
    createdAt = Instant.fromEpochMilliseconds(0), updatedAt = Instant.fromEpochMilliseconds(0), version = 1,
)

private fun completedSession(
    sessionId: String,
    templateId: String?,
    name: String,
    volumeKg: Double,
    startedAt: Instant = kotlinx.datetime.Clock.System.now(),
): WorkoutSession = WorkoutSession(
    sessionId = sessionId,
    templateId = templateId,
    templateNameSnapshot = templateId?.let { name },
    name = name,
    exercises = listOf(
        ExerciseInSession(
            exercise = Exercise(id = "exercise-$sessionId", name = "Exercise $sessionId"),
            order = 0,
            sets = listOf(RecordedSet(reps = 1, weightKg = volumeKg)),
        ),
    ),
    startedAt = startedAt,
    status = SessionStatus.COMPLETED,
    version = 1,
)

private fun completedMultiExerciseSession(
    sessionId: String,
    templateId: String?,
    name: String,
    exerciseVolumes: List<Pair<String, Double>>,
    startedAt: Instant = kotlinx.datetime.Clock.System.now(),
): WorkoutSession = WorkoutSession(
    sessionId = sessionId,
    templateId = templateId,
    templateNameSnapshot = templateId?.let { name },
    name = name,
    exercises = exerciseVolumes.mapIndexed { order, (exerciseId, volumeKg) ->
        ExerciseInSession(
            exercise = Exercise(id = exerciseId, name = exerciseId),
            order = order,
            sets = listOf(RecordedSet(reps = 1, weightKg = volumeKg)),
        )
    },
    startedAt = startedAt,
    status = SessionStatus.COMPLETED,
    version = 1,
)

private fun completedMuscleSession(
    sessionId: String,
    startedAt: Instant,
    muscleGroup: MuscleGroup,
    weights: List<Double>,
): WorkoutSession = WorkoutSession(
    sessionId = sessionId,
    templateId = "template-$sessionId",
    templateNameSnapshot = sessionId,
    name = sessionId,
    exercises = listOf(
        ExerciseInSession(
            exercise = Exercise(id = "muscle-$sessionId", name = sessionId, primaryMuscleGroup = muscleGroup),
            order = 0,
            sets = weights.map { RecordedSet(reps = 1, weightKg = it) },
        ),
    ),
    startedAt = startedAt,
    status = SessionStatus.COMPLETED,
    version = 1,
)

private class CountingRecordedSets(private val values: List<RecordedSet>) : AbstractList<RecordedSet>() {
    var readCount = 0
    override val size: Int get() = values.size
    override fun get(index: Int): RecordedSet {
        readCount++
        return values[index]
    }
}
