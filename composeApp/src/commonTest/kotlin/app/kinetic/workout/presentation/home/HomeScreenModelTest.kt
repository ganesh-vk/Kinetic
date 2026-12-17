package app.kinetic.workout.presentation.home

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.*
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.session.*
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.user.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
class HomeScreenModelTest {
    @Test
    fun `week strip uses preferred start and local dates across month boundaries`() {
        val session = WorkoutSession(
            sessionId = "late-workout",
            name = "Workout",
            startedAt = Instant.parse("2026-09-01T02:00:00Z"),
            status = SessionStatus.COMPLETED,
        )
        val week = activityWeek(LocalDate(2026, 9, 1), FirstDayOfWeek.SUNDAY, listOf(session.startedAt.toLocalDateTime(TimeZone.of("America/New_York")).date))

        assertEquals(LocalDate(2026, 8, 30), week.first().date)
        assertEquals(LocalDate(2026, 9, 5), week.last().date)
        assertEquals(listOf(0, 1, 0, 0, 0, 0, 0), week.map { it.workoutCount })
    }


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
    fun `home stays loading until representative history is available`() = runTest {
        val historyGate = CompletableDeferred<Unit>()
        val sessions = List(250) { index ->
            WorkoutSession(
                sessionId = "session-$index",
                name = "Workout $index",
                startedAt = Clock.System.now().minus(index.hours),
                status = SessionStatus.COMPLETED,
            )
        }
        val repository = FakeSessionRepository(sessions, historyGate)
        val screenModel = HomeScreenModel(
            sessionUseCases = createFakeSessionUseCases(repository),
            userUseCases = createFakeUserUseCases(),
            computationDispatcher = testDispatcher,
        )

        runCurrent()

        assertTrue(screenModel.state.value.isLoading)
        assertEquals(0, screenModel.state.value.totalWorkouts)

        historyGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(false, screenModel.state.value.isLoading)
        assertEquals(sessions.size, screenModel.state.value.totalWorkouts)
        screenModel.onDispose()
    }

