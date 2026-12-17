package app.kinetic.workout.presentation.workout

import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.StaleUserDataWriteException
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.ui.components.SetInputState
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.TimerPreferences
import app.kinetic.workout.domain.model.preferences.RestDurationSource
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.stats.PersonalRecordDimension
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
import app.kinetic.workout.timer.TimerServiceManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveWorkoutScreenModelTest {
    @Test
    fun `PB waits for persisted baseline and ties stay unearned through edit uncheck and relog`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val current = activeSession(exercise).copy(exercises = listOf(ExerciseInSession(exercise = exercise, order = 0,
            sets = listOf(RecordedSet(1, SetType.Normal, 8, 50.0)))))
        val earlier = current.copy(sessionId = "earlier", status = SessionStatus.COMPLETED,
            startedAt = current.startedAt - 120.seconds, endedAt = current.startedAt - 60.seconds)
        val gate = CompletableDeferred<Unit>()
        val repository = FakeActiveSessionRepository(current, listOf(earlier)).apply {
            historyGate = gate
            persistLoggedSets = true
        }
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        runCurrent()
        assertTrue(model.uiState.value.recordDimensions.isEmpty())
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(model.uiState.value.recordDimensions.isEmpty())
        model.logSet(0, 1, 9, 50.0, SetType.Drop, null)
        advanceUntilIdle()
        assertEquals(setOf(PersonalRecordDimension.ESTIMATED_ONE_REP_MAX, PersonalRecordDimension.SET_VOLUME),
            model.uiState.value.recordDimensions.getValue(ActiveSetRecordKey(0, 1)))
        model.deleteSet(0, 1)
        advanceUntilIdle()
        assertTrue(model.uiState.value.recordDimensions.isEmpty())
        model.logSet(0, 1, 8, 50.0, SetType.PR, null)
        advanceUntilIdle()
        assertTrue(model.uiState.value.recordDimensions.isEmpty())
        repository.emitHistory(listOf(earlier.copy(exercises = listOf(earlier.exercises.single().copy(
            sets = listOf(RecordedSet(1, SetType.Normal, 8, 40.0)))))))
        advanceUntilIdle()
        assertEquals(PersonalRecordDimension.entries.toSet(), model.uiState.value.recordDimensions.getValue(ActiveSetRecordKey(0, 1)))
        model.onDispose()
    }

    @Test
    fun `editing a logged set re-saves it at its order without restarting the rest timer`() = runTest {
        val exercise = Exercise("bench", "Bench", defaultRestSeconds = 45)
        val logged = RecordedSet(1, SetType.Normal, 8, 50.0, restTaken = 30.seconds, notes = "kept")
        val current = activeSession(exercise).copy(exercises = listOf(ExerciseInSession(exercise = exercise, order = 0,
            sets = listOf(logged))))
        val earlier = current.copy(sessionId = "earlier", status = SessionStatus.COMPLETED,
            startedAt = current.startedAt - 120.seconds, endedAt = current.startedAt - 60.seconds)
        val repository = FakeActiveSessionRepository(current, listOf(earlier)).apply { persistLoggedSets = true }
        val timers = FakeTimerServiceManager()
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), timers, timerUser(0))
        advanceUntilIdle()
        assertTrue(model.uiState.value.recordDimensions.isEmpty())
        model.editLoggedSet(0, 1, RecordedSet(id = 1, setType = SetType.Drop, reps = 10, weightKg = 55.0, rpe = 8.0))
        advanceUntilIdle()
        assertEquals(RecordedSet(1, SetType.Drop, 10, 55.0, rpe = 8.0, restTaken = 30.seconds, notes = "kept"),
            repository.getActiveSession()!!.exercises.single().sets.single())
        assertEquals(PersonalRecordDimension.entries.toSet(), model.uiState.value.recordDimensions.getValue(ActiveSetRecordKey(0, 1)))
        assertTrue(timers.startedDurations.isEmpty())
        assertFalse(model.timerState.value.isTimerRunning)
        // Invalid input (rejected by the row, or by the logging rules) never overwrites the stored set.
        val calls = repository.logSetCalls
        model.editLoggedSet(0, 1, null)
        assertEquals("Enter valid values to save this set.", model.uiState.value.message)
        model.editLoggedSet(0, 1, RecordedSet(id = 1, reps = 0, weightKg = 55.0))
        advanceUntilIdle()
        assertEquals("Enter valid values to save this set.", model.uiState.value.message)
        model.editLoggedSet(0, 2, RecordedSet(id = 2, reps = 5, weightKg = 55.0))
        advanceUntilIdle()
        assertEquals(calls, repository.logSetCalls)
        assertEquals(10, repository.getActiveSession()!!.exercises.single().sets.single().reps)
        model.editLoggedSet(0, 1, RecordedSet(id = 1, setType = SetType.Drop, reps = 9, weightKg = 55.0))
        advanceUntilIdle()
        assertNull(model.uiState.value.message)
        assertEquals(9, repository.getActiveSession()!!.exercises.single().sets.single().reps)
        assertTrue(timers.startedDurations.isEmpty())
        model.onDispose()
    }

    @Test
    fun `logging a set marks its exercise as last logged and editing does not`() = runTest {
        val bench = Exercise("bench", "Bench")
        val row = Exercise("row", "Row")
        val current = activeSession(bench).copy(exercises = listOf(
            ExerciseInSession(sessionExerciseId = 1, exercise = bench, order = 0, sets = listOf(RecordedSet(1, SetType.Normal, 8, 50.0))),
            ExerciseInSession(sessionExerciseId = 2, exercise = row, order = 1),
        ))
        val repository = FakeActiveSessionRepository(current).apply { persistLoggedSets = true }
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(bench, row)), FakeTimerServiceManager(), timerUser(0))
        advanceUntilIdle()
        assertNull(model.uiState.value.lastLoggedSessionExerciseId)
        model.logSet(exerciseOrder = 1, setOrder = 1, reps = 10, weightKg = 40.0, setType = SetType.Normal, rpe = null)
        advanceUntilIdle()
        assertEquals(2L, model.uiState.value.lastLoggedSessionExerciseId)
        model.editLoggedSet(0, 1, RecordedSet(id = 1, reps = 9, weightKg = 50.0))
        advanceUntilIdle()
        assertEquals(2L, model.uiState.value.lastLoggedSessionExerciseId)
        model.onDispose()
    }

    @Test
    fun `editing a logged bodyweight set keeps its original bodyweight snapshot`() = runTest {
        for (id in listOf("plain", "builtin-weighted-pull-up")) {
            val exercise = Exercise(id, "Body", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT), defaultRestSeconds = 0)
            val added = if (id == "plain") 0.0 else 20.0
            val session = activeSession(exercise).let { it.copy(exercises = listOf(it.exercises.single().copy(
                sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 80.0 + added, bodyweightKg = 80.0))))) }
            val repository = FakeActiveSessionRepository(session).apply {
                persistLoggedSets = true
                latestBodyweight = AppResult.Success(90.0)
            }
            val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
            advanceUntilIdle()
            model.editLoggedSet(0, 1, RecordedSet(id = 1, reps = 10, weightKg = if (id == "plain") 0.0 else 20.0))
            advanceUntilIdle()
            assertEquals(RecordedSet(id = 1, reps = 10, weightKg = 80.0 + added, bodyweightKg = 80.0),
                repository.getActiveSession()!!.exercises.single().sets.single())
            if (id != "plain") {
                model.editLoggedSet(0, 1, RecordedSet(id = 1, reps = 10, weightKg = 25.0))
                advanceUntilIdle()
                assertEquals(RecordedSet(id = 1, reps = 10, weightKg = 105.0, bodyweightKg = 80.0),
                    repository.getActiveSession()!!.exercises.single().sets.single())
            }
            model.onDispose()
        }
    }

    @Test
    fun `reopening finish refreshes elapsed time and sets but keeps edits only in this workout`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val session = activeSession(exercise).copy(startedAt = kotlinx.datetime.Clock.System.now() - 61.seconds)
        val repository = FakeActiveSessionRepository(session)
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.openFinishReview()
        val initial = model.uiState.value.finishReview!!
        model.editFinishReview("Edited", "Note", initial.durationSeconds)
        model.dismissFinishReview()
        assertNull(model.uiState.value.finishReview)

        val row = session.exercises.single()
        val updated = session.copy(startedAt = session.startedAt - 120.seconds,
            exercises = listOf(row.copy(sets = row.sets + row.sets.single().copy(id = 2))))
        repository.emitActive(updated)
        advanceUntilIdle()
        model.openFinishReview()
        val refreshed = model.uiState.value.finishReview!!
        assertEquals("Edited", refreshed.name)
        assertEquals("Note", refreshed.notes)
        assertTrue(refreshed.preciseDuration >= initial.preciseDuration + 120.seconds)
        assertEquals(2, model.uiState.value.session!!.exercises.single().sets.size)

        model.editFinishReview("Edited", "Note", 300)
        model.dismissFinishReview()
        model.openFinishReview()
        assertEquals(300.seconds, model.uiState.value.finishReview!!.preciseDuration)
        val invalid = ReviewDurationInput("1", "70")
        model.editFinishReview("Edited", "Note", invalid.seconds, invalid)
        model.dismissFinishReview()
        model.openFinishReview()
        assertEquals(invalid, model.uiState.value.finishReview!!.editedDuration)
        model.confirmFinishReview()
        advanceUntilIdle()
        assertNull(repository.completedSession)

        model.dismissFinishReview()
        repository.emitActive(session.copy(sessionId = "next"))
        advanceUntilIdle()
        model.openFinishReview()
        val next = model.uiState.value.finishReview!!
        assertEquals(session.name, next.name)
        assertEquals("", next.notes)
        assertNull(next.editedDuration)
        model.onDispose()
    }

    @Test
    fun `title and notes edits preserve exact review duration on completion`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise).copy(startedAt = kotlinx.datetime.Clock.System.now() - 61.seconds))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.openFinishReview()
        val review = model.uiState.value.finishReview!!
        model.editFinishReview("Changed title", "Note", review.durationSeconds)
        assertEquals(review.preciseDuration, model.uiState.value.finishReview!!.preciseDuration)
        model.confirmFinishReview()
        advanceUntilIdle()
        assertEquals(repository.completedSession!!.startedAt + review.preciseDuration, repository.completedSession!!.endedAt)
        assertEquals(review.durationSeconds, repository.completedSession!!.actualDuration!!.inWholeSeconds)
        model.onDispose()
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
    fun `uncheck actually deletes persisted rows but relog uses retained snapshot and inputs in KG and LBS`() = runTest {
        for (id in listOf("plain", "builtin-weighted-pull-up")) for (unit in WeightUnit.entries) {
            val exercise = Exercise(id, "Body", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT), defaultRestSeconds = 0)
            val added = if (id == "plain") 0.0 else 20.0
            val snapshot = RecordedSet(id = 1, reps = 8, weightKg = 80.0 + added, bodyweightKg = 80.0)
            val session = activeSession(exercise).let { it.copy(exercises = listOf(it.exercises.single().copy(sets = listOf(snapshot)))) }
            val repository = FakeActiveSessionRepository(session).apply {
                persistLoggedSets = true
                latestBodyweight = AppResult.Success(90.0)
            }
            val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
            advanceUntilIdle()
            var removed = false
            model.uncheckSet(0, 1) { removed = it }
            advanceUntilIdle()
            assertTrue(removed)
            assertTrue(repository.getActiveSession()!!.exercises.single().sets.isEmpty())
            val input = app.kinetic.workout.ui.components.initialSetInputStates(
                ExerciseInSessionUi(session.exercises.single()), AdvancedTrackingMode.NONE, unit,
            ).single().copy(completed = false)
            model.retainSetInputs(0, listOf(input))
            // The navigation owner keeps this model when the workout is minimized/reopened or configured again.
            val reopened = model.retainedSetInputs(session.exercises.single().sessionExerciseId, exercise.id)!!.single()
            assertEquals(input, reopened)
            assertEquals(added, reopened.weightKg)
            val completion = app.kinetic.workout.ui.components.resolveSetCompletion(reopened, null, unit, AdvancedTrackingMode.NONE,
                load = if (id == "plain") app.kinetic.workout.domain.model.ExerciseLoad.BODYWEIGHT else app.kinetic.workout.domain.model.ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT)!!
            model.logSet(0, 1, completion.reps, completion.weightKg, SetType.Normal, null)
            advanceUntilIdle()
            assertEquals(snapshot, repository.getActiveSession()!!.exercises.single().sets.single())
            model.uncheckSet(0, 1)
            advanceUntilIdle()
            model.logSet(0, 1, 10, if (id == "plain") 0.0 else 25.0, SetType.Normal, null)
            advanceUntilIdle()
            assertEquals(if (id == "plain") 80.0 else 105.0, repository.lastLoggedSet!!.weightKg)
            assertEquals(80.0, repository.lastLoggedSet!!.bodyweightKg)
            model.onDispose()
        }
    }

    @Test
    fun `saved unchecked inputs repopulate snapshot cache after active model recreation`() = runTest {
        for (id in listOf("plain", "builtin-weighted-pull-up")) {
            val exercise = Exercise(id, "Body", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT), defaultRestSeconds = 0)
            val added = if (id == "plain") 0.0 else 20.0
            val snapshot = RecordedSet(id = 1, reps = 8, weightKg = 80.0 + added, bodyweightKg = 80.0)
            val session = activeSession(exercise).let { it.copy(exercises = listOf(it.exercises.single().copy(sets = listOf(snapshot)))) }
            val repository = FakeActiveSessionRepository(session).apply { persistLoggedSets = true; latestBodyweight = AppResult.Success(90.0) }
            val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
            advanceUntilIdle()
            val inputs = app.kinetic.workout.ui.components.initialSetInputStates(ExerciseInSessionUi(session.exercises.single()),
                AdvancedTrackingMode.NONE, WeightUnit.LBS).map { it.copy(completed = false) }
            model.uncheckSet(0, 1)
            advanceUntilIdle()
            model.retainSetInputs(0, inputs)
            val encoded = kotlinx.serialization.json.Json.encodeToString(kotlinx.serialization.builtins.ListSerializer(
                app.kinetic.workout.ui.components.SetInputState.serializer()), inputs)
            model.onDispose()
            val restored = kotlinx.serialization.json.Json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(
                app.kinetic.workout.ui.components.SetInputState.serializer()), encoded)
            val reopened = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
            advanceUntilIdle()
            reopened.retainSetInputs(0, restored)
            reopened.logSet(0, 1, 8, added, SetType.Normal, null)
            advanceUntilIdle()
            assertEquals(snapshot, repository.getActiveSession()!!.exercises.single().sets.single())
            reopened.onDispose()
        }
    }

    @Test
    fun `actual checked and unchecked row removal discard snapshots even when a replacement reuses its order`() = runTest {
        for (unchecked in listOf(false, true)) {
            val exercise = Exercise("builtin-weighted-pull-up", "Body", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT), defaultRestSeconds = 0)
            val snapshot = RecordedSet(id = 1, reps = 8, weightKg = 100.0, bodyweightKg = 80.0)
            val session = activeSession(exercise).let { it.copy(exercises = listOf(it.exercises.single().copy(sets = listOf(snapshot)))) }
            val repository = FakeActiveSessionRepository(session).apply { persistLoggedSets = true; latestBodyweight = AppResult.Success(90.0) }
            val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
            advanceUntilIdle()
            if (unchecked) model.uncheckSet(0, 1) else model.deleteSet(0, 1)
            advanceUntilIdle()
            model.retainSetInputs(0, listOf(app.kinetic.workout.ui.components.SetInputState(setOrder = 1, weightKg = 20.0)))
            model.discardSetDraft(0, 1)
            assertTrue(model.retainedSetInputs(session.exercises.single().sessionExerciseId, exercise.id)!!.isEmpty())
            model.logSet(0, 1, 8, 20.0, SetType.Normal, null)
            advanceUntilIdle()
            assertEquals(110.0, repository.lastLoggedSet!!.weightKg)
            assertEquals(90.0, repository.lastLoggedSet!!.bodyweightKg)
            model.onDispose()
        }
    }

    @Test
    fun `failed uncheck or relog cannot drop the original bodyweight snapshot`() = runTest {
        val exercise = Exercise("builtin-weighted-pull-up", "Body", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT), defaultRestSeconds = 0)
        val snapshot = RecordedSet(id = 1, reps = 8, weightKg = 100.0, bodyweightKg = 80.0)
        val session = activeSession(exercise).let { it.copy(exercises = listOf(it.exercises.single().copy(sets = listOf(snapshot)))) }
        val repository = FakeActiveSessionRepository(session).apply { persistLoggedSets = true; latestBodyweight = AppResult.Success(90.0) }
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        repository.failSetDeletion = true
        var removed = true
        model.uncheckSet(0, 1) { removed = it }
        advanceUntilIdle()
        assertFalse(removed)
        assertEquals(snapshot, repository.getActiveSession()!!.exercises.single().sets.single())
        repository.failSetDeletion = false
        model.uncheckSet(0, 1)
        advanceUntilIdle()
        repository.failSetLogging = true
        model.logSet(0, 1, 8, 20.0, SetType.Normal, null)
        advanceUntilIdle()
        assertTrue(repository.getActiveSession()!!.exercises.single().sets.isEmpty())
        repository.failSetLogging = false
        model.logSet(0, 1, 8, 20.0, SetType.Normal, null)
        advanceUntilIdle()
        assertEquals(snapshot, repository.getActiveSession()!!.exercises.single().sets.single())
        model.onDispose()
    }

    @Test
    fun `unchecked snapshots follow occurrence reorder but are cleared on identity or session changes`() = runTest {
        val exercise = Exercise("builtin-weighted-pull-up", "Body", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT), defaultRestSeconds = 0)
        val snapshot = RecordedSet(id = 1, reps = 8, weightKg = 100.0, bodyweightKg = 80.0)
        val session = activeSession(exercise).let { it.copy(exercises = listOf(it.exercises.single().copy(sets = listOf(snapshot)))) }
        val repository = FakeActiveSessionRepository(session).apply { persistLoggedSets = true; latestBodyweight = AppResult.Success(90.0) }
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.uncheckSet(0, 1)
        advanceUntilIdle()
        repository.emitActive(model.uiState.value.session!!.let { it.copy(exercises = listOf(it.exercises.single().copy(order = 2))) })
        advanceUntilIdle()
        model.logSet(2, 1, 8, 20.0, SetType.Normal, null)
        advanceUntilIdle()
        assertEquals(snapshot, repository.lastLoggedSet)
        model.uncheckSet(2, 1)
        advanceUntilIdle()
        model.retainSetInputs(2, listOf(app.kinetic.workout.ui.components.SetInputState(setOrder = 1, weightKg = 20.0)))
        val swapped = exercise.copy(id = "builtin-weighted-push-up")
        repository.emitActive(model.uiState.value.session!!.let { it.copy(exercises = listOf(it.exercises.single().copy(exercise = swapped))) })
        advanceUntilIdle()
        assertNull(model.retainedSetInputs(session.exercises.single().sessionExerciseId, exercise.id))
        model.logSet(2, 1, 8, 20.0, SetType.Normal, null)
        advanceUntilIdle()
        assertEquals(90.0, repository.lastLoggedSet!!.bodyweightKg)
        model.uncheckSet(2, 1)
        advanceUntilIdle()
        repository.latestBodyweight = AppResult.Success(95.0)
        repository.emitActive(model.uiState.value.session!!.copy(sessionId = "new-session"))
        advanceUntilIdle()
        model.logSet(2, 1, 8, 20.0, SetType.Normal, null)
        advanceUntilIdle()
        assertEquals(95.0, repository.lastLoggedSet!!.bodyweightKg)
        model.onDispose()
    }

    @Test
    fun `bodyweight logs snapshot latest or zero and relog never doubles performed load`() = runTest {
        for (id in listOf("plain", "builtin-weighted-pull-up")) {
            val exercise = Exercise(id, "Body", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT))
            val repository = FakeActiveSessionRepository(activeSession(exercise))
            val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
            advanceUntilIdle()
            val added = if (id == "plain") 0.0 else 20.0
            model.logSet(0, 2, 8, added, SetType.Normal, null)
            advanceUntilIdle()
            assertEquals(added, repository.lastLoggedSet!!.weightKg)
            assertEquals(0.0, repository.lastLoggedSet!!.bodyweightKg)
            repository.latestBodyweight = AppResult.Success(80.0)
            model.logSet(0, 3, 8, added, SetType.Normal, null)
            advanceUntilIdle()
            val snapshot = repository.lastLoggedSet!!
            assertEquals(80.0 + added, snapshot.weightKg)
            assertEquals(80.0, snapshot.bodyweightKg)
            val current = model.uiState.value.session!!
            repository.emitActive(current.copy(exercises = listOf(current.exercises.single().copy(sets = listOf(snapshot)))))
            advanceUntilIdle()
            repository.latestBodyweight = AppResult.Success(90.0)
            model.logSet(0, 3, 10, added, SetType.Normal, 8.5)
            advanceUntilIdle()
            assertEquals(80.0 + added, repository.lastLoggedSet!!.weightKg)
            assertEquals(80.0, repository.lastLoggedSet!!.bodyweightKg)
            model.onDispose()
        }
    }

    @Test
    fun `bodyweight query failure does not silently log zero`() = runTest {
        val exercise = Exercise("plain", "Body", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT))
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        repository.latestBodyweight = AppResult.Error(DomainError.StorageError)
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.logSet(0, 2, 8, 0.0, SetType.Normal, null)
        advanceUntilIdle()
        assertEquals(0, repository.logSetCalls)
        assertEquals("Could not log set. Please try again.", model.uiState.value.message)
        assertFalse(model.uiState.value.isBusy)
        model.onDispose()
    }

    @Test
    fun `logging and editing zero load succeed while unsafe new loads leave the session unchanged`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        val before = model.uiState.value.session
        val results = mutableListOf<Boolean>()
        for (load in listOf(null, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            model.logSet(0, 2, 8, load, SetType.Normal, null, results::add)
            advanceUntilIdle()
            assertEquals(before, model.uiState.value.session)
        }
        assertEquals(List(5) { false }, results)
        assertEquals(0, repository.logSetCalls)
        model.logSet(0, 2, 8, 0.0, SetType.Normal, 8.0, results::add)
        advanceUntilIdle()
        model.logSet(0, 2, 10, 0.0, SetType.Normal, 8.5, results::add)
        advanceUntilIdle()
        assertEquals(listOf(true, true), results.takeLast(2))
        assertEquals(2, repository.logSetCalls)
        val saved = repository.lastLoggedSet!!
        assertEquals(0.0, saved.weightKg)
        assertEquals(10, saved.reps)
        assertEquals(8.5, saved.rpe)
        model.onDispose()
    }

    @Test
    fun `failed photo write retains drafts and prevents completion until retry succeeds`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.openFinishReview()
        model.editFinishReview("Reviewed", "", 120)
        val photos = listOf("check_in_photos/photo_front.jpg")
        repository.failPhotoWrite = true
        model.updateWorkoutPhotos(photos)
        advanceUntilIdle()
        assertEquals(photos, model.uiState.value.photoDrafts)
        model.confirmFinishReview()
        advanceUntilIdle()
        assertNull(repository.completedSession)
        assertFalse(model.uiState.value.isBusy)
        assertTrue(model.uiState.value.message!!.contains("Could not save photos"))
        repository.failPhotoWrite = false
        model.confirmFinishReview()
        advanceUntilIdle()
        assertEquals(photos, repository.completedSession!!.photoUris)
        model.onDispose()
    }

    @Test
    @Suppress("LongMethod") // Exercise review choice and both invalidation boundaries with one suspended template fixture.
    fun `review requires structural choice and suspended confirmation cannot cross session or clear boundaries`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val template = app.kinetic.workout.domain.model.WorkoutTemplate("template", "Template", exercises = listOf(
            app.kinetic.workout.domain.model.ExerciseInTemplate(exercise, 0)))
        var templateGate: CompletableDeferred<Unit>? = null
        val templates = object : app.kinetic.workout.domain.repository.WorkoutTemplateRepository {
            override fun getAllTemplates() = flowOf(listOf(template))
            override suspend fun getTemplateById(id: String): AppResult<app.kinetic.workout.domain.model.WorkoutTemplate> {
                templateGate?.await()
                return AppResult.Success(template)
            }
            override suspend fun createTemplate(template: app.kinetic.workout.domain.model.WorkoutTemplate) = error("unexpected")
            override suspend fun updateTemplate(template: app.kinetic.workout.domain.model.WorkoutTemplate) = error("must be atomic with completion")
            override suspend fun deleteTemplate(id: String) = error("unexpected")
        }
        val cases = app.kinetic.workout.domain.usecase.TemplateUseCases(
            app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase(templates),
            app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase(templates),
            app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase(templates),
            app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase(templates),
            app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase(templates))
        val original = activeSession(exercise).copy(templateId = "template")
        val repository = FakeActiveSessionRepository(original)
        val coordinator = UserDataWriteCoordinator()
        val model = ActiveWorkoutScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), FakeTimerServiceManager(),
            userUseCases(), templateUseCases = cases, writeCoordinator = coordinator,
            computationDispatcher = testDispatcher)
        advanceUntilIdle()
        model.retainSetStructure(original.exercises.single().sessionExerciseId, listOf(
            WorkoutSetStructure(1, SetType.Normal), WorkoutSetStructure(2, SetType.Failure)))
        model.openFinishReview()
        model.editFinishReview("Reviewed", "", 180)
        assertNull(repository.completedSession)
        model.confirmFinishReview()
        advanceUntilIdle()
        assertTrue(model.uiState.value.finishReview!!.templateChoiceRequired)
        assertNull(repository.completedSession)
        assertNull(repository.reviewedTemplate)
        model.confirmFinishReview(updateTemplate = true)
        advanceUntilIdle()
        assertEquals(listOf(SetType.Normal, SetType.Failure), repository.reviewedTemplate!!.exercises.single().setTargets.map { it.setType })
        assertEquals("Reviewed", repository.completedSession!!.name)
        repository.completedSession = null
        val next = original.copy(sessionId = "next")
        repository.emitActive(next)
        advanceUntilIdle()
        model.openFinishReview()
        model.editFinishReview("Stale review", "", 180)
        templateGate = CompletableDeferred()
        model.confirmFinishReview(updateTemplate = false)
        runCurrent()
        repository.emitActive(original.copy(sessionId = "replacement"))
        runCurrent()
        templateGate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(repository.completedSession)
        assertEquals("replacement", model.uiState.value.session?.sessionId)
        assertNull(model.uiState.value.finishReview)
        assertFalse(model.uiState.value.isBusy)
        model.openFinishReview()
        templateGate = CompletableDeferred()
        model.confirmFinishReview(updateTemplate = false)
        runCurrent()
        coordinator.withClear { }
        templateGate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(repository.completedSession)
        assertEquals("replacement", model.uiState.value.session?.sessionId)
        assertFalse(model.uiState.value.isBusy)
        model.onDispose()
    }

    @Test
    fun `finish review never completes before confirmation and failed saves remain editable`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.openFinishReview()
        assertEquals(0, repository.completeSessionCalls)
        assertTrue(model.uiState.value.finishReview != null)
        model.editFinishReview("Reviewed", "Optional note", 120)
        repository.failReviewedCompletion = true
        model.confirmFinishReview()
        advanceUntilIdle()
        assertEquals("Reviewed", model.uiState.value.finishReview?.name)
        assertFalse(model.uiState.value.isBusy)
        assertFalse(model.uiState.value.isCompleting)
        assertTrue(model.uiState.value.message!!.contains("Could not finish"))
        assertEquals(SessionStatus.IN_PROGRESS, model.uiState.value.session?.status)
        repository.failReviewedCompletion = false
        var completed: String? = null
        model.confirmFinishReview(onCompleted = { completed = it })
        advanceUntilIdle()
        assertEquals("Reviewed", repository.completedSession?.name)
        assertEquals("Optional note", repository.completedSession?.notes)
        assertEquals(120.seconds, repository.completedSession?.actualDuration)
        assertEquals(repository.completedSession?.sessionId, completed)
        model.onDispose()
    }

    @Test
    fun `removal targets occurrence preserves survivor logs and waits for pending notes`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val original = activeSession(exercise)
        val survivor = original.exercises.single().copy(sessionExerciseId = 2, order = 1)
        val repository = FakeActiveSessionRepository(original.copy(exercises = original.exercises + survivor))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.notesWriteGate = gate
        model.updateExerciseNotesById(2, "Keep this note")
        runCurrent()
        model.removeExercise(1)
        runCurrent()
        assertEquals(2, model.uiState.value.session?.exercises?.size)
        gate.complete(Unit)
        advanceUntilIdle()
        val remaining = model.uiState.value.session!!.exercises.single()
        assertEquals(2L, remaining.sessionExerciseId)
        assertEquals(0, remaining.order)
        assertEquals(survivor.sets, remaining.sets)
        assertEquals("Keep this note", remaining.notes)
        assertTrue(model.uiState.value.notesDrafts.isEmpty())
        assertFalse(model.uiState.value.isBusy)
        model.onDispose()
    }

    @Test
    fun `failed removal retains exercise logs and retryable note drafts`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val original = activeSession(exercise)
        val repository = FakeActiveSessionRepository(original).apply { failSessionUpdate = true; failNotes = true }
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.updateExerciseNotesById(1, "Unsaved note")
        advanceUntilIdle()
        model.removeExercise(1)
        advanceUntilIdle()
        assertEquals(original, model.uiState.value.session)
        assertEquals("Unsaved note", model.uiState.value.notesDrafts[1])
        assertEquals("Could not remove exercise. Please try again.", model.uiState.value.message)
        repository.failSessionUpdate = false
        model.removeExercise(1)
        advanceUntilIdle()
        assertTrue(model.uiState.value.session!!.exercises.isEmpty())
        assertTrue(model.uiState.value.notesDrafts.isEmpty())
        model.onDispose()
    }

    @Test
    fun `creating an exercise persists it and adds it to the active session`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeActiveSessionRepository(activeSession(existing))
        val exerciseRepository = FakeActiveExerciseRepository(listOf(existing))
        val screenModel = activeScreenModel(sessionRepository, exerciseRepository)
        advanceUntilIdle()

        val created = Exercise(id = "created", name = "Created")
        screenModel.createExerciseForSession(created)
        advanceUntilIdle()

        assertEquals(listOf(created), exerciseRepository.createdExercises)
        assertEquals("created", sessionRepository.addedExerciseId)
        assertEquals(
            listOf("existing", "created"),
            screenModel.uiState.value.session?.exercises?.map { it.exercise.id },
        )
        screenModel.onDispose()
    }

    @Test
    fun `failed finish or discard keeps the running rest timer`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise)).apply {
            failReviewedCompletion = true
            failSessionDeletion = true
        }
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        runCurrent()
        model.startRestTimer(90)
        model.openFinishReview()
        model.editFinishReview("Workout", "", 120)
        model.confirmFinishReview()
        runCurrent()
        assertTrue(model.uiState.value.message!!.contains("Could not finish"))
        assertTrue(model.timerState.value.isTimerRunning)
        model.dismissFinishReview()
        model.discardSession()
        runCurrent()
        assertEquals("Could not discard workout. Please try again.", model.uiState.value.message)
        assertTrue(model.timerState.value.isTimerRunning)
        repository.failSessionDeletion = false
        model.discardSession()
        runCurrent()
        assertFalse(model.timerState.value.isTimerRunning)
        model.onDispose()
    }

    @Test
    fun `summary reload for the same workout keeps unsaved recap notes`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise).copy(notes = "saved"))
        val templates = object : app.kinetic.workout.domain.repository.WorkoutTemplateRepository {
            override fun getAllTemplates(): Flow<List<app.kinetic.workout.domain.model.WorkoutTemplate>> = flowOf(emptyList())
            override suspend fun getTemplateById(id: String): AppResult<app.kinetic.workout.domain.model.WorkoutTemplate> =
                AppResult.Error(DomainError.TemplateError.NotFound)
            override suspend fun createTemplate(template: app.kinetic.workout.domain.model.WorkoutTemplate): AppResult<Unit> =
                AppResult.Success(Unit)
            override suspend fun updateTemplate(template: app.kinetic.workout.domain.model.WorkoutTemplate): AppResult<Unit> =
                AppResult.Success(Unit)
            override suspend fun deleteTemplate(id: String): AppResult<Unit> = AppResult.Success(Unit)
        }
        val model = WorkoutSummaryScreenModel(
            computationDispatcher = StandardTestDispatcher(testScheduler),
            sessionUseCases = SessionUseCases(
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
            ),
            templateUseCases = app.kinetic.workout.domain.usecase.TemplateUseCases(
                getAll = app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase(templates),
                getById = app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase(templates),
                create = app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase(templates),
                update = app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase(templates),
                delete = app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase(templates),
            ),
            userUseCases = userUseCases(),
        )
        model.loadSummary("active-session")
        advanceUntilIdle()
        assertEquals("saved", model.state.value.workoutNotes)
        model.updateNotes("typed before recreation")
        model.loadSummary("active-session")
        advanceUntilIdle()
        assertFalse(model.state.value.isLoading)
        assertEquals("typed before recreation", model.state.value.workoutNotes)
        model.loadSummary("missing")
        advanceUntilIdle()
        assertEquals("Workout not found", model.state.value.message)
        model.onDispose()
    }

    @Test
    fun `picker changes survive model recreation without replacing running clock`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val userRepository = FakeActiveUserRepository(timerUser(90))
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), userRepository = userRepository)
        advanceUntilIdle()
        model.startRestTimer(30)
        model.rememberTimerSelection(TimerMode.STOPWATCH, 125)
        model.setShowTimerSheet(false)
        runCurrent()
        assertEquals(TimerMode.TIMER, model.timerState.value.timerMode)
        assertEquals(30, model.timerState.value.restTimerTotalSeconds)
        assertEquals(TimerMode.STOPWATCH, model.uiState.value.pickerMode)
        assertEquals(125, userRepository.user.value.preferences.timer.pickerDurationSeconds)
        model.onDispose()
        val reopened = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), userRepository = userRepository)
        advanceUntilIdle()
        assertEquals(TimerMode.STOPWATCH, reopened.uiState.value.pickerMode)
        assertEquals(125, reopened.uiState.value.pickerDurationSeconds)
        assertFalse(reopened.timerState.value.isTimerRunning)
        reopened.onDispose()
    }

    @Test
    fun `picker callbacks queued before clear cannot change reset preferences`() = runTest {
        val coordinator = UserDataWriteCoordinator()
        val exercise = Exercise("bench", "Bench")
        val users = FakeActiveUserRepository(timerUser(90), coordinator)
        val firstWrite = CompletableDeferred<Unit>()
        users.preferencesWriteGate = firstWrite
        val model = activeScreenModel(
            FakeActiveSessionRepository(activeSession(exercise)), FakeActiveExerciseRepository(listOf(exercise)),
            userRepository = users, writeCoordinator = coordinator,
        )
        advanceUntilIdle()
        model.rememberTimerSelection(TimerMode.STOPWATCH, 125)
        runCurrent()
        assertEquals(1, users.preferenceGenerations.size)
        model.rememberTimerSelection(TimerMode.TIMER, 240)
        runCurrent()
        val reset = timerUser(60)
        val clear = launch { coordinator.withClear { users.user.value = reset } }
        runCurrent()
        firstWrite.complete(Unit)
        advanceUntilIdle()
        clear.join()
        assertEquals(listOf(0L, 0L), users.preferenceGenerations)
        assertEquals(reset, users.user.value)
        assertEquals(TimerMode.TIMER, model.uiState.value.pickerMode)
        assertEquals(60, model.uiState.value.pickerDurationSeconds)
        assertNull(model.uiState.value.message)
        model.onDispose()
    }

    @Test
    fun `automatic stopwatch resets only after successful logging and never after unchecking`() = runTest {
        val exercise = Exercise("bench", "Bench", defaultRestSeconds = 120)
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), user = timerUser(90).copy(
            preferences = KineticPreferences(timer = TimerPreferences(autoStartStopwatch = true)),
        ))
        advanceUntilIdle()
        repository.failSetLogging = true
        model.logSet(0, 1, 8, 60.0, SetType.Normal, null)
        runCurrent()
        assertFalse(model.timerState.value.isTimerRunning)
        repository.failSetLogging = false
        model.logSet(0, 1, 8, 60.0, SetType.Normal, null)
        runCurrent()
        assertEquals(TimerMode.STOPWATCH, model.timerState.value.timerMode)
        assertTrue(model.timerState.value.isTimerRunning)
        model.pauseRestTimer()
        model.logSet(0, 2, 8, 60.0, SetType.Normal, null)
        runCurrent()
        assertFalse(model.timerState.value.isTimerPaused)
        assertEquals(0, model.timerState.value.restTimerSeconds)
        model.stopRestTimer()
        model.deleteSet(0, 1)
        runCurrent()
        assertFalse(model.timerState.value.isTimerRunning)
        model.onDispose()
    }

    @Test
    fun `cleared notes persist immediately and failed saves keep a retryable occurrence draft`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val session = activeSession(exercise).let { it.copy(exercises = it.exercises.map { row -> row.copy(notes = "Old") }) }
        val repository = FakeActiveSessionRepository(session)
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        val id = session.exercises.single().sessionExerciseId
        model.updateExerciseNotesById(id, "")
        runCurrent()
        assertNull(repository.getActiveSession()?.exercises?.single()?.notes)
        assertTrue(model.uiState.value.notesDrafts.isEmpty())
        repository.failNotes = true
        model.updateExerciseNotesById(id, "Retry")
        runCurrent()
        assertEquals("Retry", model.uiState.value.notesDrafts[id])
        assertEquals("Could not save notes. Tap Done to retry.", model.uiState.value.message)
        repository.failNotes = false
        model.updateExerciseNotesById(id, "Retry")
        runCurrent()
        assertEquals("Retry", repository.getActiveSession()?.exercises?.single()?.notes)
        assertTrue(model.uiState.value.notesDrafts.isEmpty())
        model.onDispose()
        val reopened = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        assertEquals("Retry", reopened.uiState.value.session?.exercises?.single()?.notes)
        reopened.onDispose()
    }

    @Test
    fun `queued note writes save latest draft to stable occurrence after reorder`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val session = activeSession(exercise).copy(exercises = listOf(
            ExerciseInSession(sessionExerciseId = 1, exercise = exercise, order = 0),
            ExerciseInSession(sessionExerciseId = 2, exercise = exercise, order = 1),
        ))
        val repository = FakeActiveSessionRepository(session)
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.updateExerciseNotesById(1, "First")
        model.updateExerciseNotesById(1, "Second")
        model.updateExerciseNotesById(1, "")
        repository.emitActive(session.copy(exercises = session.exercises.reversed().mapIndexed { i, row -> row.copy(order = i) }))
        runCurrent()
        assertEquals(listOf<String?>(null), repository.updatedExerciseNotes)
        assertTrue(repository.getActiveSession()!!.exercises.all { it.notes == null })
        model.onDispose()
    }

    @Test
    fun `finish waits for suspended note save and flushes newer draft before completing`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val session = activeSession(exercise).copy(exercises = listOf(
            activeSession(exercise).exercises.single(),
            ExerciseInSession(sessionExerciseId = 2, exercise = exercise, order = 1),
        ))
        val repository = FakeActiveSessionRepository(session)
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.notesWriteGate = gate
        model.updateExerciseNotesById(1, "First")
        runCurrent()
        model.updateExerciseNotesById(1, "Latest")
        model.updateExerciseNotesById(2, "Other occurrence")
        repository.emitActive(session.copy(exercises = session.exercises.reversed().mapIndexed { index, row -> row.copy(order = index) }))
        runCurrent()
        var completedId: String? = null
        model.completeSession { completedId = it }
        assertTrue(model.uiState.value.isCompleting)
        model.updateExerciseNotesById(1, "Rejected during finish")
        runCurrent()
        assertEquals(0, repository.completeSessionCalls)
        assertEquals("Latest", model.uiState.value.notesDrafts[1])
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repository.completeSessionCalls)
        assertEquals(session.sessionId, completedId)
        assertEquals(mapOf(1L to "Latest", 2L to "Other occurrence"), repository.completedSession?.exercises?.associate { it.sessionExerciseId to it.notes })
        assertEquals(listOf<String?>("First", "Latest", "Other occurrence"), repository.updatedExerciseNotes)
        assertFalse(model.uiState.value.isCompleting)
        model.onDispose()
    }

    @Test
    fun `failed draft blocks finish stays editable and is retried on next finish`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        repository.failNotes = true
        model.updateExerciseNotesById(1, "Failed draft")
        runCurrent()
        model.completeSession()
        runCurrent()
        assertEquals(0, repository.completeSessionCalls)
        assertEquals(SessionStatus.IN_PROGRESS, model.uiState.value.session?.status)
        assertEquals("Failed draft", model.uiState.value.notesDrafts[1])
        assertFalse(model.uiState.value.isBusy)
        assertFalse(model.uiState.value.isCompleting)
        assertEquals("Could not save notes. Try finishing again.", model.uiState.value.message)
        model.updateExerciseNotesById(1, "Edited after failure")
        runCurrent()
        assertEquals("Edited after failure", model.uiState.value.notesDrafts[1])
        repository.failNotes = false
        model.completeSession()
        advanceUntilIdle()
        assertEquals(1, repository.completeSessionCalls)
        assertEquals("Edited after failure", repository.completedSession?.exercises?.single()?.notes)
        model.onDispose()
    }

    @Test
    fun `queued notes and finish do not target a replacement session or reset generation`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val coordinator = UserDataWriteCoordinator()
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), writeCoordinator = coordinator)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.notesWriteGate = gate
        model.updateExerciseNotesById(1, "Old")
        runCurrent()
        model.updateExerciseNotesById(1, "Old queued")
        model.completeSession()
        runCurrent()
        coordinator.withClear { repository.emitActive(activeSession(exercise).copy(sessionId = "new-session")) }
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(0, repository.completeSessionCalls)
        assertEquals("new-session", model.uiState.value.session?.sessionId)
        assertNull(model.uiState.value.session?.exercises?.single()?.notes)
        assertTrue(model.uiState.value.notesDrafts.isEmpty())
        assertFalse(model.uiState.value.isCompleting)
        model.updateExerciseNotesById(1, "New draft")
        runCurrent()
        assertEquals("New draft", model.uiState.value.session?.exercises?.single()?.notes)
        model.onDispose()
    }

    @Test
    fun `per exercise rest ignores the template rest copied into the workout`() = runTest {
        val exercise = Exercise("bench", "Bench", defaultRestSeconds = 120)
        val repository = FakeActiveSessionRepository(activeSession(exercise).copy(exercises = listOf(
            activeSession(exercise).exercises.single().copy(restBetweenSets = 45.seconds),
        )))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), user = timerUser(75))
        advanceUntilIdle()
        assertEquals(120, model.exerciseRestSeconds(0))
        repository.emitActive(activeSession(exercise.copy(defaultRestSeconds = 150)).copy(exercises = listOf(
            activeSession(exercise.copy(defaultRestSeconds = 150)).exercises.single().copy(restBetweenSets = 45.seconds),
        )))
        advanceUntilIdle()
        assertEquals(150, model.exerciseRestSeconds(0))
        model.onDispose()
    }

    @Test
    fun `per template rest prefers configured occurrence then exercise default without global fallback`() = runTest {
        val exercise = Exercise("bench", "Bench", defaultRestSeconds = 120)
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val user = timerUser(75).copy(preferences = KineticPreferences(
            timer = TimerPreferences(defaultRestTimeSeconds = 75, restDurationSource = RestDurationSource.TEMPLATE),
        ))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), user = user)
        advanceUntilIdle()
        assertEquals(120, model.exerciseRestSeconds(0))
        repository.emitActive(activeSession(exercise).copy(exercises = listOf(
            activeSession(exercise).exercises.single().copy(restBetweenSets = 45.seconds),
        )))
        advanceUntilIdle()
        assertEquals(45, model.exerciseRestSeconds(0))
        repository.emitActive(activeSession(exercise).copy(exercises = listOf(
            activeSession(exercise).exercises.single().copy(restBetweenSets = 0.seconds),
        )))
        advanceUntilIdle()
        assertEquals(120, model.exerciseRestSeconds(0))
        repository.emitActive(activeSession(exercise.copy(defaultRestSeconds = 0)))
        advanceUntilIdle()
        assertEquals(0, model.exerciseRestSeconds(0))
        assertEquals(0, model.exerciseRestSeconds(99))
        model.onDispose()
    }

    @Test
    fun `rest seconds resolve by stable occurrence id regardless of order`() = runTest {
        val first = Exercise("bench", "Bench", defaultRestSeconds = 120)
        val second = Exercise("squat", "Squat", defaultRestSeconds = 75)
        val firstOccurrence = activeSession(first).exercises.single().copy(sessionExerciseId = 11, order = 0)
        val secondOccurrence = activeSession(second).exercises.single().copy(sessionExerciseId = 22, order = 1)
        val session = activeSession(first).copy(exercises = listOf(firstOccurrence, secondOccurrence))
        val repository = FakeActiveSessionRepository(session)
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(first, second)), user = timerUser(75))
        advanceUntilIdle()

        assertEquals(120, model.exerciseRestSeconds(11L))
        assertEquals(75, model.exerciseRestSeconds(22L))
        assertEquals(0, model.exerciseRestSeconds(99L))

        repository.emitActive(
            session.copy(exercises = listOf(secondOccurrence.copy(order = 0), firstOccurrence.copy(order = 1))),
        )
        advanceUntilIdle()
        assertEquals(120, model.exerciseRestSeconds(11L))
        assertEquals(75, model.exerciseRestSeconds(22L))
        model.onDispose()
    }

    @Test
    fun `exercise rest update reports failure without applying and persists zero on success`() = runTest {
        val exercise = Exercise("bench", "Bench", defaultRestSeconds = 120)
        val session = activeSession(exercise)
        val repository = FakeActiveSessionRepository(
            session.copy(exercises = listOf(session.exercises.single().copy(restBetweenSets = 90.seconds))),
        )
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), user = timerUser(75))
        advanceUntilIdle()
        val occurrenceId = model.uiState.value.session?.exercises?.single()?.sessionExerciseId
            ?: error("active occurrence missing")

        var saved = false
        var failed = false
        repository.failExerciseRest = true
        model.updateExerciseRest(occurrenceId, 60, onSaved = { saved = true }, onFailure = { failed = true })
        advanceUntilIdle()

        assertTrue(failed)
        assertFalse(saved)
        assertEquals(listOf(occurrenceId to 60), repository.exerciseRestUpdates)
        assertEquals(90.seconds, model.uiState.value.session?.exercises?.single()?.restBetweenSets)

        repository.failExerciseRest = false
        saved = false
        failed = false
        model.updateExerciseRest(occurrenceId, 0, onSaved = { saved = true }, onFailure = { failed = true })
        advanceUntilIdle()

        assertTrue(saved)
        assertFalse(failed)
        assertEquals(listOf(occurrenceId to 60, occurrenceId to 0), repository.exerciseRestUpdates)
        assertEquals(0.seconds, model.uiState.value.session?.exercises?.single()?.restBetweenSets)
        model.onDispose()
    }

    @Test
    fun `weight unit choices update the persisted global preference`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val userRepository = FakeActiveUserRepository(
            timerUser(defaultRestSeconds = 90).copy(
                preferences = KineticPreferences(user = UserPreferences(weightUnit = WeightUnit.KG)),
            ),
        )
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(activeSession(exercise)),
            FakeActiveExerciseRepository(listOf(exercise)),
            userRepository = userRepository,
        )
        advanceUntilIdle()

        screenModel.updateWeightUnit(WeightUnit.LBS)
        advanceUntilIdle()
        assertEquals(WeightUnit.LBS, userRepository.user.value.preferences.user.weightUnit)
        assertEquals(WeightUnit.LBS, screenModel.uiState.value.weightUnit)

        screenModel.updateWeightUnit(WeightUnit.KG)
        advanceUntilIdle()
        assertEquals(WeightUnit.KG, userRepository.user.value.preferences.user.weightUnit)
        assertEquals(WeightUnit.KG, screenModel.uiState.value.weightUnit)
        screenModel.onDispose()
    }

    @Test
    fun `failed weight unit update retains the persisted unit and reports the failure`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val userRepository = FakeActiveUserRepository(
            timerUser(defaultRestSeconds = 90).copy(
                preferences = KineticPreferences(user = UserPreferences(weightUnit = WeightUnit.KG)),
            ),
        ).apply { failUpdates = true }
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(activeSession(exercise)),
            FakeActiveExerciseRepository(listOf(exercise)),
            userRepository = userRepository,
        )
        advanceUntilIdle()

        screenModel.updateWeightUnit(WeightUnit.LBS)
        advanceUntilIdle()

        assertEquals(WeightUnit.KG, userRepository.user.value.preferences.user.weightUnit)
        assertEquals(WeightUnit.KG, screenModel.uiState.value.weightUnit)
        assertEquals("Could not update weight unit. Please try again.", screenModel.uiState.value.message)
        screenModel.onDispose()
    }

    @Test
    fun `set logging rejects invalid requests queues quick taps and reports persistence failure`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeActiveSessionRepository(activeSession(exercise)).apply { persistLoggedSets = true }
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        val results = mutableListOf<Boolean>()

        screenModel.logSet(0, 2, 8, Double.NaN, SetType.Normal, null, results::add)
        screenModel.logSet(0, 2, 8, 60.0, SetType.Normal, null, results::add)
        screenModel.logSet(0, 3, 8, 65.0, SetType.Normal, null, results::add)
        assertTrue(screenModel.uiState.value.isBusy)
        advanceUntilIdle()

        assertEquals(listOf(false, true, true), results)
        assertEquals(2, repository.logSetCalls)
        assertEquals(listOf(2, 3), screenModel.uiState.value.session?.exercises?.single()?.sets?.map { it.id }?.filter { it >= 2 })

        repository.failSetLogging = true
        screenModel.logSet(0, 4, 8, 70.0, SetType.Normal, null, results::add)
        advanceUntilIdle()

        assertEquals(false, results.last())
        assertEquals(3, repository.logSetCalls)
        assertEquals(false, screenModel.uiState.value.isBusy)
        screenModel.onDispose()
    }

    @Test
    fun `unchecking a set whose log is still in flight removes it after the log lands`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeActiveSessionRepository(activeSession(exercise)).apply { persistLoggedSets = true }
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        val results = mutableListOf<Boolean>()

        screenModel.logSet(0, 5, 8, 60.0, SetType.Normal, null, results::add)
        screenModel.uncheckSet(0, 5, results::add)
        advanceUntilIdle()

        assertEquals(listOf(true, true), results)
        assertTrue(screenModel.uiState.value.session?.exercises?.single()?.sets.orEmpty().none { it.id == 5 })
        assertFalse(screenModel.uiState.value.isBusy)
        screenModel.onDispose()
    }

    @Test
    fun `discard waits for an in flight set write instead of being dropped`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        val results = mutableListOf<Boolean>()

        screenModel.logSet(0, 2, 8, 60.0, SetType.Normal, null, results::add)
        screenModel.discardSession()
        advanceUntilIdle()

        assertEquals(listOf(true), results)
        assertEquals(null, screenModel.uiState.value.session)
        assertFalse(screenModel.uiState.value.isBusy)
        screenModel.onDispose()
    }

    @Test
    fun `discard during finish reports why it did not run`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()

        screenModel.completeSession()
        screenModel.discardSession()

        assertEquals("Could not discard while saving. Try again.", screenModel.uiState.value.message)
        screenModel.onDispose()
    }

    @Test
    fun `finish remains blocked until an in flight set save completes`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()

        screenModel.logSet(0, 2, 8, 60.0, SetType.Normal, null)
        assertTrue(screenModel.uiState.value.isBusy)
        assertFalse(screenModel.uiState.value.isCompleting)
        screenModel.updateExerciseNotesById(1, "During set save")
        screenModel.completeSession()
        advanceUntilIdle()

        assertEquals(1, repository.logSetCalls)
        assertEquals(0, repository.completeSessionCalls)
        assertFalse(screenModel.uiState.value.isBusy)
        assertEquals(SessionStatus.IN_PROGRESS, screenModel.uiState.value.session?.status)
        assertEquals("During set save", repository.getActiveSession()?.exercises?.single()?.notes)

        screenModel.completeSession()
        advanceUntilIdle()
        assertEquals(1, repository.completeSessionCalls)
        screenModel.onDispose()
    }

    @Test
    fun `duration set logging passes duration tracking validation`() = runTest {
        val exercise = Exercise(
            id = "treadmill",
            name = "Treadmill Walk",
            trackingType = ExerciseTrackingType.DURATION,
        )
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        val results = mutableListOf<Boolean>()

        screenModel.logSet(
            exerciseOrder = 0,
            setOrder = 1,
            reps = 1,
            weightKg = null,
            setType = SetType.Normal,
            rpe = null,
            onResult = results::add,
            duration = 90.seconds,
        )
        advanceUntilIdle()

        assertEquals(listOf(true), results)
        assertEquals(90.seconds, repository.lastLoggedSet?.duration)
        assertNull(repository.lastLoggedSet?.weightKg)
        assertEquals(1, repository.lastLoggedSet?.reps)
        screenModel.onDispose()
    }

    @Test
    fun `creating an exercise from swap replaces the selected active exercise`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeActiveSessionRepository(activeSession(existing))
        val exerciseRepository = FakeActiveExerciseRepository(listOf(existing))
        val screenModel = activeScreenModel(sessionRepository, exerciseRepository)
        advanceUntilIdle()

        val created = Exercise(id = "created", name = "Created")
        screenModel.createExerciseForSession(created, replaceOrder = 0)
        advanceUntilIdle()

        assertEquals("created", sessionRepository.swappedExerciseId)
        assertEquals(
            listOf("created"),
            screenModel.uiState.value.session?.exercises?.map { it.exercise.id },
        )
        assertEquals(emptyList(), screenModel.uiState.value.session?.exercises?.single()?.sets)
        screenModel.onDispose()
    }

    @Test
    fun `duplicate exercise creation is blocked before coroutine dispatch`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val exerciseRepository = FakeActiveExerciseRepository(listOf(existing))
        val screenModel = activeScreenModel(FakeActiveSessionRepository(activeSession(existing)), exerciseRepository)
        advanceUntilIdle()
        val created = Exercise(id = "created", name = "Created")

        screenModel.createExerciseForSession(created)
        screenModel.createExerciseForSession(created)

        assertTrue(screenModel.uiState.value.isBusy)
        advanceUntilIdle()
        assertEquals(listOf(created), exerciseRepository.createdExercises)
        screenModel.onDispose()
    }

    @Test
    fun `editing an exercise persists the catalog update and refreshes the active session`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeActiveSessionRepository(activeSession(existing))
        val exerciseRepository = FakeActiveExerciseRepository(listOf(existing))
        val screenModel = activeScreenModel(sessionRepository, exerciseRepository)
        advanceUntilIdle()

        val updated = existing.copy(name = "Updated")
        screenModel.updateExercise(updated)
        advanceUntilIdle()

        assertEquals(listOf(updated), exerciseRepository.updatedExercises)
        assertEquals("Updated", screenModel.uiState.value.session?.exercises?.single()?.exercise?.name)
        screenModel.onDispose()
    }

    @Test
    fun `exercise weight unit override persists and refreshes the active session`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val exerciseRepository = FakeActiveExerciseRepository(listOf(existing))
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(activeSession(existing)),
            exerciseRepository,
        )
        advanceUntilIdle()

        screenModel.updateExerciseWeightUnit(existing.id, WeightUnit.LBS)
        advanceUntilIdle()

        assertEquals(WeightUnit.LBS, exerciseRepository.updatedExercises.single().weightUnitOverride)
        assertEquals(
            WeightUnit.LBS,
            screenModel.uiState.value.session?.exercises?.single()?.exercise?.weightUnitOverride,
        )
        screenModel.onDispose()
    }

    @Test
    fun `prior exercise notes load as guidance without changing the current note`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeActiveSessionRepository(activeSession(exercise)).apply {
            lastExerciseNotes = "Keep elbows tucked"
        }
        val screenModel = activeScreenModel(
            sessionRepository,
            FakeActiveExerciseRepository(listOf(exercise)),
        )

        advanceUntilIdle()

        assertEquals("Keep elbows tucked", screenModel.uiState.value.previousNotes[exercise.id])
        assertEquals(listOf(listOf(exercise.id)), sessionRepository.noteBatches)
        assertNull(screenModel.uiState.value.session?.exercises?.single()?.notes)
        assertTrue(sessionRepository.updatedExerciseNotes.isEmpty())
        screenModel.onDispose()
    }

    @Test
    fun `latest performance notes load from any workout while template guidance keeps priority`() = runTest {
        val performed = Exercise(id = "bench", name = "Bench")
        val fresh = Exercise(id = "fly", name = "Fly")
        val template = app.kinetic.workout.domain.model.WorkoutTemplate("template", "Template", exercises = listOf(
            app.kinetic.workout.domain.model.ExerciseInTemplate(performed, 0, notes = "Old template note",
                progressionType = ProgressionType.DOUBLE_PROGRESSION, progressionMinReps = 8, progressionMaxReps = 12,
                progressionIncrementKg = 2.5),
            app.kinetic.workout.domain.model.ExerciseInTemplate(fresh, 1, notes = "Template cue"),
        ))
        val templates = object : app.kinetic.workout.domain.repository.WorkoutTemplateRepository {
            override fun getAllTemplates() = flowOf(listOf(template))
            override suspend fun getTemplateById(id: String) = AppResult.Success(template)
            override suspend fun createTemplate(template: app.kinetic.workout.domain.model.WorkoutTemplate) = error("unexpected")
            override suspend fun updateTemplate(template: app.kinetic.workout.domain.model.WorkoutTemplate) = error("unexpected")
            override suspend fun deleteTemplate(id: String) = error("unexpected")
        }
        val base = activeSession(performed)
        val session = base.copy(
            templateId = "template",
            exercises = base.exercises + ExerciseInSession(sessionExerciseId = 2, exercise = fresh, order = 1),
        )
        // Last performed in an ad-hoc workout outside this template.
        val history = listOf(completedSession("adhoc", "other", performed, 60.0, -1_000).copy(templateId = null),
            completedSession("routine", "template", performed, 70.0, -2_000),
            completedSession("other", "different", fresh, 15.0, -3_000))
        val repository = FakeActiveSessionRepository(session, history).apply { lastExerciseNotes = "Latest note" }
        val model = ActiveWorkoutScreenModel(
            repository, FakeActiveExerciseRepository(listOf(performed, fresh)), FakeTimerServiceManager(), userUseCases(),
            templateUseCases = app.kinetic.workout.domain.usecase.TemplateUseCases(
                app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase(templates),
                app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase(templates),
                app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase(templates),
                app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase(templates),
                app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase(templates),
            ),
            computationDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()

        val state = model.uiState.value
        assertEquals("Latest note", state.previousNotes[performed.id])
        // Template guidance still shows before the historical fallback.
        assertEquals(mapOf(1L to "Old template note", 2L to "Template cue"), state.templateNotes)
        val typed = listOf(SetInputState(1, weight = "62.5", reps = "9", rpe = "8"))
        model.retainSetInputs(0, typed)
        model.reorderExercises(listOf(2L, 1L))
        advanceUntilIdle()
        val moved = model.uiState.value
        assertEquals(60.0, moved.previousSets[1]?.single()?.weightKg)
        assertEquals(70.0, moved.suggestedSets[1]?.single()?.weightKg)
        assertEquals(70.0, moved.progressionSuggestions[1]?.weightKg)
        assertNull(moved.progressionSuggestions[0])
        assertEquals(15.0, moved.previousSets[0]?.single()?.weightKg)
        assertEquals(15.0, moved.suggestedSets[0]?.single()?.weightKg)
        assertEquals(state.templateNotes, moved.templateNotes)
        assertEquals(typed, model.retainedSetInputs(1L, performed.id))
        assertNull(model.retainedSetInputs(2L, fresh.id))
        model.onDispose()
    }

    @Test
    fun `active workout observes only completed history`() = runTest {
        val exercise = Exercise(id = "bench", name = "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()

        assertEquals(listOf(HistoryFilter(status = SessionStatus.COMPLETED)), repository.historyFilters)
        model.onDispose()
    }

    @Test
    fun `adding and replacing exercises refreshes treadmill and weighted history across free and routine sessions`() = runTest {
        val run = Exercise("treadmill", "Treadmill", trackingType = ExerciseTrackingType.DURATION)
        val bench = Exercise("bench", "Bench")
        val duration = RecordedSet(1, reps = 1, weightKg = null, duration = 1234.seconds)
        for ((current, source) in listOf("upper" to null, null to "other", "upper" to "other")) {
            val active = activeSession(bench).copy(templateId = current, exercises = emptyList())
            val previous = completedSession("yesterday", "other", bench, 77.5, -86_400_000).let {
                it.copy(templateId = source, exercises = it.exercises + ExerciseInSession(exercise = run, order = 1, sets = listOf(duration)))
            }
            val repository = FakeActiveSessionRepository(active, listOf(previous))
            val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(run, bench)))
            advanceUntilIdle()
            model.addExerciseToSession(run)
            advanceUntilIdle()
            assertEquals(duration, model.uiState.value.previousSets[0]?.single())
            assertEquals(duration, model.uiState.value.suggestedSets[0]?.single())
            model.addExerciseToSession(bench)
            advanceUntilIdle()
            assertEquals(77.5, model.uiState.value.previousSets[1]?.single()?.weightKg)
            assertEquals(77.5, model.uiState.value.suggestedSets[1]?.single()?.weightKg)
            model.swapExerciseInSession(0, bench.id)
            advanceUntilIdle()
            assertEquals(77.5, model.uiState.value.previousSets[0]?.single()?.weightKg)
            assertEquals(77.5, model.uiState.value.suggestedSets[0]?.single()?.weightKg)
            model.onDispose()
        }
    }

    @Test
    fun `history guidance reloads when an exercise is added to an existing active session`() = runTest {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val emptyActive = activeSession(exercise).copy(
            templateId = "push-template",
            exercises = emptyList(),
            startedAt = Instant.fromEpochMilliseconds(4_000),
        )
        val activeWithExercise = emptyActive.copy(
            exercises = listOf(ExerciseInSession(exercise = exercise, order = 0)),
        )
        val previous = completedSession("previous", "push-template", exercise, 80.0, 2_000)
        val sessionRepository = FakeActiveSessionRepository(emptyActive, history = listOf(previous))
        val screenModel = activeScreenModel(
            sessionRepository,
            FakeActiveExerciseRepository(listOf(exercise)),
        )
        advanceUntilIdle()

        sessionRepository.emitActive(activeWithExercise)
        advanceUntilIdle()

        assertEquals(80.0, screenModel.uiState.value.suggestedSets.getValue(0).single().weightKg)
        screenModel.onDispose()
    }

    @Test
    fun `previous values reload when completed history arrives after the active session`() = runTest {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val active = activeSession(exercise).copy(
            templateId = "push-template",
            exercises = listOf(ExerciseInSession(exercise = exercise, order = 0)),
            startedAt = Instant.fromEpochMilliseconds(4_000),
        )
        val repository = FakeActiveSessionRepository(active)
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()

        assertEquals(emptyList(), screenModel.uiState.value.previousSets.getValue(0))
        repository.emitHistory(listOf(completedSession("previous", "push-template", exercise, 82.5, 2_000)))
        advanceUntilIdle()

        assertEquals(82.5, screenModel.uiState.value.previousSets.getValue(0).single().weightKg)
        assertEquals(8, screenModel.uiState.value.previousSets.getValue(0).single().reps)
        assertEquals(82.5, screenModel.uiState.value.suggestedSets.getValue(0).single().weightKg)
        screenModel.onDispose()
    }

    @Test
    fun `warmup suggestions use prior performance and append unchecked drafts`() = runTest {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val active = activeSession(exercise).copy(startedAt = Instant.fromEpochMilliseconds(4_000))
        val prior = completedSession("prior", "template", exercise, 100.0, 2_000)
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(active, history = listOf(prior)),
            FakeActiveExerciseRepository(listOf(exercise)),
        )
        advanceUntilIdle()

        assertEquals(listOf(40.0, 60.0, 75.0), screenModel.uiState.value.warmupPlans.getValue(0).suggestions.map { it.weightKg })
        assertTrue(screenModel.applyWarmupSuggestions(0))
        assertEquals(listOf(1, 2, 3), screenModel.uiState.value.warmupDrafts.getValue(0).map { it.id })
        assertTrue(screenModel.uiState.value.warmupDrafts.getValue(0).all { it.setType == SetType.Warmup })
        assertTrue(!screenModel.applyWarmupSuggestions(0))
        screenModel.onDispose()
    }

    @Test
    fun `warmup suggestions round to 5 lb for a pound exercise`() = runTest {
        val exercise = Exercise(id = "bench", name = "Bench Press", weightUnitOverride = WeightUnit.LBS)
        val active = activeSession(exercise).copy(startedAt = Instant.fromEpochMilliseconds(4_000))
        val prior = completedSession("prior", "template", exercise, 225.0.displayWeightToKg(WeightUnit.LBS), 2_000)
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(active, history = listOf(prior)),
            FakeActiveExerciseRepository(listOf(exercise)),
        )
        advanceUntilIdle()

        assertEquals(
            listOf("90", "135", "170"),
            screenModel.uiState.value.warmupPlans.getValue(0).suggestions.map { it.weightKg.kgToDisplay(WeightUnit.LBS) },
        )
        screenModel.onDispose()
    }

    @Test
    fun `warmup suggestions stay hidden when the preference is disabled`() = runTest {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val active = activeSession(exercise).copy(startedAt = Instant.fromEpochMilliseconds(4_000))
        val prior = completedSession("prior", "template", exercise, 100.0, 2_000)
        val user = timerUser(defaultRestSeconds = 90).copy(
            preferences = KineticPreferences(
                workout = WorkoutPreferences(warmupSetSuggestions = false),
            ),
        )
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(active, history = listOf(prior)),
            FakeActiveExerciseRepository(listOf(exercise)),
            user = user,
        )
        advanceUntilIdle()

        assertEquals(false, screenModel.uiState.value.warmupSetSuggestions)
        assertTrue(screenModel.uiState.value.warmupPlans.isEmpty())
        screenModel.onDispose()
    }

    @Test
    fun `warmup drafts clear when the active exercise row changes`() = runTest {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val repository = FakeActiveSessionRepository(
            activeSession(exercise).copy(startedAt = Instant.fromEpochMilliseconds(4_000)),
            history = listOf(completedSession("prior", "template", exercise, 100.0, 2_000)),
        )
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()

        assertTrue(screenModel.applyWarmupSuggestions(0))
        screenModel.swapExerciseInSession(0, "squat")
        advanceUntilIdle()

        assertTrue(screenModel.uiState.value.warmupDrafts.isEmpty())
        screenModel.onDispose()
    }

    @Test
    fun `order keyed warmup drafts follow their occurrence through reorder and failure`() = runTest {
        val bench = Exercise(id = "bench", name = "Bench Press")
        val squat = Exercise(id = "squat", name = "Squat")
        val active = activeSession(bench).copy(
            startedAt = Instant.fromEpochMilliseconds(4_000),
            exercises = listOf(
                ExerciseInSession(sessionExerciseId = 11, exercise = bench, order = 0),
                ExerciseInSession(sessionExerciseId = 22, exercise = squat, order = 1),
            ),
        )
        val prior = completedSession("prior", "template", bench, 100.0, 2_000).let { session ->
            session.copy(exercises = session.exercises + session.exercises.single().copy(
                exercise = squat, order = 1, sets = listOf(RecordedSet(id = 1, reps = 5, weightKg = 140.0))))
        }
        val repository = FakeActiveSessionRepository(active, history = listOf(prior))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(bench, squat)))
        advanceUntilIdle()
        assertTrue(model.applyWarmupSuggestions(0))
        val benchDrafts = model.uiState.value.warmupDrafts.getValue(0)

        model.reorderExercises(listOf(22L, 11L))
        advanceUntilIdle()
        assertEquals(mapOf(1 to benchDrafts), model.uiState.value.warmupDrafts.filterValues { it.isNotEmpty() })
        assertEquals(100.0, model.uiState.value.warmupPlans.getValue(1).reference.loadKg)

        repository.reorderResult = AppResult.Error(DomainError.SessionError.VersionConflict)
        model.reorderExercises(listOf(11L, 22L))
        advanceUntilIdle()
        assertEquals(listOf(22L, 11L), model.uiState.value.session?.exercises?.map { it.sessionExerciseId })
        assertEquals(mapOf(1 to benchDrafts), model.uiState.value.warmupDrafts.filterValues { it.isNotEmpty() })
        model.onDispose()
    }

    @Test
    fun `adding or replacing another exercise keeps unrelated warmup drafts`() = runTest {
        val bench = Exercise(id = "bench", name = "Bench Press")
        val squat = Exercise(id = "squat", name = "Squat")
        val active = activeSession(bench).copy(
            startedAt = Instant.fromEpochMilliseconds(4_000),
            exercises = listOf(
                ExerciseInSession(sessionExerciseId = 11, exercise = bench, order = 0),
                ExerciseInSession(sessionExerciseId = 22, exercise = squat, order = 1),
            ),
        )
        val repository = FakeActiveSessionRepository(active, history = listOf(completedSession("prior", "template", bench, 100.0, 2_000)))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(bench, squat)))
        advanceUntilIdle()
        assertTrue(model.applyWarmupSuggestions(0))
        val benchDrafts = model.uiState.value.warmupDrafts.getValue(0)

        model.addExerciseToSession(Exercise(id = "row", name = "Row"))
        advanceUntilIdle()
        assertEquals(benchDrafts, model.uiState.value.warmupDrafts[0])
        model.swapExerciseInSession(1, "deadlift")
        advanceUntilIdle()
        assertEquals(benchDrafts, model.uiState.value.warmupDrafts[0])
        model.swapExerciseInSession(0, "press")
        advanceUntilIdle()
        assertTrue(model.uiState.value.warmupDrafts[0].isNullOrEmpty())
        model.onDispose()
    }

    @Test
    fun `previous uses latest performance anywhere while hints prefer the active template`() {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val active = activeSession(exercise).copy(
            templateId = "push-template",
            startedAt = Instant.fromEpochMilliseconds(4_000),
        )
        val latestOtherTemplate = completedSession("other", "other-template", exercise, 90.0, 3_000)
        val latestSameTemplate = completedSession("same", "push-template", exercise, 80.0, 2_000)

        val result = resolveActiveSetHistory(active, listOf(latestOtherTemplate, latestSameTemplate))

        assertEquals(80.0, result.suggestedSets.getValue(active.exercises.single().order).single().weightKg)
        assertEquals(90.0, result.previousSets.getValue(active.exercises.single().order).single().weightKg)
    }

    @Test
    fun `previous and suggestions fall back to exercise history in another template`() {
        val bench = Exercise(id = "bench", name = "Bench Press")
        val squat = Exercise(id = "squat", name = "Squat")
        val active = activeSession(bench).copy(
            templateId = "push-template",
            startedAt = Instant.fromEpochMilliseconds(4_000),
        )
        val latestTemplateWorkout = completedSession("same", "push-template", squat, 120.0, 3_000)
        val exerciseFallback = completedSession("fallback", "other-template", bench, 70.0, 2_000)

        val result = resolveActiveSetHistory(active, listOf(exerciseFallback, latestTemplateWorkout))

        assertEquals(70.0, result.previousSets.getValue(active.exercises.single().order).single().weightKg)
        assertEquals(70.0, result.suggestedSets.getValue(active.exercises.single().order).single().weightKg)
    }

    @Test
    fun `skipped exercise uses the latest completed workout where it has logged sets`() {
        val bench = Exercise(id = "bench", name = "Bench Press")
        val active = activeSession(bench).copy(
            templateId = "push-template",
            startedAt = Instant.fromEpochMilliseconds(5_000),
        )
        val skipped = completedSession("skipped", "push-template", bench, 90.0, 4_000).let {
            it.copy(exercises = it.exercises.map { row -> row.copy(sets = emptyList()) })
        }
        val discarded = completedSession("discarded", "push-template", bench, 95.0, 3_500)
            .copy(status = SessionStatus.DISCARDED)
        val inProgress = completedSession("open", "push-template", bench, 97.5, 3_800)
            .copy(status = SessionStatus.IN_PROGRESS)
        val otherRoutine = completedSession("other", "other-template", bench, 85.0, 3_000)
        val olderSameRoutine = completedSession("older", "push-template", bench, 80.0, 2_000)

        val withSameRoutine = resolveActiveSetHistory(active, listOf(skipped, discarded, inProgress, otherRoutine, olderSameRoutine))
        assertEquals(85.0, withSameRoutine.previousSets.getValue(0).single().weightKg)
        assertEquals(80.0, withSameRoutine.suggestedSets.getValue(0).single().weightKg)

        val anyRoutine = resolveActiveSetHistory(active, listOf(skipped, discarded, inProgress, otherRoutine))
        assertEquals(85.0, anyRoutine.previousSets.getValue(0).single().weightKg)
        assertEquals(85.0, anyRoutine.suggestedSets.getValue(0).single().weightKg)
    }

    @Test
    fun `newest matching exercise takes precedence over an older exact row`() {
        val bench = Exercise(id = "bench", name = "Bench")
        val active = activeSession(bench).copy(templateId = "push", startedAt = Instant.fromEpochMilliseconds(4_000))
        val old = completedSession("old", "push", bench, 80.0, 1_000)
        val recent = completedSession("recent", "push", bench, 60.0, 2_000).let {
            it.copy(exercises = it.exercises.map { row -> row.copy(order = 9) })
        }
        val future = completedSession("future", "push", bench, 100.0, 5_000)
        val result = resolveActiveSetHistory(active, listOf(old, future, recent))

        assertEquals(60.0, result.suggestedSets.getValue(active.exercises.single().order).single().weightKg)
        assertEquals(60.0, result.previousSets.getValue(active.exercises.single().order).single().weightKg)
    }

    @Test
    fun `history exercise rows are indexed once instead of scanned for every active row`() {
        val bench = Exercise(id = "bench", name = "Bench")
        val active = activeSession(bench).copy(
            templateId = "push",
            startedAt = Instant.fromEpochMilliseconds(4_000),
            exercises = List(100) { order ->
                ExerciseInSession(exercise = Exercise(id = "new-$order", name = "New $order"), order = order)
            },
        )
        var reads = 0
        val history = List(50) { index ->
            val session = completedSession("history-$index", "push", bench, 60.0, index.toLong())
            session.copy(exercises = object : AbstractList<ExerciseInSession>() {
                override val size: Int get() = session.exercises.size
                override fun get(index: Int): ExerciseInSession {
                    reads++
                    return session.exercises[index]
                }
            })
        }
        val result = resolveActiveSetHistory(active, history)

        assertTrue(result.suggestedSets.values.all { it.isEmpty() })
        assertTrue(reads <= history.size * 2, "Read $reads history exercise rows")
    }

    @Test
    fun `duplicate exercises resolve history by workout row`() {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val active = activeSession(exercise).copy(
            templateId = "push-template",
            startedAt = Instant.fromEpochMilliseconds(4_000),
            exercises = listOf(
                ExerciseInSession(exercise = exercise, order = 1),
                ExerciseInSession(exercise = exercise, order = 2),
            ),
        )
        val previous = completedSession("same", "push-template", exercise, 80.0, 2_000).copy(
            exercises = listOf(
                ExerciseInSession(
                    exercise = exercise,
                    order = 1,
                    sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 80.0)),
                ),
                ExerciseInSession(
                    exercise = exercise,
                    order = 2,
                    sets = listOf(RecordedSet(id = 1, reps = 6, weightKg = 60.0)),
                ),
            ),
        )

        val result = resolveActiveSetHistory(active, listOf(previous))

        assertEquals(80.0, result.suggestedSets.getValue(1).single().weightKg)
        assertEquals(60.0, result.suggestedSets.getValue(2).single().weightKg)
        assertEquals(60.0, result.previousSets.getValue(2).single().weightKg)
    }

    @Test
    fun `explicit active reorder preserves duplicate definitions and rejects invalid permutations`() = runTest {
        val duplicateExercise = Exercise(id = "exercise-a", name = "A")
        val session = activeSession(duplicateExercise).copy(
            exercises = listOf(
                ExerciseInSession(sessionExerciseId = 11, exercise = duplicateExercise, order = 0),
                ExerciseInSession(sessionExerciseId = 22, exercise = Exercise(id = "exercise-b", name = "B"), order = 1),
                ExerciseInSession(sessionExerciseId = 33, exercise = duplicateExercise, order = 2),
            ),
        )
        val repository = FakeActiveSessionRepository(session)
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(duplicateExercise)))
        advanceUntilIdle()

        model.reorderExercises(listOf(11L, 22L))
        advanceUntilIdle()
        assertEquals(session.exercises, model.uiState.value.session?.exercises)
        assertEquals(emptyList(), repository.reorderCalls)

        model.reorderExercises(listOf(33L, 11L, 22L))
        advanceUntilIdle()

        assertEquals(listOf(33L, 11L, 22L), model.uiState.value.session?.exercises?.map { it.sessionExerciseId })
        assertEquals(listOf(listOf(33L, 11L, 22L)), repository.reorderCalls)
        model.onDispose()

        val recreated = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(duplicateExercise)))
        advanceUntilIdle()
        assertEquals(listOf(33L, 11L, 22L), recreated.uiState.value.session?.exercises?.map { it.sessionExerciseId })
        recreated.onDispose()
    }

    @Test
    fun `failed explicit active reorder restores prior order and reports retryable error`() = runTest {
        val first = Exercise(id = "exercise-a", name = "A")
        val second = Exercise(id = "exercise-b", name = "B")
        val session = activeSession(first).copy(
            exercises = listOf(
                ExerciseInSession(sessionExerciseId = 11, exercise = first, order = 0),
                ExerciseInSession(sessionExerciseId = 22, exercise = second, order = 1),
            ),
        )
        val history = listOf(completedSession("a", "t", first, 50.0, -2_000), completedSession("b", "t", second, 60.0, -1_000))
        val repository = FakeActiveSessionRepository(session, history).apply {
            reorderResult = AppResult.Error(DomainError.SessionError.VersionConflict)
        }
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(first, second)))
        advanceUntilIdle()

        model.reorderExercises(listOf(22L, 11L))
        advanceUntilIdle()

        assertEquals(session.exercises, model.uiState.value.session?.exercises)
        // History guidance follows the exercises back to their restored rows.
        assertEquals(50.0, model.uiState.value.previousSets[0]?.single()?.weightKg)
        assertEquals(60.0, model.uiState.value.previousSets[1]?.single()?.weightKg)
        assertEquals(listOf(listOf(22L, 11L)), repository.reorderCalls)
        assertEquals("Could not reorder exercises. Please try again.", model.uiState.value.message)
        assertFalse(model.uiState.value.isBusy)
        model.onDispose()
    }

    @Test
    fun `blank active exercise notes clear the persisted note`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeActiveSessionRepository(activeSession(exercise))
        val screenModel = activeScreenModel(
            sessionRepository,
            FakeActiveExerciseRepository(listOf(exercise)),
        )
        advanceUntilIdle()

        screenModel.updateExerciseNotes(exerciseOrder = 0, notes = "   ")
        advanceUntilIdle()

        assertEquals(1, sessionRepository.updatedExerciseNotes.size)
        assertNull(sessionRepository.updatedExerciseNotes.single())
        screenModel.onDispose()
    }

    @Test
    fun `deleting a logged set updates the active session and survives screen model recreation`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeActiveSessionRepository(
            activeSession(exercise).copy(
                exercises = listOf(
                    ExerciseInSession(
                        sessionExerciseId = 1,
                        exercise = exercise,
                        order = 0,
                        sets = listOf(
                            RecordedSet(id = 1, reps = 8, weightKg = 50.0),
                            RecordedSet(id = 2, reps = 6, weightKg = 40.0),
                        ),
                    ),
                ),
            ),
        )
        val exerciseRepository = FakeActiveExerciseRepository(listOf(exercise))
        val screenModel = activeScreenModel(sessionRepository, exerciseRepository)
        advanceUntilIdle()

        screenModel.deleteSet(exerciseOrder = 0, setOrder = 1)
        advanceUntilIdle()

        assertEquals(listOf(2), screenModel.uiState.value.session?.exercises?.single()?.sets?.map { it.id })
        screenModel.onDispose()

        val recreated = activeScreenModel(sessionRepository, exerciseRepository)
        advanceUntilIdle()
        assertEquals(listOf(2), recreated.uiState.value.session?.exercises?.single()?.sets?.map { it.id })
        recreated.onDispose()
    }

    @Test
    fun `completed active set is automatically marked in each record dimension`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))

        advanceUntilIdle()

        assertEquals(
            PersonalRecordDimension.entries.toSet(),
            screenModel.uiState.value.recordDimensions.getValue(ActiveSetRecordKey(0, 1)),
        )
        screenModel.onDispose()
    }

    @Test
    fun `failed logged set deletion reports failure and retains the active session`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeActiveSessionRepository(activeSession(exercise)).apply {
            failSetDeletion = true
        }
        val screenModel = activeScreenModel(sessionRepository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        var removed: Boolean? = null

        screenModel.deleteSet(exerciseOrder = 0, setOrder = 0) { removed = it }
        advanceUntilIdle()

        assertEquals(false, removed)
        assertEquals(listOf(0), screenModel.uiState.value.session?.exercises?.single()?.sets?.map { it.id })
        assertEquals("Could not remove set. Please try again.", screenModel.uiState.value.message)
        screenModel.onDispose()
    }

    @Test
    fun `adjusting a paused timer keeps the UI and service paused at the same duration`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val timerServiceManager = FakeTimerServiceManager()
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(activeSession(exercise)),
            FakeActiveExerciseRepository(listOf(exercise)),
            timerServiceManager,
        )
        advanceUntilIdle()

        screenModel.startRestTimer(90)
        screenModel.pauseRestTimer()
        screenModel.addRestTimerTime(15)

        assertTrue(screenModel.timerState.value.isTimerPaused)
        assertEquals(105, screenModel.timerState.value.restTimerSeconds)
        assertEquals(90_000L, timerServiceManager.startedDurations.first())
        assertEquals(
            timerServiceManager.pausedAtMilliseconds.first()!! + 15_000L,
            timerServiceManager.startedDurations.last(),
        )
        assertEquals(timerServiceManager.startedDurations.last(), timerServiceManager.pausedAtMilliseconds.last())
        assertEquals(listOf(timerServiceManager.startedDurations.last()), timerServiceManager.continuedDurations)
        screenModel.onDispose()
    }

    @Test
    fun `notification permission request is consumed once per active session`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val screenModel = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()

        assertFalse(screenModel.consumeRestTimerNotificationPermissionRequest())
        screenModel.startRestTimer(90)
        screenModel.onRestTimerNotificationPermissionResult(false)
        assertEquals("Rest alerts are off. Enable notifications in system settings.", screenModel.uiState.value.message)
        assertTrue(screenModel.consumeRestTimerNotificationPermissionRequest())
        assertFalse(screenModel.consumeRestTimerNotificationPermissionRequest())

        screenModel.stopRestTimer()
        repository.emitActive(activeSession(exercise).copy(sessionId = "next-session"))
        advanceUntilIdle()
        screenModel.onRestTimerNotificationPermissionResult(false)
        assertNull(screenModel.uiState.value.message)
        screenModel.startStopwatch()
        screenModel.onRestTimerNotificationPermissionResult(false)
        assertNull(screenModel.uiState.value.message)
        screenModel.startRestTimer(90)

        assertTrue(screenModel.consumeRestTimerNotificationPermissionRequest())
        screenModel.onDispose()
    }

    @Test
    fun `starting a timer snapshots persisted expiry preferences`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val timerServiceManager = FakeTimerServiceManager()
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(activeSession(exercise)),
            FakeActiveExerciseRepository(listOf(exercise)),
            timerServiceManager,
            timerUser(defaultRestSeconds = 90).copy(
                preferences = KineticPreferences(
                    timer = TimerPreferences(
                        defaultRestTimeSeconds = 90,
                        playSoundOnTimerComplete = false,
                        vibrateOnTimerComplete = false,
                    ),
                ),
            ),
        )
        advanceUntilIdle()

        screenModel.startRestTimer(1)

        assertEquals(false, timerServiceManager.startedPreferences.single().playSoundOnTimerComplete)
        assertEquals(false, timerServiceManager.startedPreferences.single().vibrateOnTimerComplete)
        screenModel.onDispose()
    }

    @Test
    fun `superset rest starts only after the last exercise of the group with its rest`() = runTest {
        val first = Exercise(id = "first", name = "First", defaultRestSeconds = 60)
        val second = Exercise(id = "second", name = "Second", defaultRestSeconds = 45)
        val third = Exercise(id = "third", name = "Third", defaultRestSeconds = 30)
        val session = activeSession(first).copy(exercises = listOf(
            ExerciseInSession(sessionExerciseId = 1, exercise = first, order = 0),
            ExerciseInSession(sessionExerciseId = 2, exercise = second, order = 1),
            ExerciseInSession(sessionExerciseId = 3, exercise = third, order = 2),
        ))
        val timers = FakeTimerServiceManager()
        val model = activeScreenModel(
            FakeActiveSessionRepository(session),
            FakeActiveExerciseRepository(listOf(first, second, third)),
            timers,
            timerUser(defaultRestSeconds = 90),
        )
        advanceUntilIdle()
        model.supersetWithNext(1)
        advanceUntilIdle()
        assertEquals(listOf(1, 1, null), model.uiState.value.session?.exercises?.map { it.supersetGroup })

        model.logSet(0, 1, 8, 50.0, SetType.Normal, null)
        runCurrent()
        assertEquals(0, model.timerState.value.restTimerSeconds)
        assertTrue(timers.startedDurations.isEmpty())

        model.logSet(1, 1, 8, 50.0, SetType.Normal, null)
        runCurrent()
        assertEquals(45, model.timerState.value.restTimerSeconds)
        assertEquals(45_000L, timers.startedDurations.last())

        model.removeFromSuperset(2)
        advanceUntilIdle()
        assertEquals(listOf(null, null, null), model.uiState.value.session?.exercises?.map { it.supersetGroup })
        model.logSet(0, 2, 8, 50.0, SetType.Normal, null)
        runCurrent()
        assertEquals(60, model.timerState.value.restTimerSeconds)
        model.onDispose()
    }

    @Test
    fun `logging resets configured rest but absent rest leaves manual clock alone`() = runTest {
        val exerciseWithRest = Exercise(id = "with-rest", name = "With Rest", defaultRestSeconds = 60)
        val fallbackExercise = Exercise(id = "fallback", name = "Fallback", defaultRestSeconds = 0)
        val session = activeSession(exerciseWithRest).copy(
            exercises = listOf(
                activeSession(exerciseWithRest).exercises.single().copy(restBetweenSets = 60.seconds),
                ExerciseInSession(sessionExerciseId = 2, exercise = fallbackExercise, order = 1),
            ),
        )
        val timerServiceManager = FakeTimerServiceManager()
        val screenModel = activeScreenModel(
            FakeActiveSessionRepository(session),
            FakeActiveExerciseRepository(listOf(exerciseWithRest, fallbackExercise)),
            timerServiceManager,
            timerUser(defaultRestSeconds = 90),
        )
        advanceUntilIdle()

        screenModel.startRestTimer(15)
        screenModel.pauseRestTimer()
        screenModel.logSet(0, 2, 8, 50.0, SetType.Normal, null)
        runCurrent()

        assertEquals(TimerMode.TIMER, screenModel.timerState.value.timerMode)
        assertEquals(60, screenModel.timerState.value.restTimerSeconds)
        assertEquals(60, screenModel.timerState.value.restTimerTotalSeconds)
        assertEquals(false, screenModel.timerState.value.isTimerPaused)
        assertEquals(60_000L, timerServiceManager.startedDurations.last())

        screenModel.startStopwatch()
        screenModel.logSet(1, 1, 8, 50.0, SetType.Normal, null)
        runCurrent()

        assertEquals(TimerMode.STOPWATCH, screenModel.timerState.value.timerMode)
        assertEquals(0, screenModel.timerState.value.restTimerSeconds)
        assertEquals(60_000L, timerServiceManager.startedDurations.last())
        screenModel.onDispose()
    }

    @Test
    fun `configured countdown ignores legacy toggle and only successful logs start or reset it`() = runTest {
        val exercise = Exercise("bench", "Bench", defaultRestSeconds = 45)
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val timers = FakeTimerServiceManager()
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), timers,
            timerUser(0).copy(preferences = KineticPreferences(timer = TimerPreferences(defaultRestTimeSeconds = 0))))
        advanceUntilIdle()
        repository.failSetLogging = true
        model.logSet(0, 2, 8, 60.0, SetType.Normal, null)
        runCurrent()
        assertTrue(timers.startedDurations.isEmpty())
        assertEquals("Could not log set. Please try again.", model.uiState.value.message)
        repository.failSetLogging = false
        model.logSet(0, 2, 8, 60.0, SetType.Normal, null)
        runCurrent()
        assertEquals(listOf(45_000L), timers.startedDurations)
        model.pauseRestTimer()
        repository.failSetLogging = true
        model.logSet(0, 3, 8, 60.0, SetType.Normal, null)
        runCurrent()
        assertTrue(model.timerState.value.isTimerPaused)
        assertEquals(1, timers.startedDurations.size)
        repository.failSetLogging = false
        model.logSet(0, 3, 8, 60.0, SetType.Normal, null)
        runCurrent()
        assertFalse(model.timerState.value.isTimerPaused)
        assertEquals(listOf(45_000L, 45_000L), timers.startedDurations)
        model.stopRestTimer()
        model.deleteSet(0, 1)
        runCurrent()
        assertFalse(model.timerState.value.isTimerRunning)
        assertEquals(2, timers.startedDurations.size)
        model.onDispose()
    }

    @Test
    fun `missing and zero exercise rest never use manual defaults even after preferences reset`() = runTest {
        val exercise = Exercise("bench", "Bench", defaultRestSeconds = 0)
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val users = FakeActiveUserRepository(timerUser(120))
        val timers = FakeTimerServiceManager()
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), timers, userRepository = users)
        advanceUntilIdle()
        assertEquals(0, model.exerciseRestSeconds(0))
        model.logSet(0, 2, 8, 60.0, SetType.Normal, null)
        runCurrent()
        users.user.value = timerUser(0).copy(preferences = KineticPreferences())
        runCurrent()
        model.logSet(0, 3, 8, 60.0, SetType.Normal, null)
        runCurrent()
        repository.emitActive(activeSession(exercise.copy(defaultRestSeconds = 0)).copy(exercises = listOf(
            activeSession(exercise.copy(defaultRestSeconds = 0)).exercises.single().copy(restBetweenSets = 0.seconds),
        )))
        runCurrent()
        model.logSet(0, 4, 8, 60.0, SetType.Normal, null)
        runCurrent()
        assertEquals(0, model.exerciseRestSeconds(0))
        assertTrue(timers.startedDurations.isEmpty())
        assertFalse(model.timerState.value.isTimerRunning)
        model.onDispose()
    }

    @Test
    fun `finishing then starting another workout survives UI reattachment and model recreation without completion message`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val exercises = FakeActiveExerciseRepository(listOf(exercise))
        val model = activeScreenModel(repository, exercises, userRepository = FakeActiveUserRepository(timerUser(90)))
        advanceUntilIdle()
        model.completeSession()
        advanceUntilIdle()
        assertNull(model.uiState.value.message)
        val next = activeSession(exercise).copy(sessionId = "next")
        repository.emitActive(next)
        advanceUntilIdle()
        assertEquals("next", model.uiState.value.session?.sessionId)
        assertNull(model.uiState.value.message)
        var rendered: ActiveWorkoutUiState? = null
        val collector = backgroundScope.launch { model.uiState.collect { rendered = it } }
        runCurrent()
        assertNull(rendered?.message)
        collector.cancel()
        repository.emitActive(next.copy(name = "While minimized"))
        runCurrent()
        val reattached = backgroundScope.launch { model.uiState.collect { rendered = it } }
        runCurrent()
        assertEquals("While minimized", rendered?.session?.name)
        assertNull(rendered?.message)
        reattached.cancel()
        model.onDispose()
        val reopened = activeScreenModel(repository, exercises)
        advanceUntilIdle()
        assertEquals("next", reopened.uiState.value.session?.sessionId)
        assertNull(reopened.uiState.value.message)
        reopened.onDispose()
    }

    @Test
    fun `completion progress save failure is not hidden and is cleared for the next workout`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val users = FakeActiveUserRepository(timerUser(90)).apply { failUpdates = true }
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)), userRepository = users)
        advanceUntilIdle()
        model.completeSession()
        advanceUntilIdle()
        assertEquals("Session completed, but progress could not be saved", model.uiState.value.message)
        repository.emitActive(activeSession(exercise).copy(sessionId = "next"))
        advanceUntilIdle()
        assertNull(model.uiState.value.message)
        model.onDispose()
    }

    @Test
    fun `real save failure remains on same session refresh but does not leak to another session`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val session = activeSession(exercise)
        val repository = FakeActiveSessionRepository(session)
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        repository.failSetLogging = true
        model.logSet(0, 2, 8, 60.0, SetType.Normal, null)
        runCurrent()
        repository.emitActive(session.copy(name = "Renamed"))
        runCurrent()
        assertEquals("Could not log set. Please try again.", model.uiState.value.message)
        repository.emitActive(session.copy(sessionId = "next"))
        runCurrent()
        assertNull(model.uiState.value.message)
        model.onDispose()
    }

    @Test
    fun `timer ticks update timerState without emitting on uiState`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        var uiEmissions = 0
        val collector = backgroundScope.launch { model.uiState.collect { uiEmissions++ } }
        runCurrent()
        val baseline = uiEmissions
        model.startRestTimer(5)
        testDispatcher.scheduler.advanceTimeBy(2_500L)
        runCurrent()
        assertEquals(baseline, uiEmissions)
        assertTrue(model.timerState.value.isTimerRunning)
        assertTrue(model.timerState.value.restTimerSeconds < 5)
        model.stopRestTimer()
        collector.cancel()
        model.onDispose()
    }

    @Test
    fun `debounced notes coalesce rapid edits and flush before completion`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        model.updateExerciseNotesById(1, "H", debounce = true)
        model.updateExerciseNotesById(1, "He", debounce = true)
        model.updateExerciseNotesById(1, "Hello", debounce = true)
        runCurrent()
        assertEquals("Hello", model.notesDraftFor(1))
        assertTrue(repository.updatedExerciseNotes.isEmpty())
        model.completeSession()
        advanceUntilIdle()
        assertEquals(listOf<String?>("Hello"), repository.updatedExerciseNotes)
        assertEquals("Hello", repository.completedSession?.exercises?.single()?.notes)
        model.onDispose()
    }

    @Test
    fun `debounced note save and its database echo do not republish workout state`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeActiveSessionRepository(activeSession(exercise))
        val model = activeScreenModel(repository, FakeActiveExerciseRepository(listOf(exercise)))
        advanceUntilIdle()
        var uiEmissions = 0
        val collector = backgroundScope.launch { model.uiState.collect { uiEmissions++ } }
        runCurrent()
        val baseline = uiEmissions
        model.updateExerciseNotesById(1, "Typed", debounce = true)
        advanceUntilIdle()
        assertEquals(listOf<String?>("Typed"), repository.updatedExerciseNotes)
        assertEquals("Typed", repository.getActiveSession()?.exercises?.single()?.notes)
        assertEquals(baseline, uiEmissions)
        assertEquals("Typed", model.notesDraftFor(1))
        model.updateExerciseNotesById(1, "", debounce = true)
        advanceUntilIdle()
        assertEquals("", model.notesDraftFor(1))
        repository.emitActive(repository.getActiveSession()!!.copy(name = "Renamed"))
        runCurrent()
        assertNull(model.uiState.value.session?.exercises?.single()?.notes)
        assertNull(model.notesDraftFor(1))
        collector.cancel()
        model.onDispose()
    }

    private fun activeScreenModel(
        sessionRepository: FakeActiveSessionRepository,
        exerciseRepository: FakeActiveExerciseRepository,
        timerServiceManager: TimerServiceManager = FakeTimerServiceManager(),
        user: User? = null,
        userRepository: UserRepository? = null,
        writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
    ) = ActiveWorkoutScreenModel(
        sessionRepository = sessionRepository,
        exerciseRepository = exerciseRepository,
        timerServiceManager = timerServiceManager,
        userUseCases = userUseCases(user, userRepository),
        timerClock = { testDispatcher.scheduler.currentTime },
        writeCoordinator = writeCoordinator,
        computationDispatcher = testDispatcher,
    )

    private fun userUseCases(user: User? = null, suppliedRepository: UserRepository? = null): UserUseCases {
        val repository = suppliedRepository ?: object : UserRepository {
            override fun observeUser(): Flow<User?> = flowOf(user)
            override suspend fun getUser(): AppResult<User> = AppResult.Error(DomainError.UserError.NotFound)
            override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)
            override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> =
                AppResult.Error(DomainError.UserError.NotFound)
        }
        return UserUseCases(
            getUser = GetUserUseCase(repository),
            observeUser = ObserveUserUseCase(repository),
            saveUser = SaveUserUseCase(repository),
            updatePreferences = UpdatePreferencesUseCase(repository),
        )
    }

    private fun timerUser(defaultRestSeconds: Int) = User(
        id = "user",
        username = null,
        displayName = "User",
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
            timer = TimerPreferences(
                defaultRestTimeSeconds = defaultRestSeconds,
                autoStartRestTimer = true,
            ),
        ),
        createdAt = Instant.fromEpochMilliseconds(0),
        updatedAt = Instant.fromEpochMilliseconds(0),
        version = 1,
    )
}

