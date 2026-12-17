package app.kinetic.workout.presentation.history

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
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
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class HistoricWorkoutEditorScreenModelTest {
    @Test
    fun `new and existing historic drafts wait for persisted PB baseline and reject ties`() = runTest {
        for (isNew in listOf(false, true)) {
            val exercise = Exercise("bench", "Bench")
            val baseline = historicSession(exercise).copy(sessionId = "baseline",
                startedAt = Instant.parse("2026-01-01T10:00:00Z"), endedAt = Instant.parse("2026-01-01T11:00:00Z"))
            val current = baseline.copy(sessionId = "current", startedAt = baseline.startedAt + 120.seconds)
            val gate = CompletableDeferred<Unit>()
            val repository = FakeHistoricSessionRepository(current, listOf(baseline)).apply { historyGate = gate }
            val model = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
            model.loadSession(if (isNew) null else current.sessionId)
            runCurrent()
            if (isNew) model.addExercise(exercise)
            val occurrence = model.state.value.session!!.exercises.single()
            val recorded = baseline.exercises.single().sets.single()
            model.updateSets(occurrence.order, listOf(app.kinetic.workout.ui.components.SetInputState(
                setOrder = 1, weight = recorded.weightKg.toString(), weightKg = recorded.weightKg,
                reps = recorded.reps.toString(), completed = true)))
            assertTrue(model.state.value.recordDimensions.isEmpty())
            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(model.state.value.recordDimensions.isEmpty())
            model.onDispose()
        }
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
    fun `historic bodyweight edits preserve snapshots and legacy rows and new added loads snapshot at save`() = runTest {
        val exercise = Exercise("builtin-weighted-pull-up", "Weighted", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT))
        val original = historicSession(exercise).let { session -> session.copy(exercises = listOf(session.exercises.single().copy(sets = listOf(
            RecordedSet(id = 1, reps = 8, weightKg = 100.0, bodyweightKg = 80.0),
            RecordedSet(id = 2, reps = 8, weightKg = 20.0),
        )))) }
        val repository = FakeHistoricSessionRepository(original)
        repository.latestBodyweight = AppResult.Success(90.0)
        val model = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        model.loadSession(original.sessionId)
        advanceUntilIdle()
        model.updateSets(1, listOf(
            app.kinetic.workout.ui.components.SetInputState(setOrder = 1, weight = "44.09", weightKg = 20.0, reps = "10", completed = true),
            app.kinetic.workout.ui.components.SetInputState(setOrder = 2, weight = "44.09", weightKg = 20.0, reps = "10", completed = true),
            app.kinetic.workout.ui.components.SetInputState(setOrder = 3, weight = "66.14", weightKg = 30.0, reps = "8", completed = true),
        ), WeightUnit.LBS)
        model.saveChanges()
        advanceUntilIdle()
        val saved = repository.savedSession!!.exercises.single().sets
        assertEquals(listOf(100.0, 20.0, 120.0), saved.map { it.weightKg })
        assertEquals(listOf(80.0, null, 90.0), saved.map { it.bodyweightKg })
        repository.latestBodyweight = AppResult.Success(100.0)
        model.updateSessionName("Edited title")
        model.saveChanges()
        advanceUntilIdle()
        assertEquals(saved, repository.savedSession!!.exercises.single().sets)
        model.onDispose()
        val reopened = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        reopened.loadSession(original.sessionId)
        advanceUntilIdle()
        reopened.updateSets(1, listOf(
            app.kinetic.workout.ui.components.SetInputState(setOrder = 1, weight = "25", weightKg = 25.0, reps = "10", completed = true),
            app.kinetic.workout.ui.components.SetInputState(setOrder = 2, weight = "20", weightKg = 20.0, reps = "10", completed = true),
            app.kinetic.workout.ui.components.SetInputState(setOrder = 3, weight = "30", weightKg = 30.0, reps = "8", completed = true),
        ), WeightUnit.KG)
        reopened.saveChanges()
        advanceUntilIdle()
        assertEquals(listOf(105.0, 20.0, 120.0), repository.savedSession!!.exercises.single().sets.map { it.weightKg })
        assertEquals(listOf(80.0, null, 90.0), repository.savedSession!!.exercises.single().sets.map { it.bodyweightKg })
        reopened.onDispose()
    }

    @Test
    fun `ordinary historic bodyweight logs reps with zero fallback and failed measurement lookup keeps drafts`() = runTest {
        val exercise = Exercise("plain", "Plain", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT))
        val repository = FakeHistoricSessionRepository(historicSession(exercise).let { it.copy(exercises = listOf(it.exercises.single().copy(sets = emptyList()))) })
        val model = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        model.loadSession("historic-session")
        advanceUntilIdle()
        model.updateSets(1, listOf(app.kinetic.workout.ui.components.SetInputState(setOrder = 1, reps = "8", completed = true)))
        val draft = model.state.value.session
        repository.latestBodyweight = AppResult.Error(DomainError.StorageError)
        model.saveChanges()
        advanceUntilIdle()
        assertNull(repository.savedSession)
        assertEquals(draft, model.state.value.session)
        repository.latestBodyweight = AppResult.Success(0.0)
        model.saveChanges()
        advanceUntilIdle()
        val set = repository.savedSession!!.exercises.single().sets.single()
        assertEquals(0.0, set.weightKg)
        assertEquals(0.0, set.bodyweightKg)
        model.onDispose()
    }

    @Test
    fun `workout photo removal stays a draft until historic changes are saved`() = runTest {
        val exercise = Exercise("existing", "Existing")
        val photos = listOf("check_in_photos/photo_front.jpg")
        val repository = FakeHistoricSessionRepository(historicSession(exercise).copy(photoUris = photos))
        val model = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        model.loadSession("historic-session")
        advanceUntilIdle()
        assertEquals(photos, model.state.value.session!!.photoUris)
        model.updatePhotos(emptyList())
        assertNull(repository.savedSession)
        model.saveChanges()
        advanceUntilIdle()
        assertEquals(emptyList(), repository.savedSession!!.photoUris)
        model.onDispose()
    }

    @Test
    fun `reentering the same historic session preserves editor drafts`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val screenModel = historicScreenModel(
            FakeHistoricSessionRepository(historicSession(exercise)),
            FakeHistoricExerciseRepository(listOf(exercise)),
        )
        screenModel.loadSession("historic-session")
        advanceUntilIdle()
        screenModel.updateSessionName("Unsaved name")
        screenModel.updateDurationMinutes("invalid")
        val draft = screenModel.state.value

        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        assertEquals(draft, screenModel.state.value)
        screenModel.onDispose()
    }

    @Test
    fun `reentering a new historic workout preserves its identity and edits`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val screenModel = historicScreenModel(
            FakeHistoricSessionRepository(historicSession(exercise)),
            FakeHistoricExerciseRepository(listOf(exercise)),
        )
        screenModel.loadSession(null)
        advanceUntilIdle()
        screenModel.updateSessionName("Unsaved workout")
        val draft = screenModel.state.value

        screenModel.loadSession(null)
        advanceUntilIdle()

        assertEquals(draft, screenModel.state.value)
        screenModel.onDispose()
    }

    @Test
    fun `automatic record uses the displayed row key when a historic set has no persisted order`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val screenModel = historicScreenModel(
            FakeHistoricSessionRepository(historicSession(exercise)),
            FakeHistoricExerciseRepository(listOf(exercise)),
        )

        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        assertEquals(
            setOf(
                app.kinetic.workout.domain.stats.PersonalRecordDimension.WEIGHT,
                app.kinetic.workout.domain.stats.PersonalRecordDimension.ESTIMATED_ONE_REP_MAX,
                app.kinetic.workout.domain.stats.PersonalRecordDimension.SET_VOLUME,
            ),
            screenModel.state.value.recordDimensions.getValue(HistoricSetRecordKey(1, 1)),
        )
        screenModel.onDispose()
    }

    @Test
    fun `creating an exercise persists it and saves an added historic exercise`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeHistoricSessionRepository(historicSession(existing))
        val exerciseRepository = FakeHistoricExerciseRepository(listOf(existing))
        val screenModel = historicScreenModel(sessionRepository, exerciseRepository)
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        val created = Exercise(id = "created", name = "Created")
        screenModel.createExercise(created)
        advanceUntilIdle()

        assertEquals(emptyList(), exerciseRepository.createdExercises)
        assertTrue(screenModel.state.value.isDirty)
        assertEquals(
            listOf("existing", "created"),
            screenModel.state.value.session?.exercises?.map { it.exercise.id },
        )

        screenModel.saveChanges()
        advanceUntilIdle()

        assertEquals(listOf(created), sessionRepository.lastCatalogEdits.values.toList())
        assertEquals(
            listOf("existing", "created"),
            sessionRepository.savedSession?.exercises?.map { it.exercise.id },
        )
        screenModel.onDispose()
    }

    @Test
    fun `creating an exercise from swap replaces the historic exercise and clears its sets`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeHistoricSessionRepository(historicSession(existing))
        val exerciseRepository = FakeHistoricExerciseRepository(listOf(existing))
        val screenModel = historicScreenModel(sessionRepository, exerciseRepository)
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        val created = Exercise(id = "created", name = "Created")
        screenModel.createExercise(created, replaceOrder = 1)
        advanceUntilIdle()

        val replaced = screenModel.state.value.session?.exercises?.single()
        assertEquals("created", replaced?.exercise?.id)
        assertEquals(emptyList(), replaced?.sets)
        screenModel.onDispose()
    }

    @Test
    fun `exercise creation blocks duplicate creation and parent save before dispatch`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeHistoricSessionRepository(historicSession(existing))
        val exerciseRepository = FakeHistoricExerciseRepository(listOf(existing))
        val screenModel = historicScreenModel(sessionRepository, exerciseRepository)
        screenModel.loadSession("historic-session")
        advanceUntilIdle()
        val created = Exercise(id = "created", name = "Created")

        screenModel.createExercise(created)
        screenModel.createExercise(created)
        screenModel.saveChanges()

        assertTrue(screenModel.state.value.isSaving)
        advanceUntilIdle()
        assertEquals(emptyList(), exerciseRepository.createdExercises)
        assertEquals(listOf(created), sessionRepository.lastCatalogEdits.values.toList())
        assertEquals(listOf("existing", "created"), sessionRepository.savedSession?.exercises?.map { it.exercise.id })
        screenModel.onDispose()
    }

    @Test
    fun `editing an exercise persists the catalog update and refreshes historic state`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeHistoricSessionRepository(historicSession(existing))
        val exerciseRepository = FakeHistoricExerciseRepository(listOf(existing))
        val screenModel = historicScreenModel(sessionRepository, exerciseRepository)
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        val updated = existing.copy(name = "Updated")
        screenModel.updateExercise(updated)
        advanceUntilIdle()

        assertEquals(emptyList(), exerciseRepository.updatedExercises)
        assertEquals("Updated", screenModel.state.value.session?.exercises?.single()?.exercise?.name)
        assertTrue(screenModel.state.value.isDirty)
        screenModel.saveChanges()
        advanceUntilIdle()
        assertEquals(mapOf("existing" to updated), sessionRepository.lastCatalogEdits)
        screenModel.onDispose()
    }

    @Test
    fun `set edits persist only completed rows and remove stale planned rows`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val initial = historicSession(exercise).copy(
            exercises = listOf(
                historicSession(exercise).exercises.single().copy(
                    sets = listOf(
                        RecordedSet(id = 1, reps = 8, weightKg = 50.0),
                        RecordedSet(id = 2, reps = 9, weightKg = 55.0),
                        RecordedSet(id = 3, reps = 10, weightKg = 60.0),
                    ),
                    plannedSetTargets = listOf(
                        TemplateSetTarget(1, targetReps = 8),
                        TemplateSetTarget(2, targetReps = 9),
                        TemplateSetTarget(3, targetReps = 10),
                    ),
                ),
            ),
        )
        val sessionRepository = FakeHistoricSessionRepository(initial)
        val screenModel = historicScreenModel(sessionRepository, FakeHistoricExerciseRepository(listOf(exercise)))
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        screenModel.updateSets(
            exerciseOrder = 1,
            setInputs = listOf(
                app.kinetic.workout.ui.components.SetInputState(
                    setOrder = 1,
                    reps = "7",
                    weight = "45",
                    completed = true,
                ),
                app.kinetic.workout.ui.components.SetInputState(
                    setOrder = 2,
                    reps = "9",
                    weight = "55",
                    completed = false,
                ),
                app.kinetic.workout.ui.components.SetInputState(
                    setOrder = 3,
                    reps = "11",
                    weight = "65",
                    completed = true,
                ),
            ),
        )

        val updated = screenModel.state.value.session?.exercises?.single()
        assertEquals(listOf(1, 3), updated?.sets?.map { it.id })
        assertEquals(listOf(7, 11), updated?.sets?.map { it.reps })
        assertEquals(listOf(1, 3), updated?.plannedSetTargets?.map { it.order })
        assertEquals(2, updated?.targetSets)
        screenModel.onDispose()
    }

    @Test
    fun `set edits parse displayed pounds into canonical kilograms`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeHistoricSessionRepository(historicSession(exercise))
        val screenModel = historicScreenModel(sessionRepository, FakeHistoricExerciseRepository(listOf(exercise)))
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        screenModel.updateSets(
            exerciseOrder = 1,
            setInputs = listOf(
                app.kinetic.workout.ui.components.SetInputState(
                    setOrder = 1,
                    reps = "8",
                    weight = "220.462",
                    completed = true,
                ),
            ),
            inputUnit = WeightUnit.LBS,
        )

        val updated = screenModel.state.value.session?.exercises?.single()
        assertEquals(100.0, updated?.sets?.single()?.weightKg ?: 0.0, 0.0001)
        screenModel.onDispose()
    }

    @Test
    fun `duration set edits preserve duration and normalize weighted fields`() = runTest {
        val exercise = Exercise(
            id = "treadmill",
            name = "Treadmill Walk",
            trackingType = ExerciseTrackingType.DURATION,
        )
        val initial = historicSession(exercise).copy(
            exercises = listOf(
                historicSession(exercise).exercises.single().copy(
                    sets = listOf(RecordedSet(id = 1, reps = 1, weightKg = null, duration = 45.seconds)),
                ),
            ),
        )
        val repository = FakeHistoricSessionRepository(initial)
        val screenModel = historicScreenModel(
            repository,
            FakeHistoricExerciseRepository(listOf(exercise)),
        )
        screenModel.loadSession(initial.sessionId)
        advanceUntilIdle()

        screenModel.updateSets(
            exerciseOrder = 1,
            setInputs = listOf(
                app.kinetic.workout.ui.components.SetInputState(
                    setOrder = 1,
                    durationSeconds = "90",
                    weight = "100",
                    reps = "12",
                    completed = true,
                ),
            ),
        )

        val updated = screenModel.state.value.session?.exercises?.single()?.sets?.single()
        assertEquals(90.seconds, updated?.duration)
        assertNull(updated?.weightKg)
        assertEquals(1, updated?.reps)
        screenModel.saveChanges()
        advanceUntilIdle()
        assertEquals(90.seconds, repository.savedSession?.exercises?.single()?.sets?.single()?.duration)
        screenModel.onDispose()
    }

    @Test
    fun `invalid duration draft remains blocking after another exercise changes`() = runTest {
        val durationExercise = Exercise(
            id = "duration",
            name = "Dead Hang",
            trackingType = ExerciseTrackingType.DURATION,
        )
        val weightedExercise = Exercise(id = "weighted", name = "Bench Press")
        val baseSession = historicSession(durationExercise)
        val initial = baseSession.copy(
            exercises = listOf(
                baseSession.exercises.single().copy(
                    sets = listOf(RecordedSet(id = 1, reps = 1, weightKg = null, duration = 45.seconds)),
                ),
                baseSession.exercises.single().copy(
                    exercise = weightedExercise,
                    order = 2,
                    sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 50.0)),
                ),
            ),
        )
        val repository = FakeHistoricSessionRepository(initial)
        val screenModel = historicScreenModel(
            repository,
            FakeHistoricExerciseRepository(listOf(durationExercise, weightedExercise)),
        )
        screenModel.loadSession(initial.sessionId)
        advanceUntilIdle()

        screenModel.updateSets(
            exerciseOrder = 1,
            setInputs = listOf(
                app.kinetic.workout.ui.components.SetInputState(
                    setOrder = 1,
                    durationSeconds = "",
                    completed = true,
                ),
            ),
        )
        screenModel.updateSets(
            exerciseOrder = 2,
            setInputs = listOf(
                app.kinetic.workout.ui.components.SetInputState(
                    setOrder = 1,
                    reps = "9",
                    weight = "50",
                    completed = true,
                ),
            ),
        )
        screenModel.saveChanges()
        advanceUntilIdle()

        assertEquals(null, repository.savedSession)
        assertEquals("Enter a positive duration in seconds", screenModel.state.value.setsError)
        screenModel.onDispose()
    }

    @Test
    fun `rounded historic display retains its canonical weight when another value changes`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val sessionRepository = FakeHistoricSessionRepository(historicSession(exercise))
        val screenModel = historicScreenModel(sessionRepository, FakeHistoricExerciseRepository(listOf(exercise)))
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        screenModel.updateSets(
            exerciseOrder = 1,
            setInputs = listOf(
                app.kinetic.workout.ui.components.SetInputState(
                    setOrder = 1,
                    reps = "9",
                    weight = "220.46",
                    weightKg = 100.000123,
                    completed = true,
                ),
            ),
            inputUnit = WeightUnit.LBS,
        )

        val updated = screenModel.state.value.session?.exercises?.single()?.sets?.single()
        assertEquals(9, updated?.reps)
        assertEquals(100.000123, updated?.weightKg)
        screenModel.onDispose()
    }

    @Test
    fun `RIR edits keep stored RPE of unchanged effort values`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val session = historicSession(exercise).let { base ->
            base.copy(exercises = listOf(base.exercises.single().copy(sets = listOf(
                RecordedSet(id = 1, reps = 8, weightKg = 50.0, rpe = 8.0),
                RecordedSet(id = 2, reps = 8, weightKg = 50.0, rpe = 10.0),
            ))))
        }
        val user = User(
            id = "user", username = "user", displayName = "User", firstName = null, lastName = null, bio = null,
            profilePhotoUrl = null, birthDate = null, gender = null,
            experienceLevel = app.kinetic.workout.domain.model.ExperienceLevel.BEGINNER, bodyWeight = null, height = null,
            preferences = KineticPreferences(ui = app.kinetic.workout.domain.model.preferences.UiPreferences(
                advancedTrackingMode = app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode.RIR,
            )),
            createdAt = Instant.fromEpochMilliseconds(0), updatedAt = Instant.fromEpochMilliseconds(0), version = 1,
        )
        val screenModel = historicScreenModel(
            FakeHistoricSessionRepository(session), FakeHistoricExerciseRepository(listOf(exercise)), user = user,
        )
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        screenModel.updateSets(
            exerciseOrder = 1,
            setInputs = listOf(
                app.kinetic.workout.ui.components.SetInputState(setOrder = 1, reps = "8", weight = "50", weightKg = 50.0, rpe = "1", completed = true),
                app.kinetic.workout.ui.components.SetInputState(setOrder = 2, reps = "9", weight = "50", weightKg = 50.0, rpe = "0", completed = true),
            ),
            inputUnit = WeightUnit.KG,
        )

        val sets = screenModel.state.value.session?.exercises?.single()?.sets.orEmpty()
        assertEquals(listOf(8.0, 10.0), sets.map { it.rpe })
        assertEquals(9, sets[1].reps)
        screenModel.onDispose()
    }

    @Test
    fun `historic note hint is blank when last performed occurrence has no note and stays display only`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val occurrence = historicSession(exercise).exercises.single()
        val target = historicSession(exercise).copy(startedAt = Instant.fromEpochMilliseconds(300))
        val plannedOnly = historicSession(exercise).copy(
            sessionId = "planned-only",
            startedAt = Instant.fromEpochMilliseconds(250),
            exercises = listOf(
                occurrence.copy(sets = emptyList(), plannedSetTargets = listOf(TemplateSetTarget(order = 1)), notes = "Planned cue"),
            ),
        )
        val latestPerformed = historicSession(exercise).copy(
            sessionId = "latest-performed",
            startedAt = Instant.fromEpochMilliseconds(200),
            exercises = listOf(
                occurrence.copy(sessionExerciseId = 1, order = 1, notes = "First cue"),
                occurrence.copy(sessionExerciseId = 2, order = 2, notes = null),
            ),
        )
        val olderWithNote = historicSession(exercise).copy(
            sessionId = "older-with-note",
            startedAt = Instant.fromEpochMilliseconds(100),
            exercises = listOf(occurrence.copy(notes = "Keep elbows tucked")),
        )
        val activeWithNote = historicSession(exercise).copy(
            sessionId = "active-with-note",
            status = SessionStatus.IN_PROGRESS,
            startedAt = Instant.fromEpochMilliseconds(150),
            exercises = listOf(occurrence.copy(notes = "Active cue")),
        )
        val laterWithNote = historicSession(exercise).copy(
            sessionId = "later-with-note",
            startedAt = Instant.fromEpochMilliseconds(400),
            exercises = listOf(occurrence.copy(notes = "Future cue")),
        )
        val repository = FakeHistoricSessionRepository(
            initialSession = target,
            history = listOf(laterWithNote, plannedOnly, activeWithNote, olderWithNote, target, latestPerformed),
        )
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))

        screenModel.loadSession(target.sessionId)
        advanceUntilIdle()

        assertTrue(screenModel.state.value.previousNotes.containsKey(exercise.id))
        assertNull(screenModel.state.value.previousNotes[exercise.id])
        assertNull(screenModel.state.value.session?.exercises?.single()?.notes)

        screenModel.updateExerciseNotes(exerciseOrder = 1, notes = "Current cue")

        assertEquals("Current cue", screenModel.state.value.session?.exercises?.single()?.notes)
        assertNull(screenModel.state.value.previousNotes[exercise.id])
        assertNull(repository.savedSession)
        screenModel.onDispose()
    }

    @Test
    fun `historic note hint uses last performed occurrence including warmups`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val occurrence = historicSession(exercise).exercises.single()
        val target = historicSession(exercise).copy(startedAt = Instant.fromEpochMilliseconds(300))
        val latestPerformed = historicSession(exercise).copy(
            sessionId = "latest-performed",
            startedAt = Instant.fromEpochMilliseconds(200),
            exercises = listOf(
                occurrence.copy(sessionExerciseId = 1, order = 1, notes = "First cue"),
                occurrence.copy(
                    sessionExerciseId = 2,
                    order = 2,
                    notes = "Second cue",
                    sets = listOf(RecordedSet(reps = 5, weightKg = 20.0, setType = SetType.Warmup)),
                ),
            ),
        )
        val olderWithNote = historicSession(exercise).copy(
            sessionId = "older-with-note",
            startedAt = Instant.fromEpochMilliseconds(100),
            exercises = listOf(occurrence.copy(notes = "Keep elbows tucked")),
        )
        val repository = FakeHistoricSessionRepository(
            initialSession = target,
            history = listOf(olderWithNote, latestPerformed, target),
        )
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))

        screenModel.loadSession(target.sessionId)
        advanceUntilIdle()

        assertEquals("Second cue", screenModel.state.value.previousNotes[exercise.id])
        screenModel.onDispose()
    }

    @Test
    fun `historic note hint breaks equal starts by session id order`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val occurrence = historicSession(exercise).exercises.single()
        val target = historicSession(exercise).copy(startedAt = Instant.fromEpochMilliseconds(300))
        val tieEarlier = historicSession(exercise).copy(
            sessionId = "session-z",
            startedAt = Instant.fromEpochMilliseconds(300),
            exercises = listOf(occurrence.copy(notes = "Tie cue")),
        )
        val tieNewer = historicSession(exercise).copy(
            sessionId = "aaa-session",
            startedAt = Instant.fromEpochMilliseconds(300),
            exercises = listOf(occurrence.copy(notes = "Newer tie cue")),
        )
        val older = historicSession(exercise).copy(
            sessionId = "older",
            startedAt = Instant.fromEpochMilliseconds(200),
            exercises = listOf(occurrence.copy(notes = "Older cue")),
        )
        val repository = FakeHistoricSessionRepository(
            initialSession = target,
            history = listOf(tieNewer, older, tieEarlier, target),
        )
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))

        screenModel.loadSession(target.sessionId)
        advanceUntilIdle()

        assertEquals("Tie cue", screenModel.state.value.previousNotes[exercise.id])
        screenModel.onDispose()
    }

    @Test
    fun `historic note hint refreshes when the draft start changes`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val occurrence = historicSession(exercise).exercises.single()
        val zone = TimeZone.currentSystemDefault()
        fun at(hour: Int) = LocalDateTime(2026, 1, 2, hour, 0).toInstant(zone)
        val target = historicSession(exercise).copy(startedAt = at(12), endedAt = at(13))
        val atEleven = historicSession(exercise).copy(
            sessionId = "at-eleven",
            startedAt = at(11),
            endedAt = at(12),
            exercises = listOf(occurrence.copy(notes = "Eleven cue")),
        )
        val atNine = historicSession(exercise).copy(
            sessionId = "at-nine",
            startedAt = at(9),
            endedAt = at(10),
            exercises = listOf(occurrence.copy(notes = "Nine cue")),
        )
        val repository = FakeHistoricSessionRepository(
            initialSession = target,
            history = listOf(atNine, target, atEleven),
        )
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        screenModel.loadSession(target.sessionId)
        advanceUntilIdle()
        assertEquals("Eleven cue", screenModel.state.value.previousNotes[exercise.id])

        screenModel.updateSessionStartTime(10, 0)
        advanceUntilIdle()

        assertEquals("Nine cue", screenModel.state.value.previousNotes[exercise.id])
        assertNull(repository.savedSession)
        screenModel.onDispose()
    }

    @Test
    fun `historic note hint refreshes when exercises are added and swapped`() = runTest {
        val first = Exercise(id = "first", name = "First")
        val second = Exercise(id = "second", name = "Second")
        val target = historicSession(first).copy(startedAt = Instant.fromEpochMilliseconds(300))
        val earlier = historicSession(first).copy(
            sessionId = "earlier",
            startedAt = Instant.fromEpochMilliseconds(200),
            exercises = listOf(
                historicSession(first).exercises.single().copy(sessionExerciseId = 1, order = 1, notes = "First cue"),
                historicSession(second).exercises.single().copy(sessionExerciseId = 2, order = 2, notes = "Second cue"),
            ),
        )
        val repository = FakeHistoricSessionRepository(
            initialSession = target,
            history = listOf(earlier, target),
        )
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(first, second)))
        screenModel.loadSession(target.sessionId)
        advanceUntilIdle()
        assertEquals("First cue", screenModel.state.value.previousNotes[first.id])
        assertTrue(second.id !in screenModel.state.value.previousNotes)

        screenModel.addExercise(second)
        advanceUntilIdle()
        assertEquals("Second cue", screenModel.state.value.previousNotes[second.id])

        val addedOrder = screenModel.state.value.session?.exercises?.single { it.exercise.id == second.id }?.order
            ?: error("added exercise missing")
        screenModel.swapExercise(addedOrder, first.id)
        advanceUntilIdle()
        assertEquals("First cue", screenModel.state.value.previousNotes[first.id])
        assertTrue(second.id !in screenModel.state.value.previousNotes)
        assertNull(repository.savedSession)
        screenModel.onDispose()
    }

    @Test
    fun `blank historic exercise notes clear the draft`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val initial = historicSession(exercise).copy(
            exercises = listOf(historicSession(exercise).exercises.single().copy(notes = "Old cue")),
        )
        val repository = FakeHistoricSessionRepository(initial)
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        screenModel.loadSession(initial.sessionId)
        advanceUntilIdle()

        screenModel.updateExerciseNotes(exerciseOrder = 1, notes = "   ")

        assertEquals(null, screenModel.state.value.session?.exercises?.single()?.notes)
        screenModel.onDispose()
    }

    @Test
    fun `unchanged historic duration preserves exact timestamps when saving other edits`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val initial = historicSession(exercise).copy(
            startedAt = Instant.parse("2026-08-10T10:15:00.123Z"),
            endedAt = Instant.parse("2026-08-10T11:45:37.456Z"),
        )
        val repository = FakeHistoricSessionRepository(initial)
        val model = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        model.loadSession(initial.sessionId)
        advanceUntilIdle()
        assertEquals("90", model.state.value.durationMinutesInput)
        model.updateSessionNotes("Changed note")
        model.saveChanges()
        advanceUntilIdle()
        assertEquals(initial.startedAt, repository.savedSession?.startedAt)
        assertEquals(initial.endedAt, repository.savedSession?.endedAt)
        assertEquals(initial.actualDuration, repository.savedSession?.actualDuration)
        model.onDispose()
    }

    @Test
    fun `changing historic date preserves duration and time edits update notes`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val initial = historicSession(exercise).copy(
            startedAt = Instant.parse("2026-08-10T10:15:00Z"),
            endedAt = Instant.parse("2026-08-10T11:45:00Z"),
        )
        val repository = FakeHistoricSessionRepository(initial)
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        screenModel.loadSession(initial.sessionId)
        advanceUntilIdle()

        screenModel.updateSessionDate(LocalDate(2026, 7, 4))
        assertEquals(90, screenModel.state.value.session?.actualDuration?.inWholeMinutes)
        assertEquals(
            LocalDate(2026, 7, 4),
            screenModel.state.value.session?.startedAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.date,
        )
        screenModel.updateSessionStartTime(8, 30)
        screenModel.updateDurationMinutes("75")
        screenModel.updateSessionNotes("Felt strong")
        screenModel.saveChanges()
        advanceUntilIdle()

        assertEquals(75, repository.savedSession?.actualDuration?.inWholeMinutes)
        assertEquals("Felt strong", repository.savedSession?.notes)
        assertEquals(8, repository.savedSession?.startedAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.hour)
        assertEquals(30, repository.savedSession?.startedAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.minute)
        screenModel.onDispose()
    }

    @Test
    fun `set editing preserves metadata not exposed by historic fields`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val originalSet = RecordedSet(
            id = 1,
            reps = 8,
            weightKg = 50.0,
            duration = 30.seconds,
            restTaken = 90.seconds,
            distanceMeters = 123.0,
            notes = "metadata",
        )
        val initial = historicSession(exercise).copy(
            exercises = listOf(historicSession(exercise).exercises.single().copy(sets = listOf(originalSet))),
        )
        val screenModel = historicScreenModel(
            FakeHistoricSessionRepository(initial),
            FakeHistoricExerciseRepository(listOf(exercise)),
        )
        screenModel.loadSession(initial.sessionId)
        advanceUntilIdle()

        screenModel.updateSets(
            1,
            listOf(app.kinetic.workout.ui.components.SetInputState(setOrder = 1, reps = "9", weight = "55", completed = true)),
        )

        val updated = screenModel.state.value.session?.exercises?.single()?.sets?.single()
        assertEquals(9, updated?.reps)
        assertEquals(30.seconds, updated?.duration)
        assertEquals(90.seconds, updated?.restTaken)
        assertEquals(123.0, updated?.distanceMeters)
        assertEquals("metadata", updated?.notes)
        screenModel.onDispose()
    }

    @Test
    fun `direct historic creation uses completed path without starting active workout`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeHistoricSessionRepository(historicSession(exercise))
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        screenModel.loadSession(null)

        screenModel.updateSessionName("Late log")
        screenModel.addExercise(exercise)
        screenModel.updateSets(
            exerciseOrder = 1,
            setInputs = listOf(
                app.kinetic.workout.ui.components.SetInputState(reps = "5", weight = "50", completed = true),
            ),
        )
        screenModel.saveChanges()
        advanceUntilIdle()

        assertEquals(0, repository.startSessionCalls)
        assertEquals(SessionStatus.COMPLETED, repository.createdSession?.status)
        assertEquals("Late log", repository.createdSession?.name)
        screenModel.onDispose()
    }

    @Test
    fun `invalid duration draft cannot save the previous valid duration`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val repository = FakeHistoricSessionRepository(historicSession(exercise))
        val screenModel = historicScreenModel(repository, FakeHistoricExerciseRepository(listOf(exercise)))
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        screenModel.updateDurationMinutes("0")
        screenModel.saveChanges()
        advanceUntilIdle()

        assertEquals(null, repository.savedSession)
        assertEquals("Enter a valid workout duration", screenModel.state.value.error)
        screenModel.onDispose()
    }

    @Test
    fun `saveAsTemplate validates non-blank name and reports error`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val screenModel = historicScreenModel(
            FakeHistoricSessionRepository(historicSession(exercise)),
            FakeHistoricExerciseRepository(listOf(exercise)),
        )
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        screenModel.saveAsTemplate("   ")
        advanceUntilIdle()

        assertEquals("Template name cannot be blank", screenModel.state.value.templateSaveError)
        assertNull(screenModel.state.value.templateSaveMessage)
        screenModel.onDispose()
    }

    @Test
    fun `saveAsTemplate prevents duplicate name and reports error`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val templateRepository = FakeHistoricTemplateRepository(
            createResult = AppResult.Error(DomainError.TemplateError.AlreadyExists),
        )
        val screenModel = historicScreenModel(
            FakeHistoricSessionRepository(historicSession(exercise)),
            FakeHistoricExerciseRepository(listOf(exercise)),
            templateRepository = templateRepository,
        )
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        screenModel.saveAsTemplate("Existing Template")
        advanceUntilIdle()

        assertEquals("A workout template named 'Existing Template' already exists", screenModel.state.value.templateSaveError)
        assertNull(screenModel.state.value.templateSaveMessage)
        screenModel.onDispose()
    }

    @Test
    fun `saveAsTemplate creates template with exercises and sets message`() = runTest {
        val exercise = Exercise(id = "existing", name = "Existing")
        val templateRepository = FakeHistoricTemplateRepository()
        val screenModel = historicScreenModel(
            FakeHistoricSessionRepository(historicSession(exercise)),
            FakeHistoricExerciseRepository(listOf(exercise)),
            templateRepository = templateRepository,
        )
        screenModel.loadSession("historic-session")
        advanceUntilIdle()

        var callbackCalled = false
        screenModel.saveAsTemplate("Upper Body") {
            callbackCalled = true
        }
        advanceUntilIdle()

        assertTrue(callbackCalled)
        assertNull(screenModel.state.value.templateSaveError)
        assertEquals("Saved 'Upper Body' as template", screenModel.state.value.templateSaveMessage)
        val created = templateRepository.createdTemplates.single()
        assertEquals("Upper Body", created.name)
        assertEquals(1, created.exercises.size)
        assertEquals("existing", created.exercises.single().exercise.id)

        screenModel.clearTemplateSaveStatus()
        assertNull(screenModel.state.value.templateSaveError)
        assertNull(screenModel.state.value.templateSaveMessage)
        screenModel.onDispose()
    }

    @Test
    fun `reorderExercises persists permutation and updates order on success`() = runTest {
        val exercise1 = Exercise(id = "ex1", name = "Bench Press")
        val exercise2 = Exercise(id = "ex2", name = "Squat")
        val session = WorkoutSession(
            sessionId = "historic-session",
            name = "Historic Workout",
            exercises = listOf(
                ExerciseInSession(
                    sessionExerciseId = 101L,
                    exercise = exercise1,
                    order = 0,
                    sets = listOf(RecordedSet(reps = 8, weightKg = 50.0, setType = SetType.Normal)),
                ),
                ExerciseInSession(
                    sessionExerciseId = 102L,
                    exercise = exercise2,
                    order = 1,
                    sets = listOf(RecordedSet(reps = 10, weightKg = 60.0, setType = SetType.Normal)),
                ),
            ),
            startedAt = Instant.fromEpochMilliseconds(0),
            endedAt = Instant.fromEpochMilliseconds(3_600_000),
            status = SessionStatus.COMPLETED,
        )
        val sessionRepository = FakeHistoricSessionRepository(session)
        val screenModel = historicScreenModel(
            sessionRepository = sessionRepository,
            exerciseRepository = FakeHistoricExerciseRepository(listOf(exercise1, exercise2)),
        )

        screenModel.loadSession(session.sessionId)
        advanceUntilIdle()

        screenModel.reorderExercises(listOf(102L, 101L))
        advanceUntilIdle()

        assertNull(sessionRepository.lastReorderedIds)
        assertTrue(screenModel.state.value.isDirty)
        val exercises = screenModel.state.value.session?.exercises.orEmpty()
        assertEquals(listOf(102L, 101L), exercises.map { it.sessionExerciseId })
        assertEquals(listOf(0, 1), exercises.map { it.order })
        assertNull(screenModel.state.value.error)
        screenModel.onDispose()
    }

    @Test
    fun `discarding draft leaves catalog and reorder untouched while explicit template remains`() = runTest {
        val first = Exercise("first", "First")
        val second = Exercise("second", "Second")
        val original = historicSession(first).copy(exercises = listOf(
            historicSession(first).exercises.single().copy(sessionExerciseId = 101, order = 0),
            ExerciseInSession(sessionExerciseId = 102, exercise = second, order = 1),
        ))
        val repo = FakeHistoricSessionRepository(original)
        val exercises = FakeHistoricExerciseRepository(listOf(first, second))
        val templates = FakeHistoricTemplateRepository()
        val model = historicScreenModel(repo, exercises, templates)
        model.loadSession(original.sessionId)
        advanceUntilIdle()
        model.updateSessionNotes("Discard")
        model.reorderExercises(listOf(102, 101))
        model.updateExercise(first.copy(name = "Draft definition"))
        assertTrue(model.state.value.isDirty)
        model.saveAsTemplate("Explicit template")
        advanceUntilIdle()
        assertEquals(1, templates.createdTemplates.size)
        model.createExercise(Exercise("created", "Created"))
        assertTrue(model.state.value.isDirty)
        model.discardChanges()
        assertEquals(original, model.state.value.session)
        assertTrue(!model.state.value.isDirty)
        assertTrue(model.state.value.availableExercises.none { it.id == "created" })
        model.onDispose()
        assertNull(repo.savedSession)
        assertEquals(original, (repo.getSessionById(original.sessionId) as AppResult.Success).data)
        assertEquals(emptyList(), exercises.createdExercises)
        assertEquals(emptyList(), exercises.updatedExercises)
        assertEquals(1, templates.createdTemplates.size)
    }

    @Test
    fun `template creation saves new dependencies independently and discard preserves them`() = runTest {
        val existing = Exercise("existing", "Existing")
        val templates = FakeHistoricTemplateRepository()
        val sessions = FakeHistoricSessionRepository(historicSession(existing))
        val exercises = FakeHistoricExerciseRepository(listOf(existing))
        val model = historicScreenModel(sessions, exercises, templates)
        model.loadSession("historic-session")
        advanceUntilIdle()
        val created = Exercise("created", "Created")
        model.createExercise(created)
        model.updateSessionName("Unsaved workout")
        model.updateExercise(existing.copy(name = "Unsaved catalog edit"))
        model.saveAsTemplate("Template")
        advanceUntilIdle()
        assertNull(model.state.value.templateSaveError)
        assertEquals(mapOf(created.id to created), templates.savedExercises)
        assertEquals(1, templates.createdTemplates.size)
        assertNull(sessions.savedSession)
        assertTrue(exercises.updatedExercises.isEmpty())
        assertTrue(!model.state.value.isSaved)
        assertTrue(model.state.value.isDirty)
        model.saveAsTemplate("Another template")
        advanceUntilIdle()
        assertEquals(2, templates.createdTemplates.size)
        assertTrue(templates.createdTemplates.map { it.id }.toSet().size == 2)
        model.discardChanges()
        assertEquals(historicSession(existing), model.state.value.session)
        assertEquals(created, model.state.value.availableExercises.first { it.id == created.id })
        assertEquals(mapOf(created.id to created), templates.savedExercises)
        assertEquals(2, templates.createdTemplates.size)
        assertNull(sessions.savedSession)
        model.onDispose()
    }

    @Test
    fun `template failure keeps new dependencies staged and successful retry rebases later workout save`() = runTest {
        val existing = Exercise("existing", "Existing")
        val created = Exercise("created", "Created")
        val templates = FakeHistoricTemplateRepository(createResult = AppResult.Error(DomainError.TemplateError.ExerciseConflict))
        val sessions = FakeHistoricSessionRepository(historicSession(existing))
        val model = historicScreenModel(sessions, FakeHistoricExerciseRepository(listOf(existing)), templates)
        model.loadSession("historic-session")
        advanceUntilIdle()
        model.createExercise(created)
        var callbackCount = 0
        model.saveAsTemplate("Template") { callbackCount++ }
        advanceUntilIdle()
        assertTrue(templates.savedExercises.isEmpty())
        assertTrue(model.state.value.isDirty)
        assertEquals(0, callbackCount)
        assertEquals("An exercise changed elsewhere. Review or replace it before saving the template.", model.state.value.templateSaveError)
        templates.createResult = AppResult.Success(Unit)
        model.saveAsTemplate("Template") { callbackCount++ }
        advanceUntilIdle()
        assertEquals(1, callbackCount)
        assertNull(sessions.savedSession)
        model.saveChanges()
        advanceUntilIdle()
        assertEquals(mapOf(created.id to created), sessions.lastCatalogOriginals)
        assertTrue(sessions.lastCatalogEdits.isEmpty())
        assertTrue(model.state.value.isSaved)
        model.onDispose()
    }

    @Test
    fun `tracking change rejected for other workouts' sets shows the tracking message`() = runTest {
        val first = Exercise("first", "First")
        val repo = FakeHistoricSessionRepository(historicSession(first)).apply {
            draftResult = AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType)
        }
        val model = historicScreenModel(repo, FakeHistoricExerciseRepository(listOf(first)))
        model.loadSession("historic-session")
        advanceUntilIdle()
        model.updateExercise(first.copy(name = "Renamed"))
        model.saveChanges()
        advanceUntilIdle()
        assertEquals("Tracking can't change after sets are logged.", model.state.value.error)
        assertTrue(model.state.value.isDirty)
        model.onDispose()
    }

    @Test
    fun `atomic save conflict keeps all draft edits and exposes recovery`() = runTest {
        val first = Exercise("first", "First")
        val repo = FakeHistoricSessionRepository(historicSession(first)).apply {
            draftResult = AppResult.Error(DomainError.SessionError.VersionConflict)
        }
        val exercises = FakeHistoricExerciseRepository(listOf(first))
        val model = historicScreenModel(repo, exercises)
        model.loadSession("historic-session")
        advanceUntilIdle()
        model.updateSessionName("Draft")
        model.updateExercise(first.copy(name = "Renamed"))
        model.saveChanges()
        advanceUntilIdle()
        assertTrue(model.state.value.isDirty)
        assertTrue(!model.state.value.isSaved)
        assertEquals("Workout changed elsewhere. Save as template or discard and reopen.", model.state.value.error)
        assertNull(repo.savedSession)
        assertEquals(emptyList(), exercises.updatedExercises)
        model.onDispose()
    }

    @Test
    fun `new duplicate occurrences have stable distinct draft identities through reorder and discard`() = runTest {
        val exercise = Exercise("existing", "Existing")
        val repo = FakeHistoricSessionRepository(historicSession(exercise))
        val model = historicScreenModel(repo, FakeHistoricExerciseRepository(listOf(exercise)))
        model.loadSession(null)
        advanceUntilIdle()
        val baseline = model.state.value.session
        model.addExercise(exercise)
        model.addExercise(exercise)
        val ids = model.state.value.session!!.exercises.map { it.sessionExerciseId }
        assertEquals(2, ids.toSet().size)
        assertTrue(ids.all { it < 0 })
        model.reorderExercises(ids.reversed())
        assertEquals(ids.reversed(), model.state.value.session!!.exercises.map { it.sessionExerciseId })
        model.updatePhotos(listOf("check_in_photos/unsaved.jpg"))
        model.discardChanges()
        assertEquals(baseline, model.state.value.session)
        assertTrue(!model.state.value.isDirty)
        assertNull(repo.createdSession)
        model.onDispose()
    }

    @Test
    fun `invalid unchanged duration is dirty and follows its occurrence across reorder and removal`() = runTest {
        val timed = Exercise("timed", "Timed", trackingType = ExerciseTrackingType.DURATION)
        val weighted = Exercise("weighted", "Weighted")
        val original = historicSession(timed).copy(exercises = listOf(
            ExerciseInSession(sessionExerciseId = 101, exercise = timed, order = 0, targetSets = 1,
                sets = listOf(RecordedSet(id = 1, reps = 1, weightKg = null, duration = 30.seconds))),
            ExerciseInSession(sessionExerciseId = 102, exercise = weighted, order = 1),
        ))
        val repo = FakeHistoricSessionRepository(original)
        val model = historicScreenModel(repo, FakeHistoricExerciseRepository(listOf(timed, weighted)))
        model.loadSession(original.sessionId)
        advanceUntilIdle()
        model.updateSets(0, listOf(app.kinetic.workout.ui.components.SetInputState(
            setOrder = 1, durationSeconds = "", completed = true,
        )))
        assertEquals(original, model.state.value.session)
        assertTrue(model.state.value.isDirty)
        model.reorderExercises(listOf(102, 101))
        assertEquals(1, model.state.value.setsErrorExerciseOrder)
        model.deleteExercise(1)
        assertNull(model.state.value.setsError)
        model.saveChanges()
        advanceUntilIdle()
        assertTrue(model.state.value.isSaved)
        model.onDispose()
    }

    @Test
    fun `empty new workout save gives actionable recovery and preserves draft`() = runTest {
        val exercise = Exercise("existing", "Existing")
        val repo = FakeHistoricSessionRepository(historicSession(exercise)).apply {
            draftResult = AppResult.Error(DomainError.SessionError.NoSetsLogged)
        }
        val model = historicScreenModel(repo, FakeHistoricExerciseRepository(listOf(exercise)))
        model.loadSession(null)
        advanceUntilIdle()
        model.updateSessionName("New draft")
        val draft = model.state.value.session
        model.saveChanges()
        advanceUntilIdle()
        assertEquals("Log at least one set before saving.", model.state.value.error)
        assertEquals(draft, model.state.value.session)
        assertTrue(model.state.value.isDirty)
        assertTrue(!model.state.value.isSaving && !model.state.value.isSaved)
        model.onDispose()
    }

    @Test
    fun `rejected set values name the field to fix instead of a generic failure`() = runTest {
        val exercise = Exercise("existing", "Existing")
        val repo = FakeHistoricSessionRepository(historicSession(exercise)).apply {
            draftResult = AppResult.Error(DomainError.SessionError.InvalidWeight)
        }
        val model = historicScreenModel(repo, FakeHistoricExerciseRepository(listOf(exercise)))
        model.loadSession("historic-session")
        advanceUntilIdle()
        model.updateSessionName("Draft")
        model.saveChanges()
        advanceUntilIdle()

        assertEquals("Enter valid weights for each set.", model.state.value.error)
        assertTrue(model.state.value.isDirty && !model.state.value.isSaved)
        model.onDispose()
    }

    @Test
    fun `fixing one of multiple invalid timed occurrences keeps remaining errors blocking save and back`() = runTest {
        val exercise = Exercise("timed", "Timed", trackingType = ExerciseTrackingType.DURATION)
        val original = historicSession(exercise).copy(exercises = listOf(
            ExerciseInSession(sessionExerciseId = 101, exercise = exercise, order = 0, targetSets = 1,
                sets = listOf(RecordedSet(id = 1, reps = 1, weightKg = null, duration = 30.seconds))),
            ExerciseInSession(sessionExerciseId = 102, exercise = exercise, order = 1, targetSets = 1,
                sets = listOf(RecordedSet(id = 1, reps = 1, weightKg = null, duration = 30.seconds))),
        ))
        val repo = FakeHistoricSessionRepository(original)
        val model = historicScreenModel(repo, FakeHistoricExerciseRepository(listOf(exercise)))
        model.loadSession(original.sessionId)
        advanceUntilIdle()
        val invalid = listOf(app.kinetic.workout.ui.components.SetInputState(
            setOrder = 1, durationSeconds = "", completed = true,
        ))
        model.updateSets(0, invalid)
        model.updateSets(1, invalid)
        model.updateSets(1, listOf(invalid.single().copy(durationSeconds = "30")))
        assertEquals(0, model.state.value.setsErrorExerciseOrder)
        assertTrue(model.state.value.isDirty)
        model.saveChanges()
        advanceUntilIdle()
        assertNull(repo.savedSession)
        model.reorderExercises(listOf(102, 101))
        assertEquals(1, model.state.value.setsErrorExerciseOrder)
        model.deleteExercise(0)
        assertEquals(1, model.state.value.setsErrorExerciseOrder)
        model.swapExercise(1, exercise.id)
        assertNull(model.state.value.setsError)
        model.discardChanges()
        assertEquals(original, model.state.value.session)
        assertTrue(!model.state.value.isDirty)
        model.onDispose()
    }

    @Test
    fun `new workout can save its template and discard without ever creating the workout`() = runTest {
        val existing = Exercise("existing", "Existing")
        val created = Exercise("created", "Created")
        val sessions = FakeHistoricSessionRepository(historicSession(existing))
        val templates = FakeHistoricTemplateRepository()
        val model = historicScreenModel(sessions, FakeHistoricExerciseRepository(listOf(existing)), templates)
        model.loadSession(null)
        advanceUntilIdle()
        val original = model.state.value.session
        model.createExercise(created)
        model.saveAsTemplate("Independent template")
        advanceUntilIdle()
        assertTrue(model.state.value.isNew && model.state.value.isDirty && !model.state.value.isSaved)
        assertNull(sessions.createdSession)
        model.discardChanges()
        assertEquals(original, model.state.value.session)
        assertEquals(mapOf(created.id to created), templates.savedExercises)
        assertEquals(1, templates.createdTemplates.size)
        assertTrue(model.state.value.availableExercises.any { it == created })
        assertNull(sessions.createdSession)
        model.onDispose()
    }

    @Test
    fun `catalog edits in a new workout retain the displayed baseline after external updates`() = runTest {
        val original = Exercise("existing", "Original")
        val sessions = FakeHistoricSessionRepository(historicSession(original))
        val exercises = FakeHistoricExerciseRepository(listOf(original))
        val model = historicScreenModel(sessions, exercises)
        model.loadSession(null)
        advanceUntilIdle()
        model.addExercise(original)
        exercises.updateExercise(original.copy(name = "Concurrent edit"))
        advanceUntilIdle()

        val draft = original.copy(weightUnitOverride = WeightUnit.LBS)
        model.updateExercise(draft)
        model.saveChanges()
        advanceUntilIdle()

        assertEquals(mapOf(original.id to original), sessions.lastCatalogOriginals)
        assertEquals(mapOf(original.id to draft), sessions.lastCatalogEdits)
        model.onDispose()
    }

    private fun historicScreenModel(
        sessionRepository: FakeHistoricSessionRepository,
        exerciseRepository: FakeHistoricExerciseRepository,
        templateRepository: WorkoutTemplateRepository = FakeHistoricTemplateRepository(),
        user: User? = null,
    ) = HistoricWorkoutEditorScreenModel(
        sessionUseCases = sessionUseCases(sessionRepository),
        sessionRepository = sessionRepository,
        exerciseRepository = exerciseRepository,
        userUseCases = userUseCases(user),
        templateUseCases = templateUseCases(templateRepository),
        computationDispatcher = testDispatcher,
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

    private fun userUseCases(user: User? = null): UserUseCases {
        val repository = object : UserRepository {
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

    private fun templateUseCases(repository: WorkoutTemplateRepository): TemplateUseCases {
        return TemplateUseCases(
            getAll = GetAllTemplatesUseCase(repository),
            getById = GetTemplateByIdUseCase(repository),
            create = CreateTemplateUseCase(repository),
            update = UpdateTemplateUseCase(repository),
            delete = DeleteTemplateUseCase(repository),
        )
    }
}

private class FakeHistoricTemplateRepository(
    var createResult: AppResult<Unit> = AppResult.Success(Unit),
) : WorkoutTemplateRepository {
    val createdTemplates = mutableListOf<WorkoutTemplate>()
    val savedExercises = mutableMapOf<String, Exercise>()

    override suspend fun createTemplateWithNewExercises(template: WorkoutTemplate, newExercises: Map<String, Exercise>): AppResult<Unit> {
        if (createResult is AppResult.Error) return createResult
        if (newExercises.keys.any { it in savedExercises }) return AppResult.Error(DomainError.TemplateError.ExerciseConflict)
        savedExercises.putAll(newExercises)
        return createTemplate(template)
    }

    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = flowOf(createdTemplates)
    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> =
        createdTemplates.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.TemplateError.NotFound)
    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> {
        return when (createResult) {
            is AppResult.Success -> {
                createdTemplates += template
                AppResult.Success(Unit)
            }
            is AppResult.Error -> createResult
        }
    }
    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun deleteTemplate(id: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakeHistoricExerciseRepository(
    initialExercises: List<Exercise>,
) : ExerciseRepository {
    private val exercises = MutableStateFlow(initialExercises)
    val createdExercises = mutableListOf<Exercise>()
    val updatedExercises = mutableListOf<Exercise>()

    override fun getAllExercises(): Flow<List<Exercise>> = exercises

    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        exercises.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.ExerciseError.NotFound)

    override suspend fun searchExercises(query: String): List<Exercise> = emptyList()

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

private class FakeHistoricSessionRepository(
    initialSession: WorkoutSession,
    private val history: List<WorkoutSession> = listOf(initialSession),
) : WorkoutSessionRepository {
    private var session = initialSession
    var historyGate: CompletableDeferred<Unit>? = null
    var savedSession: WorkoutSession? = null
    var createdSession: WorkoutSession? = null
    var startSessionCalls: Int = 0
    var latestBodyweight: AppResult<Double> = AppResult.Success(0.0)
    override suspend fun getLatestBodyweightKg(): AppResult<Double> = latestBodyweight

    override suspend fun getActiveSession(): WorkoutSession? = null

    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> =
        if (sessionId == session.sessionId) AppResult.Success(session)
        else AppResult.Error(DomainError.SessionError.NotFound)

    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)

    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = flowOf(history).onStart { historyGate?.await() }

    override suspend fun startSession(
        templateId: String?,
        name: String,
        description: String?,
        startedAt: Instant?,
        planId: String?,
    ): AppResult<WorkoutSession> {
        startSessionCalls++
        return AppResult.Success(session)
    }

    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet): AppResult<WorkoutSession> =
        AppResult.Success(session)

    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int): AppResult<WorkoutSession> =
        AppResult.Success(session)

    override suspend fun completeSession(sessionId: String, endedAt: Instant?): AppResult<WorkoutSession> =
        AppResult.Success(session.copy(status = SessionStatus.COMPLETED))

    var lastCatalogOriginals: Map<String, Exercise?> = emptyMap()
    var lastCatalogEdits: Map<String, Exercise> = emptyMap()
    var draftResult: AppResult<WorkoutSession>? = null
    override suspend fun saveHistoricDraft(
        session: WorkoutSession,
        originalExercises: Map<String, Exercise?>,
        editedExercises: Map<String, Exercise>,
        isNew: Boolean,
    ): AppResult<WorkoutSession> {
        lastCatalogOriginals = originalExercises
        lastCatalogEdits = editedExercises
        draftResult?.let { return it }
        if (isNew) createdSession = session else savedSession = session
        this.session = session
        return AppResult.Success(session)
    }

    override suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession> {
        this.session = session
        savedSession = session
        return AppResult.Success(session)
    }

    override suspend fun createHistoricSession(session: WorkoutSession): AppResult<WorkoutSession> {
        createdSession = session
        return AppResult.Success(session)
    }

    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> =
        AppResult.Success(SessionImportResult(sessions.size, 0))

    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<app.kinetic.workout.domain.model.WorkoutTemplate>,
    ): AppResult<SessionImportResult> = importCompletedSessions(sessions)

    override suspend fun deleteSession(sessionId: String): AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()

    override suspend fun addExerciseToSession(
        sessionId: String,
        exerciseId: String,
        order: Int,
    ): AppResult<WorkoutSession> = AppResult.Success(session)

    override suspend fun swapExerciseInSession(
        sessionId: String,
        oldExerciseOrder: Int,
        newExerciseId: String,
    ): AppResult<WorkoutSession> = AppResult.Success(session)

    var lastReorderedIds: List<Long>? = null

    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>): AppResult<Unit> {
        lastReorderedIds = sessionExerciseIds
        return AppResult.Success(Unit)
    }

    override suspend fun updateExerciseNotes(
        sessionId: String,
        exerciseOrder: Int,
        notes: String?,
    ): AppResult<WorkoutSession> = AppResult.Success(session)

    override suspend fun getLastExerciseNotes(exerciseId: String): String? = null
}

private fun historicSession(exercise: Exercise): WorkoutSession = WorkoutSession(
    sessionId = "historic-session",
    name = "Historic Workout",
    exercises = listOf(
        ExerciseInSession(
            sessionExerciseId = 1,
            exercise = exercise,
            order = 1,
            sets = listOf(RecordedSet(reps = 8, weightKg = 50.0, setType = SetType.Normal)),
        ),
    ),
    startedAt = Instant.fromEpochMilliseconds(0),
    endedAt = Instant.fromEpochMilliseconds(3_600_000),
    status = SessionStatus.COMPLETED,
)