    @Test
    fun `home shows a preview before expanding filtered workout history`() = runTest {
        val now = Clock.System.now()
        val sessions = List(HOME_HISTORY_PREVIEW_LIMIT + 2) { index ->
            WorkoutSession(
                sessionId = "session-$index",
                name = "Workout $index",
                startedAt = now.minus(index.hours),
                status = SessionStatus.COMPLETED,
            )
        }
        val screenModel = HomeScreenModel(
            sessionUseCases = createFakeSessionUseCases(sessions = sessions),
            userUseCases = createFakeUserUseCases(),
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        assertEquals(HOME_HISTORY_PREVIEW_LIMIT, screenModel.state.value.visibleHistoryWorkouts.size)
        assertEquals(HOME_HISTORY_PREVIEW_LIMIT, screenModel.state.value.filteredWorkouts.size)

        screenModel.toggleWorkoutHistory()
        advanceUntilIdle()

        assertTrue(screenModel.state.value.isShowingAllWorkouts)
        assertEquals(sessions.size, screenModel.state.value.visibleHistoryWorkouts.size)

        screenModel.toggleWorkoutHistory()
        advanceUntilIdle()

        assertEquals(false, screenModel.state.value.isShowingAllWorkouts)
        assertEquals(HOME_HISTORY_PREVIEW_LIMIT, screenModel.state.value.visibleHistoryWorkouts.size)
    }

    @Test
    fun `expanded history loads another bounded page and search resets paging`() = runTest {
        val now = Clock.System.now()
        val sessions = List(120) { index ->
            WorkoutSession(
                sessionId = "session-$index", name = "Workout $index",
                startedAt = now.minus(index.hours), status = SessionStatus.COMPLETED,
            )
        }
        val screenModel = HomeScreenModel(
            sessionUseCases = createFakeSessionUseCases(sessions = sessions),
            userUseCases = createFakeUserUseCases(),
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()
        assertEquals(10, screenModel.state.value.visibleHistoryWorkouts.size)
        assertTrue(screenModel.state.value.hasMoreHistory)
        screenModel.toggleWorkoutHistory()
        advanceUntilIdle()
        assertEquals(50, screenModel.state.value.visibleHistoryWorkouts.size)
        screenModel.loadMoreHistory()
        advanceUntilIdle()
        assertEquals(100, screenModel.state.value.visibleHistoryWorkouts.size)
        screenModel.onSearchQueryChanged("Workout 119")
        advanceUntilIdle()
        assertEquals(listOf("session-119"), screenModel.state.value.visibleHistoryWorkouts.map { it.sessionId })
        assertEquals(false, screenModel.state.value.hasMoreHistory)
    }

    @Test
    fun `loads user preferences on init`() = runTest {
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
                user = UserPreferences(weightUnit = WeightUnit.LBS)
            ),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        val fakeUserUseCases = createFakeUserUseCases(user = user)
        val fakeSessionUseCases = createFakeSessionUseCases()

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        assertEquals(
            WeightUnit.LBS,
            screenModel.state.value.weightUnit
        )
    }

    @Test
    fun `calculates activity days from completed sessions`() = runTest {
        val now = Clock.System.now()
        val recentSession = WorkoutSession(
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
                        RecordedSet(id = 1, reps = 10, weightKg = 100.0, setType = SetType.Normal),
                        RecordedSet(id = 2, reps = 8, weightKg = 100.0, setType = SetType.Normal),
                        RecordedSet(id = 3, reps = 10, weightKg = 40.0, setType = SetType.Warmup),
                    ),
                ),
            ),
            version = 1,
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = listOf(recentSession))

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(1, state.totalWorkouts)

        assertEquals(1, state.activityDays.size)
        // The 40 x 10 warmup is excluded.
        assertEquals(1800.0, state.activityDays.first().volumeKg)
    }

    @Test
    fun `calculates streak from completed sessions`() = runTest {
        val now = Clock.System.now()
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-today",
                name = "Today Workout",
                startedAt = now,
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-second",
                name = "Second Workout",
                startedAt = now,
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        val state = screenModel.state.value
        // Weekly streak: 2 workouts this week, but goal is 3, so streak is 0
        assertEquals(0, state.streak.currentStreak)
        assertEquals(0, state.streak.bestStreak)
        assertEquals(2, state.streak.workoutsThisWeek)
    }

    @Test
    fun `search filters workouts by session name`() = runTest {
        val now = Clock.System.now()
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-push",
                name = "Push Day",
                startedAt = now,
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-pull",
                name = "Pull Day",
                startedAt = now.minus(24.hours),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.onSearchQueryChanged("push")
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(1, state.filteredWorkouts.size)
        assertEquals("Push Day", state.filteredWorkouts.first().name)
        assertEquals("push", state.searchQuery)
        assertEquals(1, state.activeFilterCount)
    }

    @Test
    fun `search trims whitespace when filtering workouts`() = runTest {
        val now = Clock.System.now()
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-push",
                name = "Push Day",
                startedAt = now,
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-pull",
                name = "Pull Day",
                startedAt = now.minus(24.hours),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.onSearchQueryChanged(" push ")
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(1, state.filteredWorkouts.size)
        assertEquals("Push Day", state.filteredWorkouts.first().name)
        assertEquals(" push ", state.searchQuery)
        assertEquals("push", state.historyFilter.searchQuery)
    }

    @Test
    fun `search filters workouts by exercise name`() = runTest {
        val now = Clock.System.now()
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-bench",
                name = "Chest Workout",
                startedAt = now,
                status = SessionStatus.COMPLETED,
                exercises = listOf(
                    ExerciseInSession(
                        exercise = Exercise(id = "ex-1", name = "Bench Press"),
                        order = 0,
                        sets = listOf(RecordedSet(id = 1, reps = 10, weightKg = 80.0, setType = SetType.Normal)),
                    ),
                ),
            ),
            WorkoutSession(
                sessionId = "session-squat",
                name = "Leg Workout",
                startedAt = now.minus(24.hours),
                status = SessionStatus.COMPLETED,
                exercises = listOf(
                    ExerciseInSession(
                        exercise = Exercise(id = "ex-2", name = "Squat"),
                        order = 0,
                        sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 100.0, setType = SetType.Normal)),
                    ),
                ),
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.onSearchQueryChanged("bench")
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(1, state.filteredWorkouts.size)
        assertEquals("Chest Workout", state.filteredWorkouts.first().name)
    }

    @Test
    fun `search filters workouts by notes`() = runTest {
        val now = Clock.System.now()
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-1",
                name = "Workout A",
                startedAt = now,
                status = SessionStatus.COMPLETED,
                notes = "Felt strong today",
            ),
            WorkoutSession(
                sessionId = "session-2",
                name = "Workout B",
                startedAt = now.minus(24.hours),
                status = SessionStatus.COMPLETED,
                notes = "Tired but completed",
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.onSearchQueryChanged("strong")
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(1, state.filteredWorkouts.size)
        assertEquals("Workout A", state.filteredWorkouts.first().name)
    }

    @Test
    fun `clearHistoryFilters resets search and filtered list`() = runTest {
        val now = Clock.System.now()
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-1",
                name = "Push Day",
                startedAt = now,
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-2",
                name = "Pull Day",
                startedAt = now.minus(24.hours),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.onSearchQueryChanged("push")
        advanceUntilIdle()
        assertEquals(1, screenModel.state.value.filteredWorkouts.size)

        screenModel.clearHistoryFilters()
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals("", state.searchQuery)
        assertEquals(0, state.activeFilterCount)
        assertEquals(2, state.filteredWorkouts.size)
    }

    @Test
    fun `date filter limits workouts`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        // Create a session today
        val todayInstant = LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, 12, 0, 0).toInstant(tz)
        // Create a session 14 days ago (definitely in a different week)
        val twoWeeksAgo = today.minus(14, DateTimeUnit.DAY)
        val twoWeeksAgoInstant = LocalDateTime(twoWeeksAgo.year, twoWeeksAgo.monthNumber, twoWeeksAgo.dayOfMonth, 12, 0, 0).toInstant(tz)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-recent",
                name = "Recent Workout",
                startedAt = todayInstant,
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-old",
                name = "Old Workout",
                startedAt = twoWeeksAgoInstant,
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.filterThisWeek()
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(1, state.filteredWorkouts.size)
        assertEquals("Recent Workout", state.filteredWorkouts.first().name)
        assertEquals(1, state.activeFilterCount)
    }

    @Test
    fun `this week filter uses user first day preference`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val todayInstant = LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, 12, 0, 0).toInstant(tz)
        val yesterdayInstant = LocalDateTime(yesterday.year, yesterday.monthNumber, yesterday.dayOfMonth, 12, 0, 0).toInstant(tz)
        val todayAsFirstDay = FirstDayOfWeek.valueOf(today.dayOfWeek.name)
        val selectedFirstDay = if (todayAsFirstDay == FirstDayOfWeek.MONDAY) FirstDayOfWeek.TUESDAY else todayAsFirstDay
        val expectedIds = if (todayAsFirstDay == FirstDayOfWeek.MONDAY) {
            listOf("session-today", "session-yesterday")
        } else {
            listOf("session-today")
        }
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
                user = UserPreferences(firstDayOfWeek = selectedFirstDay),
            ),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1,
        )
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-today",
                name = "Today Workout",
                startedAt = todayInstant,
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-yesterday",
                name = "Yesterday Workout",
                startedAt = yesterdayInstant,
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases(user = user)
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.filterThisWeek()
        advanceUntilIdle()

        assertEquals(expectedIds, screenModel.state.value.filteredWorkouts.map { it.sessionId })
    }

    @Test
    fun `date preset includes workouts in final fractional second of day`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val lateToday = LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, 23, 59, 59, 500_000_000).toInstant(tz)
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        val tomorrowStart = LocalDateTime(tomorrow.year, tomorrow.monthNumber, tomorrow.dayOfMonth, 0, 0, 0).toInstant(tz)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-late-today",
                name = "Late Today",
                startedAt = lateToday,
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-tomorrow",
                name = "Tomorrow",
                startedAt = tomorrowStart,
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.filterThisMonth()
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(1, state.filteredWorkouts.size)
        assertEquals("Late Today", state.filteredWorkouts.first().name)
    }

    @Test
    fun `activeFilterCount counts search, date preset, and selected day together`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val lastMonth = LocalDate(today.year, today.monthNumber, 1).minus(1, DateTimeUnit.MONTH)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-today",
                name = "Morning Workout",
                startedAt = LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, 8, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-last-month",
                name = "Morning Workout",
                startedAt = LocalDateTime(lastMonth.year, lastMonth.monthNumber, 15, 8, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.onSearchQueryChanged("morning")
        assertEquals(1, screenModel.state.value.activeFilterCount)

        screenModel.filterThisMonth()
        assertEquals(2, screenModel.state.value.activeFilterCount)

        screenModel.selectDay(today)
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(3, state.activeFilterCount)
        assertEquals(listOf("session-today"), state.filteredWorkouts.map { it.sessionId })
    }

    @Test
    fun `blank search text does not count as an active filter`() = runTest {
        val now = Clock.System.now()
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-1",
                name = "Push Day",
                startedAt = now,
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-2",
                name = "Pull Day",
                startedAt = now.minus(24.hours),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.onSearchQueryChanged("   ")

        val state = screenModel.state.value
        assertEquals(0, state.activeFilterCount)
        assertEquals(2, state.filteredWorkouts.size)
    }

    @Test
    fun `clearHistoryFilters clears the selected heatmap day and the count`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-today",
                name = "Test Workout",
                startedAt = LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.onSearchQueryChanged("test")
        screenModel.selectDay(today)
        assertEquals(2, screenModel.state.value.activeFilterCount)

        screenModel.clearHistoryFilters()

        val state = screenModel.state.value
        assertEquals(null, state.selectedDay)
        assertEquals("", state.searchQuery)
        assertEquals(0, state.activeFilterCount)
        assertEquals(1, state.filteredWorkouts.size)
    }

    @Test
    fun `browsing months keeps search but drops the day clause from the count`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val lastMonth = LocalDate(today.year, today.monthNumber, 1).minus(1, DateTimeUnit.MONTH)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-today",
                name = "Morning Workout",
                startedAt = LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, 8, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-last-month",
                name = "Morning Workout",
                startedAt = LocalDateTime(lastMonth.year, lastMonth.monthNumber, 15, 8, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.onSearchQueryChanged("morning")
        screenModel.selectDay(today)
        assertEquals(2, screenModel.state.value.activeFilterCount)

        screenModel.selectMonth(lastMonth)
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(null, state.selectedDay)
        assertEquals(1, state.activeFilterCount)
        assertEquals(
            listOf("session-today", "session-last-month"),
            state.filteredWorkouts.map { it.sessionId },
        )
    }

    @Test
    fun `browsing an empty month within the heatmap range is allowed and shows no workouts`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val currentMonth = LocalDate(today.year, today.monthNumber, 1)
        val twoMonthsAgo = currentMonth.minus(2, DateTimeUnit.MONTH)
        val emptyMonth = currentMonth.minus(1, DateTimeUnit.MONTH)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-earliest",
                name = "Earliest Workout",
                startedAt = LocalDateTime(twoMonthsAgo.year, twoMonthsAgo.monthNumber, 15, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-current",
                name = "Current Workout",
                startedAt = LocalDateTime(currentMonth.year, currentMonth.monthNumber, 5, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.selectMonth(emptyMonth)
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(emptyMonth, state.selectedMonth)
        assertTrue(state.activityDays.isEmpty())
        assertEquals(true, state.canGoBack)
        assertEquals(true, state.canGoForward)
        assertEquals(null, state.monthNavigationHint)
    }

    @Test
    fun `heatmap navigation is disabled at the earliest and current month boundaries`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val currentMonth = LocalDate(today.year, today.monthNumber, 1)
        val twoMonthsAgo = currentMonth.minus(2, DateTimeUnit.MONTH)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-earliest",
                name = "Earliest Workout",
                startedAt = LocalDateTime(twoMonthsAgo.year, twoMonthsAgo.monthNumber, 15, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-current",
                name = "Current Workout",
                startedAt = LocalDateTime(currentMonth.year, currentMonth.monthNumber, 5, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        screenModel.selectMonth(twoMonthsAgo)
        advanceUntilIdle()

        var state = screenModel.state.value
        assertEquals(false, state.canGoBack)
        assertEquals(true, state.canGoForward)
        assertEquals(null, state.monthNavigationHint)

        screenModel.selectMonth(currentMonth)
        advanceUntilIdle()

        state = screenModel.state.value
        assertEquals(true, state.canGoBack)
        assertEquals(false, state.canGoForward)
        assertEquals(null, state.monthNavigationHint)
    }

    @Test
    fun `single-month history disables both heatmap navigation directions`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val currentMonth = LocalDate(today.year, today.monthNumber, 1)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-current",
                name = "Current Workout",
                startedAt = LocalDateTime(currentMonth.year, currentMonth.monthNumber, 5, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions = sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )

        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(currentMonth, state.selectedMonth)
        assertEquals(false, state.canGoBack)
        assertEquals(false, state.canGoForward)
        assertEquals(null, state.monthNavigationHint)
    }

    @Test
    fun `heatmap selection is clamped to the available history range`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val currentMonth = LocalDate(today.year, today.monthNumber, 1)
        val earliestMonth = currentMonth.minus(2, DateTimeUnit.MONTH)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-earliest",
                name = "Earliest Workout",
                startedAt = LocalDateTime(earliestMonth.year, earliestMonth.monthNumber, 5, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val screenModel = HomeScreenModel(
            sessionUseCases = createFakeSessionUseCases(sessions),
            userUseCases = createFakeUserUseCases(),
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.selectMonth(earliestMonth.minus(1, DateTimeUnit.MONTH))
        advanceUntilIdle()
        assertEquals(earliestMonth, screenModel.state.value.selectedMonth)

        screenModel.selectMonth(currentMonth.plus(1, DateTimeUnit.MONTH))
        advanceUntilIdle()
        assertEquals(currentMonth, screenModel.state.value.selectedMonth)
    }

    @Test
    fun `empty history explains why month navigation is unavailable`() = runTest {
        val screenModel = HomeScreenModel(
            sessionUseCases = createFakeSessionUseCases(),
            userUseCases = createFakeUserUseCases(),
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(false, state.canGoBack)
        assertEquals(false, state.canGoForward)
        assertEquals("Complete a workout to build your activity history", state.monthNavigationHint)
    }

    @Test
    fun `selecting a populated day shows only that day's workouts`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val currentMonth = LocalDate(today.year, today.monthNumber, 1)
        val day5 = LocalDate(currentMonth.year, currentMonth.monthNumber, 5)
        val day10 = LocalDate(currentMonth.year, currentMonth.monthNumber, 10)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-a",
                name = "Morning Workout",
                startedAt = LocalDateTime(day5.year, day5.monthNumber, 5, 6, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-b",
                name = "Evening Workout",
                startedAt = LocalDateTime(day5.year, day5.monthNumber, 5, 18, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-c",
                name = "Other Day Workout",
                startedAt = LocalDateTime(day10.year, day10.monthNumber, 10, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.selectDay(day5)
        advanceUntilIdle()

        var state = screenModel.state.value
        assertEquals(day5, state.selectedDay)
        assertEquals(listOf("session-a", "session-b"), state.filteredWorkouts.map { it.sessionId })
        assertEquals(1, state.activeFilterCount)
        assertEquals(2, state.activityDays.first { it.date.toLocalDateTime(tz).date == day5 }.workoutCount)

        screenModel.selectDay(day5)
        advanceUntilIdle()

        state = screenModel.state.value
        assertEquals(null, state.selectedDay)
        assertEquals(3, state.filteredWorkouts.size)
        assertEquals(0, state.activeFilterCount)
    }

    @Test
    fun `selecting an empty day shows a transient message and keeps the full list`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val currentMonth = LocalDate(today.year, today.monthNumber, 1)
        val day5 = LocalDate(currentMonth.year, currentMonth.monthNumber, 5)
        val emptyDay = LocalDate(currentMonth.year, currentMonth.monthNumber, 12)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-a",
                name = "Workout",
                startedAt = LocalDateTime(day5.year, day5.monthNumber, 5, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.selectDay(emptyDay)

        var state = screenModel.state.value
        assertEquals("No workouts on this day", state.emptyDayMessage)
        assertEquals(null, state.selectedDay)
        assertEquals(1, state.filteredWorkouts.size)
        assertEquals(0, state.activeFilterCount)

        advanceUntilIdle()

        state = screenModel.state.value
        assertEquals(null, state.emptyDayMessage)
    }

    @Test
    fun `browsing to another month clears the selected day`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val currentMonth = LocalDate(today.year, today.monthNumber, 1)
        val previousMonth = currentMonth.minus(1, DateTimeUnit.MONTH)
        val day5 = LocalDate(currentMonth.year, currentMonth.monthNumber, 5)
        val sessions = listOf(
            WorkoutSession(
                sessionId = "session-a",
                name = "Workout",
                startedAt = LocalDateTime(day5.year, day5.monthNumber, 5, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
            WorkoutSession(
                sessionId = "session-b",
                name = "Earlier Workout",
                startedAt = LocalDateTime(previousMonth.year, previousMonth.monthNumber, 20, 12, 0, 0).toInstant(tz),
                status = SessionStatus.COMPLETED,
            ),
        )
        val fakeUserUseCases = createFakeUserUseCases()
        val fakeSessionUseCases = createFakeSessionUseCases(sessions)

        val screenModel = HomeScreenModel(
            sessionUseCases = fakeSessionUseCases,
            userUseCases = fakeUserUseCases,
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.selectDay(day5)
        advanceUntilIdle()
        assertEquals(1, screenModel.state.value.filteredWorkouts.size)

        screenModel.selectMonth(previousMonth)
        advanceUntilIdle()

        val state = screenModel.state.value
        assertEquals(previousMonth, state.selectedMonth)
        assertEquals(null, state.selectedDay)
        assertEquals(null, state.emptyDayMessage)
        assertEquals(2, state.filteredWorkouts.size)
    }

    @Test
    fun `history refresh clears a selected day after its last workout is removed`() = runTest {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val session = WorkoutSession(
            sessionId = "session-today",
            name = "Workout",
            startedAt = LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, 12, 0, 0).toInstant(tz),
            status = SessionStatus.COMPLETED,
        )
        val repository = FakeSessionRepository(listOf(session))
        val screenModel = HomeScreenModel(
            sessionUseCases = createFakeSessionUseCases(repository),
            userUseCases = createFakeUserUseCases(),
            computationDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        screenModel.selectDay(today)
        assertEquals(today, screenModel.state.value.selectedDay)

        repository.replaceSessions(emptyList())
        advanceUntilIdle()

        assertEquals(null, screenModel.state.value.selectedDay)
        assertEquals(0, screenModel.state.value.activeFilterCount)
        assertTrue(screenModel.state.value.filteredWorkouts.isEmpty())
    }

    private fun createFakeUserUseCases(user: User? = null): UserUseCases {
        val repo = FakeUserRepository(user)
        return UserUseCases(
            getUser = GetUserUseCase(repo),
            observeUser = ObserveUserUseCase(repo),
            saveUser = SaveUserUseCase(repo),
            updatePreferences = UpdatePreferencesUseCase(repo),
        )
    }

    private fun createFakeSessionUseCases(sessions: List<WorkoutSession> = emptyList()): SessionUseCases {
        return createFakeSessionUseCases(FakeSessionRepository(sessions))
    }

    private fun createFakeSessionUseCases(repo: WorkoutSessionRepository): SessionUseCases {
        return SessionUseCases(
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
    }
}

private class FakeUserRepository(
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

private class FakeSessionRepository(
    sessions: List<WorkoutSession> = emptyList(),
    private val historyGate: CompletableDeferred<Unit>? = null,
) : WorkoutSessionRepository {
    private val sessionsFlow = MutableStateFlow(sessions)

    fun replaceSessions(sessions: List<WorkoutSession>) {
        sessionsFlow.value = sessions
    }

    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> =
        AppResult.Success(SessionImportResult(sessions.size, 0))
    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<app.kinetic.workout.domain.model.WorkoutTemplate>,
    ): AppResult<SessionImportResult> = importCompletedSessions(sessions)
    override suspend fun getActiveSession(): WorkoutSession? = null
    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = flow {
        historyGate?.await()
        sessionsFlow.collect { sessions ->
            val dateRange = filter.dateRange
            val searchQuery = filter.searchQuery
            emit(sessions.filter { session ->
                (dateRange == null || session.startedAt in dateRange) &&
                    (filter.templateId == null || session.templateId == filter.templateId) &&
                    (filter.status == null || session.status == filter.status) &&
                    (searchQuery == null || listOfNotNull(
                        session.name, session.description, session.notes, session.templateNameSnapshot,
                        *session.exercises.flatMap { exercise ->
                            listOfNotNull(exercise.exercise.name, exercise.notes) + exercise.sets.mapNotNull { it.notes }
                        }.toTypedArray(),
                    ).any { it.contains(searchQuery, ignoreCase = true) })
            }.drop(filter.offset).take(filter.limit ?: Int.MAX_VALUE))
        }
    }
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