private class FakeActiveUserRepository(
    initialUser: User,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : UserRepository {
    val user = MutableStateFlow(initialUser)
    var failUpdates = false
    var preferencesWriteGate: CompletableDeferred<Unit>? = null
    val preferenceGenerations = mutableListOf<Long>()

    override suspend fun updatePreferencesAtGeneration(
        update: (KineticPreferences) -> KineticPreferences,
        generation: Long,
    ): AppResult<User> {
        preferenceGenerations += generation
        return try {
            writeCoordinator.withWrite(generation) {
                preferencesWriteGate?.await()
                updatePreferences(update(user.value.preferences))
            }
        } catch (_: StaleUserDataWriteException) {
            AppResult.Error(DomainError.UserError.InvalidPreferences)
        }
    }

    override fun observeUser(): Flow<User?> = user

    override suspend fun getUser(): AppResult<User> = AppResult.Success(user.value)

    override suspend fun saveUser(user: User): AppResult<User> {
        this.user.value = user
        return AppResult.Success(user)
    }

    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> {
        if (failUpdates) return AppResult.Error(DomainError.UserError.InvalidPreferences)
        val updated = user.value.copy(preferences = preferences)
        user.value = updated
        return AppResult.Success(updated)
    }
}

private class FakeActiveExerciseRepository(
    initialExercises: List<Exercise>,
) : ExerciseRepository {
    private val exercises = MutableStateFlow(initialExercises)
    val createdExercises = mutableListOf<Exercise>()
    val updatedExercises = mutableListOf<Exercise>()

    override fun getAllExercises(): Flow<List<Exercise>> = exercises

    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        exercises.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.ExerciseError.NotFound)

    override suspend fun searchExercises(query: String): List<Exercise> =
        exercises.value.filter { it.name.contains(query, ignoreCase = true) }

    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> {
        createdExercises += exercise
        exercises.value = (exercises.value + exercise).distinctBy { it.id }
        return AppResult.Success(Unit)
    }

    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> {
        updatedExercises += exercise
        exercises.value = exercises.value.map { if (it.id == exercise.id) exercise else it }
        return AppResult.Success(Unit)
    }

    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> =
        AppResult.Error(DomainError.ExerciseError.NotFound)

    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakeActiveSessionRepository(
    initialSession: WorkoutSession,
    history: List<WorkoutSession> = emptyList(),
) : WorkoutSessionRepository {
    private val active = MutableStateFlow(initialSession)
    private val historyFlow = MutableStateFlow(history)
    var historyGate: CompletableDeferred<Unit>? = null
    var addedExerciseId: String? = null
    var swappedExerciseId: String? = null
    var failSetDeletion: Boolean = false
    var failSetLogging: Boolean = false
    var persistLoggedSets: Boolean = false
    var failNotes: Boolean = false
    var failExerciseRest: Boolean = false
    val exerciseRestUpdates = mutableListOf<Pair<Long, Int>>()
    var failSessionUpdate: Boolean = false
    var notesWriteGate: CompletableDeferred<Unit>? = null
    var completedSession: WorkoutSession? = null
    var logSetCalls: Int = 0
    var completeSessionCalls: Int = 0
    var lastLoggedSet: RecordedSet? = null
    var latestBodyweight: AppResult<Double> = AppResult.Success(0.0)
    override suspend fun getLatestBodyweightKg(): AppResult<Double> = latestBodyweight
    var lastExerciseNotes: String? = null
    val noteBatches = mutableListOf<List<String>>()
    val updatedExerciseNotes = mutableListOf<String?>()
    val reorderCalls = mutableListOf<List<Long>>()
    var reorderResult: AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun getActiveSession(): WorkoutSession? = active.value

    override suspend fun updateSupersetGroups(sessionId: String, groupsByOccurrenceId: Map<Long, Int?>): AppResult<WorkoutSession> {
        active.value = active.value.copy(exercises = active.value.exercises.map {
            if (it.sessionExerciseId in groupsByOccurrenceId) it.copy(supersetGroup = groupsByOccurrenceId[it.sessionExerciseId]) else it
        }.withNormalizedSupersets())
        return AppResult.Success(active.value)
    }

    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> =
        if (sessionId == active.value.sessionId) AppResult.Success(active.value)
        else AppResult.Error(DomainError.SessionError.NotFound)

    override fun observeActiveSession(): Flow<WorkoutSession?> = active

    val historyFilters = mutableListOf<HistoryFilter>()

    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> {
        historyFilters += filter
        return historyFlow.onStart { historyGate?.await() }
    }

    fun emitActive(session: WorkoutSession) {
        active.value = session
    }

    fun emitHistory(history: List<WorkoutSession>) {
        historyFlow.value = history
    }

    override suspend fun startSession(
        templateId: String?,
        name: String,
        description: String?,
        startedAt: Instant?,
        planId: String?,
    ): AppResult<WorkoutSession> = AppResult.Success(active.value)

    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet): AppResult<WorkoutSession> {
        logSetCalls++
        lastLoggedSet = set
        if (failSetLogging) return AppResult.Error(DomainError.SessionError.NotFound)
        if (persistLoggedSets) active.value = active.value.copy(exercises = active.value.exercises.map { occurrence ->
            if (occurrence.order == exerciseOrder) occurrence.copy(sets = (occurrence.sets.filterNot { it.id == set.id } + set).sortedBy { it.id }) else occurrence
        })
        return AppResult.Success(active.value)
    }

    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int): AppResult<WorkoutSession> {
        if (failSetDeletion) return AppResult.Error(DomainError.SessionError.NotFound)
        val updated = active.value.copy(
            exercises = active.value.exercises.map { exercise ->
                if (exercise.order == exerciseOrder) {
                    exercise.copy(sets = exercise.sets.filterNot { it.id == setOrder })
                } else {
                    exercise
                }
            },
        )
        active.value = updated
        return AppResult.Success(updated)
    }

    override suspend fun completeSession(sessionId: String, endedAt: Instant?): AppResult<WorkoutSession> {
        completeSessionCalls++
        val completed = active.value.copy(status = SessionStatus.COMPLETED)
        completedSession = completed
        return AppResult.Success(completed)
    }

    var failReviewedCompletion = false
    var failPhotoWrite = false
    override suspend fun updateSessionPhotos(sessionId: String, photos: List<String>): AppResult<WorkoutSession> {
        if (failPhotoWrite) return AppResult.Error(DomainError.StorageError)
        active.value = active.value.copy(photoUris = photos, version = active.value.version + 1)
        return AppResult.Success(active.value)
    }
    var reviewedTemplate: app.kinetic.workout.domain.model.WorkoutTemplate? = null
    override suspend fun completeReviewedSession(sessionId: String, endedAt: Instant, name: String, notes: String?,
        template: app.kinetic.workout.domain.model.WorkoutTemplate?,
        expectedTemplate: app.kinetic.workout.domain.model.WorkoutTemplate?): AppResult<WorkoutSession> {
        if (failReviewedCompletion) return AppResult.Error(DomainError.StorageError)
        reviewedTemplate = template
        val completed = active.value.copy(status = SessionStatus.COMPLETED, endedAt = endedAt, name = name, notes = notes)
        completedSession = completed
        return AppResult.Success(completed)
    }

    override suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession> {
        if (failSessionUpdate) return AppResult.Error(DomainError.StorageError)
        active.value = session
        return AppResult.Success(session)
    }

    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> =
        AppResult.Success(SessionImportResult(sessions.size, 0))

    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<app.kinetic.workout.domain.model.WorkoutTemplate>,
    ): AppResult<SessionImportResult> = importCompletedSessions(sessions)

    var failSessionDeletion = false
    override suspend fun deleteSession(sessionId: String): AppResult<Unit> =
        if (failSessionDeletion) AppResult.Error(DomainError.StorageError) else AppResult.Success(Unit)

    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()

    override suspend fun addExerciseToSession(
        sessionId: String,
        exerciseId: String,
        order: Int,
    ): AppResult<WorkoutSession> {
        addedExerciseId = exerciseId
        val exercise = historyFlow.value.flatMap { it.exercises }.firstOrNull { it.exercise.id == exerciseId }?.exercise
            ?: Exercise(id = exerciseId, name = exerciseId.replaceFirstChar(Char::uppercase))
        val updated = active.value.copy(
            exercises = active.value.exercises + ExerciseInSession(
                sessionExerciseId = (active.value.exercises.maxOfOrNull { it.sessionExerciseId } ?: 0L) + 1,
                exercise = exercise,
                order = order,
            ),
        )
        active.value = updated
        return AppResult.Success(updated)
    }

    override suspend fun swapExerciseInSession(
        sessionId: String,
        oldExerciseOrder: Int,
        newExerciseId: String,
    ): AppResult<WorkoutSession> {
        swappedExerciseId = newExerciseId
        val exercise = Exercise(id = newExerciseId, name = newExerciseId.replaceFirstChar(Char::uppercase))
        val updated = active.value.copy(
            exercises = active.value.exercises.map {
                if (it.order == oldExerciseOrder) it.copy(exercise = exercise, sets = emptyList()) else it
            },
        )
        active.value = updated
        return AppResult.Success(updated)
    }

    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>): AppResult<Unit> {
        reorderCalls += sessionExerciseIds
        if (reorderResult is AppResult.Success) {
            val exercisesById = active.value.exercises.associateBy { it.sessionExerciseId }
            active.value = active.value.copy(
                exercises = sessionExerciseIds.mapIndexed { index, id ->
                    exercisesById.getValue(id).copy(order = index)
                },
            )
        }
        return reorderResult
    }

    override suspend fun updateExerciseNotes(
        sessionId: String,
        exerciseOrder: Int,
        notes: String?,
    ): AppResult<WorkoutSession> {
        updatedExerciseNotes += notes
        if (failNotes) return AppResult.Error(DomainError.StorageError)
        active.value = active.value.copy(exercises = active.value.exercises.map {
            if (it.order == exerciseOrder) it.copy(notes = notes) else it
        })
        return AppResult.Success(active.value)
    }

    override suspend fun updateExerciseNotesById(sessionId: String, occurrenceId: Long, notes: String?): AppResult<WorkoutSession> {
        notesWriteGate?.await()
        if (active.value.sessionId != sessionId) return AppResult.Error(DomainError.SessionError.NotFound)
        val occurrence = active.value.exercises.firstOrNull { it.sessionExerciseId == occurrenceId }
            ?: return AppResult.Error(DomainError.SessionError.NotFound)
        return updateExerciseNotes(sessionId, occurrence.order, notes)
    }

    override suspend fun updateExerciseRest(sessionId: String, occurrenceId: Long, seconds: Int): AppResult<WorkoutSession> {
        exerciseRestUpdates += occurrenceId to seconds
        if (failExerciseRest) return AppResult.Error(DomainError.SessionError.NotFound)
        active.value = active.value.copy(exercises = active.value.exercises.map { occurrence ->
            if (occurrence.sessionExerciseId == occurrenceId) occurrence.copy(restBetweenSets = seconds.seconds) else occurrence
        })
        return AppResult.Success(active.value)
    }

    override suspend fun getLastExerciseNotes(exerciseId: String): String? = error("Use batched notes")

    override suspend fun getLastExerciseNotes(exerciseIds: List<String>): Map<String, String?> {
        noteBatches += exerciseIds
        return exerciseIds.associateWith { lastExerciseNotes }
    }
}

private class FakeTimerServiceManager : TimerServiceManager {
    val startedDurations = mutableListOf<Long>()
    val startedPreferences = mutableListOf<TimerPreferences>()
    val continuedDurations = mutableListOf<Long>()
    val pausedAtMilliseconds = mutableListOf<Long?>()

    override fun startTimer(durationMilliseconds: Long) {
        startedDurations += durationMilliseconds
    }
    override fun startTimer(durationMilliseconds: Long, preferences: TimerPreferences) {
        startedDurations += durationMilliseconds
        startedPreferences += preferences
    }
    override fun continueTimer(durationMilliseconds: Long, preferences: TimerPreferences) {
        continuedDurations += durationMilliseconds
        startedDurations += durationMilliseconds
    }
    override fun stopTimer() = Unit
    override fun pauseTimer(remainingMilliseconds: Long?) {
        pausedAtMilliseconds += remainingMilliseconds
    }
    override fun resumeTimer() = Unit
}

private fun activeSession(exercise: Exercise): WorkoutSession = WorkoutSession(
    sessionId = "active-session",
    name = "Active Workout",
    exercises = listOf(
        ExerciseInSession(
            sessionExerciseId = 1,
            exercise = exercise,
            order = 0,
            sets = listOf(RecordedSet(reps = 8, weightKg = 50.0, setType = SetType.Normal)),
        ),
    ),
    startedAt = Instant.fromEpochMilliseconds(0),
)

private fun completedSession(
    id: String,
    templateId: String,
    exercise: Exercise,
    weightKg: Double,
    startedAtMillis: Long,
): WorkoutSession = WorkoutSession(
    sessionId = id,
    templateId = templateId,
    name = id,
    exercises = listOf(
        ExerciseInSession(
            exercise = exercise,
            order = 0,
            sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = weightKg)),
        ),
    ),
    startedAt = Instant.fromEpochMilliseconds(startedAtMillis),
    endedAt = Instant.fromEpochMilliseconds(startedAtMillis + 500),
    status = SessionStatus.COMPLETED,
)
