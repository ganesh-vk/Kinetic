package app.kinetic.workout.presentation.workout

import app.kinetic.workout.application.WorkoutCompletionWorkflow
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.application.PlannedWorkout
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.data.planshare.KineticTemplateShareCodec
import app.kinetic.workout.data.planshare.TemplateShareDecodeResult
import app.kinetic.workout.data.planshare.toDomain
import app.kinetic.workout.domain.repository.TemplateImportPreview
import app.kinetic.workout.domain.repository.TemplateTransferRepository
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.plan.CreatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.DeletePlanUseCase
import app.kinetic.workout.domain.usecase.plan.GetAllPlansUseCase
import app.kinetic.workout.domain.usecase.plan.GetPlanByIdUseCase
import app.kinetic.workout.domain.usecase.plan.UpdatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.ExportPlanUseCase
import app.kinetic.workout.domain.usecase.plan.ImportPlanUseCase
import app.kinetic.workout.domain.usecase.plan.PlanTransferUseCases
import app.kinetic.workout.domain.usecase.plan.PreviewPlanImportUseCase
import app.kinetic.workout.domain.model.planshare.KineticPlanShare
import app.kinetic.workout.domain.model.planshare.PlanImportPreview
import app.kinetic.workout.domain.model.planshare.PlanSharePlan
import app.kinetic.workout.domain.repository.PlanImportResult
import app.kinetic.workout.domain.repository.PlanTransferRepository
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
import app.kinetic.workout.timer.TimerServiceManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutScreenModelTest {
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
    fun `waits for preferences before selecting the next day`() = runTest {
        val readGate = CompletableDeferred<Unit>()
        val userRepository = FakeProgressionUserRepository(
            initialUser = testUser("plan-a", lastCompletedDayIndex = 1),
            observeUserGate = readGate,
        )
        val screenModel = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 3)),
            userRepository = userRepository,
        )

        advanceUntilIdle()

        assertTrue(screenModel.uiState.value.isLoading)
        assertNull(screenModel.uiState.value.nextWorkoutDay)

        readGate.complete(Unit)
        advanceUntilIdle()

        assertFalse(screenModel.uiState.value.isLoading)
        assertEquals("plan-a-day-3", screenModel.uiState.value.nextWorkoutDay?.template?.id)
    }

    @Test
    fun `plans and suggestions share one template observation`() = runTest {
        val templateRepository = FakeProgressionTemplateRepository()
        val userRepository = FakeProgressionUserRepository(testUser("plan-a"))
        val screenModel = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 2)),
            userRepository = userRepository,
            templateRepository = templateRepository,
        )

        advanceUntilIdle()

        assertEquals(1, templateRepository.observationCount)
        assertEquals(0, userRepository.getUserCalls)
        assertFalse(screenModel.uiState.value.isLoading)
        screenModel.onDispose()
    }

    @Test
    fun `template reorder persists and restores user order`() = runTest {
        val user = FakeProgressionUserRepository(testUser(null))
        val templates = FakeProgressionTemplateRepository(initialTemplates = listOf(
            WorkoutTemplate("a", "Alpha"), WorkoutTemplate("b", "Beta"),
        ))
        val model = createWorkoutScreenModel(userRepository = user, templateRepository = templates)
        advanceUntilIdle()
        model.moveTemplate("b", -1)
        advanceUntilIdle()
        assertEquals(listOf("b", "a"), model.uiState.value.templates.map { it.id })
        assertEquals(listOf("b", "a"), user.currentUser?.preferences?.workout?.templateOrder)
        model.onDispose()

        val restored = createWorkoutScreenModel(userRepository = user, templateRepository = templates)
        advanceUntilIdle()
        assertEquals(listOf("b", "a"), restored.uiState.value.templates.map { it.id })
        restored.onDispose()
    }

    @Test
    fun `failed template reorder restores visible order`() = runTest {
        val user = FakeProgressionUserRepository(testUser(null))
        val templates = FakeProgressionTemplateRepository(initialTemplates = listOf(
            WorkoutTemplate("a", "Alpha"), WorkoutTemplate("b", "Beta"),
        ))
        val model = createWorkoutScreenModel(userRepository = user, templateRepository = templates)
        advanceUntilIdle()
        user.preferenceUpdateResult = AppResult.Error(DomainError.StorageError)

        model.moveTemplate("b", -1)
        advanceUntilIdle()

        assertEquals(listOf("a", "b"), model.uiState.value.templates.map { it.id })
        assertEquals(emptyList(), user.currentUser?.preferences?.workout?.templateOrder)
        assertEquals("Could not reorder templates. Please try again.", model.uiState.value.message)
        model.onDispose()
    }

    @Test
    fun `template import previews collision and creates distinct template and custom exercise`() = runTest {
        val source = WorkoutTemplate("existing", "Day", exercises = listOf(
            ExerciseInTemplate(Exercise("custom", "Custom lift"), order = 0, targetSets = 1, targetReps = 5),
        ))
        val templates = FakeProgressionTemplateRepository(initialTemplates = listOf(source))
        val transfer = FakeTemplateTransferRepository(templates)
        val model = createWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            templateRepository = templates, transferRepository = transfer,
        )
        advanceUntilIdle()
        model.previewImportedTemplate(KineticTemplateShareCodec.encode(source))
        advanceUntilIdle()
        assertEquals("Day (Imported)", model.uiState.value.templateImportPreview?.importedName)
        assertEquals(0, templates.createdTemplates.size)
        model.importPreviewedTemplate()
        advanceUntilIdle()
        val imported = templates.createdTemplates.single()
        assertEquals("Day (Imported)", imported.name)
        assertTrue(imported.id != source.id)
        assertTrue(imported.exercises.single().exercise.id != source.exercises.single().exercise.id)
        assertEquals(5, imported.exercises.single().setTargets.single().targetReps)
        assertNull(model.uiState.value.templateImportPreview)
        model.onDispose()
    }

    @Test
    fun `name collision on confirmation keeps preview and explains retry`() = runTest {
        val source = WorkoutTemplate("source", "Day")
        val templates = FakeProgressionTemplateRepository()
        val transfer = object : TemplateTransferRepository by FakeTemplateTransferRepository(templates) {
            override suspend fun import(preview: TemplateImportPreview): AppResult<String> =
                AppResult.Error(DomainError.TemplateError.AlreadyExists)
        }
        val model = createWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            templateRepository = templates, transferRepository = transfer,
        )
        advanceUntilIdle()
        model.previewImportedTemplate(KineticTemplateShareCodec.encode(source))
        advanceUntilIdle()
        model.importPreviewedTemplate()
        advanceUntilIdle()

        assertEquals("Day (Imported)", model.uiState.value.templateImportPreview?.importedName)
        assertEquals("Name now in use. Cancel and import again.", model.uiState.value.message)
        model.cancelTemplateImport()
        assertNull(model.uiState.value.message)
        model.onDispose()
    }

    @Test
    fun `missing user still loads the available plans`() = runTest {
        val screenModel = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 2)),
            userRepository = FakeProgressionUserRepository(null),
        )

        advanceUntilIdle()

        assertFalse(screenModel.uiState.value.isLoading)
        assertEquals("plan-a", screenModel.uiState.value.activePlan?.id)
        screenModel.onDispose()
    }

    @Test
    fun `plan progress counts completed sessions from attached routines`() = runTest {
        val created = Instant.parse("2026-01-01T00:00:00Z")
        val plan = plan("plan-a", 2).copy(
            createdAt = created,
            updatedAt = created,
            durationWeeks = 2,
        )
        val completed = WorkoutSession(
            sessionId = "completed-1",
            templateId = "plan-a-day-1",
            planId = "plan-a",
            name = "Day 1",
            startedAt = Instant.parse("2026-01-02T00:00:00Z"),
            status = SessionStatus.COMPLETED,
        )
        val screenModel = createWorkoutScreenModel(
            plans = listOf(plan),
            userRepository = FakeProgressionUserRepository(testUser("plan-a")),
            sessionRepository = FakeProgressionSessionRepository(history = listOf(completed)),
        )

        advanceUntilIdle()

        assertEquals(1, screenModel.uiState.value.planProgress?.completedSessions)
        assertEquals(4L, screenModel.uiState.value.planProgress?.expectedSessions)
        assertEquals(25, screenModel.uiState.value.planProgress?.completionPercent)
        assertFalse(screenModel.uiState.value.planProgress?.isComplete == true)
    }

    @Test
    fun `switching plans ignores another plan's progression and wraparound is stable`() = runTest {
        val planA = plan("plan-a", 3)
        val planB = plan("plan-b", 2)
        val userRepository = FakeProgressionUserRepository(testUser("plan-a", lastCompletedDayIndex = 1))
        val screenModel = createWorkoutScreenModel(
            plans = listOf(planA, planB),
            userRepository = userRepository,
        )
        advanceUntilIdle()

        assertEquals("plan-a-day-3", screenModel.uiState.value.nextWorkoutDay?.template?.id)

        screenModel.selectPlan("plan-b")
        advanceUntilIdle()
        assertEquals("plan-b-day-1", screenModel.uiState.value.nextWorkoutDay?.template?.id)

        val recreatedModel = createWorkoutScreenModel(
            plans = listOf(planA, planB),
            userRepository = userRepository,
        )
        advanceUntilIdle()
        assertEquals("plan-b", recreatedModel.uiState.value.activePlan?.id)

        screenModel.selectPlan("plan-a")
        assertEquals("plan-a-day-3", screenModel.uiState.value.nextWorkoutDay?.template?.id)
        assertEquals("plan-a-day-1", screenModel.getNextWorkoutDay(planA, 2)?.template?.id)
    }

    @Test
    fun `editing an attached template refreshes the visible plan`() = runTest {
        val initialTemplate = WorkoutTemplate(id = "template-1", name = "Before")
        val updatedTemplate = initialTemplate.copy(name = "After")
        val templates = MutableStateFlow(listOf(initialTemplate))
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Plan",
            days = listOf(WorkoutPlanDay(dayNumber = 1, template = initialTemplate)),
        )
        val screenModel = createWorkoutScreenModel(
            plans = listOf(plan),
            userRepository = FakeProgressionUserRepository(testUser(null)),
            templateRepository = FakeProgressionTemplateRepository(templates),
        )
        advanceUntilIdle()

        assertEquals("Before", screenModel.uiState.value.activePlan?.days?.single()?.template?.name)

        templates.value = listOf(updatedTemplate)
        advanceUntilIdle()

        assertEquals("After", screenModel.uiState.value.activePlan?.days?.single()?.template?.name)
    }

    @Test
    fun `removing a plan day persists and renumbers the remaining days`() = runTest {
        val originalPlan = plan("plan-a", 3)
        val repository = FakeProgressionPlanRepository(listOf(originalPlan))
        val screenModel = createWorkoutScreenModel(
            plans = emptyList(),
            userRepository = FakeProgressionUserRepository(testUser("plan-a")),
            planRepository = repository,
            templateRepository = FakeProgressionTemplateRepository(
                flowOf(originalPlan.days.mapNotNull { it.template }),
            ),
        )
        advanceUntilIdle()

        screenModel.removeDayFromPlan(originalPlan.id, originalPlan.days[1])
        advanceUntilIdle()

        val updatedPlan = repository.updates.single()
        assertEquals(originalPlan.version + 1, updatedPlan.version)
        assertEquals(listOf(1, 2), updatedPlan.days.map { it.dayNumber })
        assertEquals(listOf("plan-a-day-1", "plan-a-day-3"), updatedPlan.days.map { it.template?.id })
        assertEquals(updatedPlan.days, screenModel.uiState.value.activePlan?.days)
    }

    @Test
    fun `failed plan day removal keeps the day and reports a retryable error`() = runTest {
        val originalPlan = plan("plan-a", 2)
        val repository = FakeProgressionPlanRepository(
            initialPlans = listOf(originalPlan),
            updateResult = AppResult.Error(DomainError.PlanError.NotFound),
        )
        val screenModel = createWorkoutScreenModel(
            plans = emptyList(),
            userRepository = FakeProgressionUserRepository(testUser("plan-a")),
            planRepository = repository,
            templateRepository = FakeProgressionTemplateRepository(
                flowOf(originalPlan.days.mapNotNull { it.template }),
            ),
        )
        advanceUntilIdle()

        screenModel.removeDayFromPlan(originalPlan.id, originalPlan.days[0])
        advanceUntilIdle()

        assertEquals(originalPlan.days, screenModel.uiState.value.activePlan?.days)
        assertEquals("Could not remove workout. Please try again.", screenModel.uiState.value.message)
    }

    @Test
    fun `removing an earlier plan day shifts persisted and in-memory progress`() = runTest {
        val originalPlan = plan("plan-a", 3)
        val user = testUser("plan-a", lastCompletedDayIndex = 2).let { base ->
            base.copy(
                preferences = base.preferences.copy(
                    workout = base.preferences.workout.copy(
                        pendingSessionId = "session-1",
                        pendingPlanDayIndex = 2,
                        pendingPlanId = "plan-a",
                        planDayWeekdays = mapOf("plan-a" to listOf(1, 3, 5)),
                        upNextPlanDayIndices = mapOf("plan-a" to 2),
                        upNextDates = mapOf("plan-a" to "2026-08-21"),
                    ),
                ),
            )
        }
        val userRepository = FakeProgressionUserRepository(user)
        val coordinator = WorkoutProgressionCoordinator().also {
            it.register("session-1", PlannedWorkout("plan-a", 2))
        }
        val screenModel = createWorkoutScreenModel(
            plans = emptyList(),
            userRepository = userRepository,
            planRepository = FakeProgressionPlanRepository(listOf(originalPlan)),
            templateRepository = FakeProgressionTemplateRepository(
                flowOf(originalPlan.days.mapNotNull { it.template }),
            ),
            progressionCoordinator = coordinator,
        )
        advanceUntilIdle()

        screenModel.removeDayFromPlan(originalPlan.id, originalPlan.days[1])
        advanceUntilIdle()

        val workout = userRepository.currentUser?.preferences?.workout
        assertEquals(1, workout?.lastCompletedPlanDayIndex)
        assertEquals(1, workout?.pendingPlanDayIndex)
        assertEquals(1, coordinator.peek("session-1")?.dayIndex)
        assertEquals(listOf(1, 5), workout?.planDayWeekdays?.get("plan-a"))
        assertEquals(1, workout?.upNextPlanDayIndices?.get("plan-a"))
        assertEquals("2026-08-21", workout?.upNextDates?.get("plan-a"))
    }

    @Test
    fun `removing the pending plan day clears only that progression`() = runTest {
        val originalPlan = plan("plan-a", 2)
        val user = testUser("plan-a", lastCompletedDayIndex = 0).let { base ->
            base.copy(
                preferences = base.preferences.copy(
                    workout = base.preferences.workout.copy(
                        pendingSessionId = "session-1",
                        pendingPlanDayIndex = 1,
                        pendingPlanId = "plan-a",
                    ),
                ),
            )
        }
        val userRepository = FakeProgressionUserRepository(user)
        val coordinator = WorkoutProgressionCoordinator().also {
            it.register("session-1", PlannedWorkout("plan-a", 1))
            it.register("other-session", PlannedWorkout("plan-b", 0))
        }
        val screenModel = createWorkoutScreenModel(
            plans = emptyList(),
            userRepository = userRepository,
            planRepository = FakeProgressionPlanRepository(listOf(originalPlan)),
            templateRepository = FakeProgressionTemplateRepository(
                flowOf(originalPlan.days.mapNotNull { it.template }),
            ),
            progressionCoordinator = coordinator,
        )
        advanceUntilIdle()

        screenModel.removeDayFromPlan(originalPlan.id, originalPlan.days[1])
        advanceUntilIdle()

        val workout = userRepository.currentUser?.preferences?.workout
        assertEquals(null, workout?.pendingSessionId)
        assertEquals(null, workout?.pendingPlanDayIndex)
        assertEquals(null, workout?.pendingPlanId)
        assertEquals(null, coordinator.peek("session-1"))
        assertEquals("plan-b", coordinator.peek("other-session")?.planId)
    }

    @Test
    fun `empty completion shows an actionable error and keeps the workout`() = runTest {
        val sessionRepository = FakeProgressionSessionRepository(
            completionResult = AppResult.Error(DomainError.SessionError.NoSetsLogged),
        )
        sessionRepository.startSession(templateId = null, name = "Day 1", description = null, startedAt = null)
        val activeModel = createActiveWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            sessionRepository = sessionRepository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        val originalSession = assertNotNull(activeModel.uiState.value.session)
        activeModel.completeSession()
        advanceUntilIdle()

        assertEquals(originalSession, activeModel.uiState.value.session)
        assertEquals("Log at least one set before finishing.", activeModel.uiState.value.message)
        assertFalse(activeModel.uiState.value.isBusy)
        assertEquals(1, sessionRepository.completionCalls)
    }

    @Test
    fun `completion submits only once while busy`() = runTest {
        val completionGate = CompletableDeferred<Unit>()
        val sessionRepository = FakeProgressionSessionRepository(completionGate = completionGate)
        sessionRepository.startSession(templateId = null, name = "Day 1", description = null, startedAt = null)
        val activeModel = createActiveWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            sessionRepository = sessionRepository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        activeModel.completeSession()
        assertTrue(activeModel.uiState.value.isBusy)
        activeModel.completeSession()
        advanceUntilIdle()

        assertEquals(1, sessionRepository.completionCalls)

        completionGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, sessionRepository.completionCalls)
    }

    @Test
    fun `active move down keeps duplicate row ids and persists reorder`() = runTest {
        val duplicateExercise = Exercise(id = "exercise-a", name = "A")
        val session = testSession().copy(
            exercises = listOf(
                ExerciseInSession(sessionExerciseId = 11, exercise = duplicateExercise, order = 0),
                ExerciseInSession(sessionExerciseId = 22, exercise = Exercise(id = "exercise-b", name = "B"), order = 1),
                ExerciseInSession(sessionExerciseId = 33, exercise = duplicateExercise, order = 2),
            ),
        )
        val sessionRepository = FakeProgressionSessionRepository(session = session)
        sessionRepository.startSession(templateId = null, name = session.name)
        val activeModel = createActiveWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            sessionRepository = sessionRepository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        activeModel.moveExerciseDown(exerciseOrder = 0)
        advanceUntilIdle()

        assertEquals(listOf(22L, 11L, 33L), activeModel.uiState.value.session?.exercises?.map { it.sessionExerciseId })
        assertEquals(listOf(22L, 11L, 33L), sessionRepository.reorderCalls.single())
        assertFalse(activeModel.uiState.value.isBusy)
    }

    @Test
    fun `active movement ignores boundaries including a single exercise`() = runTest {
        val exercises = listOf(
            ExerciseInSession(sessionExerciseId = 11, exercise = Exercise(id = "exercise-a", name = "A"), order = 0),
            ExerciseInSession(sessionExerciseId = 22, exercise = Exercise(id = "exercise-b", name = "B"), order = 1),
        )
        val repository = FakeProgressionSessionRepository(session = testSession().copy(exercises = exercises))
        repository.startSession(templateId = null, name = "Day 1")
        val model = createActiveWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            sessionRepository = repository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        model.moveExerciseUp(exerciseOrder = 0)
        model.moveExerciseDown(exerciseOrder = 1)
        advanceUntilIdle()

        assertEquals(emptyList(), repository.reorderCalls)

        val singleRepository = FakeProgressionSessionRepository(
            session = testSession().copy(exercises = listOf(exercises.first())),
        )
        singleRepository.startSession(templateId = null, name = "Day 1")
        val singleModel = createActiveWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            sessionRepository = singleRepository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        singleModel.moveExerciseUp(exerciseOrder = 0)
        singleModel.moveExerciseDown(exerciseOrder = 0)
        advanceUntilIdle()

        assertEquals(emptyList(), singleRepository.reorderCalls)
    }

    @Test
    fun `active movement suppresses concurrent requests while persistence is busy`() = runTest {
        val reorderGate = CompletableDeferred<Unit>()
        val session = testSession().copy(
            exercises = listOf(
                ExerciseInSession(sessionExerciseId = 11, exercise = Exercise(id = "exercise-a", name = "A"), order = 0),
                ExerciseInSession(sessionExerciseId = 22, exercise = Exercise(id = "exercise-b", name = "B"), order = 1),
                ExerciseInSession(sessionExerciseId = 33, exercise = Exercise(id = "exercise-c", name = "C"), order = 2),
            ),
        )
        val repository = FakeProgressionSessionRepository(session = session, reorderGate = reorderGate)
        repository.startSession(templateId = null, name = session.name)
        val model = createActiveWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            sessionRepository = repository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        model.moveExerciseDown(exerciseOrder = 0)
        model.moveExerciseDown(exerciseOrder = 0)
        runCurrent()
        assertTrue(model.uiState.value.isBusy)
        assertEquals(1, repository.reorderCalls.size)

        model.moveExerciseUp(exerciseOrder = 1)
        runCurrent()
        assertEquals(1, repository.reorderCalls.size)

        reorderGate.complete(Unit)
        advanceUntilIdle()
        assertFalse(model.uiState.value.isBusy)
    }

    @Test
    fun `failed active movement restores order and reports failure`() = runTest {
        val session = testSession().copy(
            exercises = listOf(
                ExerciseInSession(sessionExerciseId = 11, exercise = Exercise(id = "exercise-a", name = "A"), order = 0),
                ExerciseInSession(sessionExerciseId = 22, exercise = Exercise(id = "exercise-b", name = "B"), order = 1),
            ),
        )
        val repository = FakeProgressionSessionRepository(
            session = session,
            reorderResult = AppResult.Error(DomainError.SessionError.VersionConflict),
        )
        repository.startSession(templateId = null, name = session.name)
        val model = createActiveWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            sessionRepository = repository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        model.moveExerciseDown(exerciseOrder = 0)
        advanceUntilIdle()

        assertEquals(session.exercises, model.uiState.value.session?.exercises)
        assertEquals(listOf(22L, 11L), repository.reorderCalls.single())
        assertFalse(model.uiState.value.isBusy)
        assertTrue(model.uiState.value.message != null)
    }

    @Test
    fun `completion failure keeps the workout and reports a retryable error`() = runTest {
        val sessionRepository = FakeProgressionSessionRepository(
            completionResult = AppResult.Error(DomainError.SessionError.VersionConflict),
        )
        sessionRepository.startSession(templateId = null, name = "Day 1", description = null, startedAt = null)
        val activeModel = createActiveWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(null)),
            sessionRepository = sessionRepository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        val originalSession = assertNotNull(activeModel.uiState.value.session)
        activeModel.completeSession()
        advanceUntilIdle()

        assertEquals(originalSession, activeModel.uiState.value.session)
        assertEquals("Could not finish workout. Please try again.", activeModel.uiState.value.message)
        assertFalse(activeModel.uiState.value.isBusy)
        assertEquals(1, sessionRepository.completionCalls)
    }

    @Test
    fun `completion workflow retains pending association on failure and retry records one event`() = runTest {
        val repository = FakeProgressionUserRepository(testUser("plan-a"))
        val coordinator = WorkoutProgressionCoordinator()
        val session = testSession().copy(status = SessionStatus.COMPLETED)
        coordinator.register(session.sessionId, PlannedWorkout("plan-a", 1))
        val workflow = WorkoutCompletionWorkflow(userUseCases(repository), coordinator, { TimeZone.UTC })
        repository.preferenceUpdateResult = AppResult.Error(DomainError.UserError.NotFound)

        assertTrue(workflow.record(session, 0) is AppResult.Error)
        assertEquals(1, coordinator.peek(session.sessionId)?.dayIndex)
        assertTrue(repository.currentUser!!.preferences.workout.planAdherenceEvents.isEmpty())

        repository.preferenceUpdateResult = null
        assertTrue(workflow.record(session, 0) is AppResult.Success)
        assertEquals(null, coordinator.peek(session.sessionId))
        val workout = repository.currentUser!!.preferences.workout
        assertEquals("plan-a", workout.lastCompletedPlanId)
        assertEquals(1, workout.lastCompletedPlanDayIndex)
        assertEquals(1, workout.planAdherenceEvents.size)
    }

    @Test
    fun `completion workflow recovers pending plan association after recreation`() = runTest {
        val session = testSession().copy(status = SessionStatus.COMPLETED)
        val user = testUser("plan-a").let { base ->
            base.copy(preferences = base.preferences.copy(workout = base.preferences.workout.copy(
                pendingSessionId = session.sessionId,
                pendingPlanId = "plan-a",
                pendingPlanDayIndex = 1,
            )))
        }
        val repository = FakeProgressionUserRepository(user)
        val workflow = WorkoutCompletionWorkflow(userUseCases(repository), WorkoutProgressionCoordinator(), { TimeZone.UTC })

        assertTrue(workflow.record(session, 0) is AppResult.Success)
        val workout = repository.currentUser!!.preferences.workout
        assertEquals("plan-a", workout.lastCompletedPlanId)
        assertEquals(1, workout.lastCompletedPlanDayIndex)
        assertEquals(null, workout.pendingSessionId)
        assertEquals(1, workout.planAdherenceEvents.size)
    }

    @Test
    fun `progression is written only after successful completion`() = runTest {
        val user = testUser(null).let { base ->
            base.copy(
                preferences = base.preferences.copy(
                    workout = base.preferences.workout.copy(
                        upNextPlanDayIndices = mapOf("plan-a" to 0),
                        upNextDates = mapOf("plan-a" to "2026-08-20"),
                    ),
                ),
            )
        }
        val userRepository = FakeProgressionUserRepository(user)
        val sessionRepository = FakeProgressionSessionRepository()
        val coordinator = WorkoutProgressionCoordinator()
        val workoutScreenModel = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 2)),
            userRepository = userRepository,
            sessionRepository = sessionRepository,
            progressionCoordinator = coordinator,
        )
        advanceUntilIdle()

        var started = false
        workoutScreenModel.startWorkout("plan-a-day-1", "Day 1", planDayIndex = 0) { started = true }
        advanceUntilIdle()

        assertTrue(started)
        assertEquals(1, userRepository.preferenceUpdateCalls)
        assertEquals(null, userRepository.currentUser?.preferences?.workout?.lastCompletedPlanId)
        assertEquals("plan-a", userRepository.currentUser?.preferences?.workout?.pendingPlanId)
        assertEquals(0, userRepository.currentUser?.preferences?.workout?.pendingPlanDayIndex)

        val activeModel = createActiveWorkoutScreenModel(userRepository, sessionRepository, coordinator)
        advanceUntilIdle()
        activeModel.completeSession()
        advanceUntilIdle()

        assertEquals(2, userRepository.preferenceUpdateCalls)
        assertEquals("plan-a", userRepository.currentUser?.preferences?.workout?.lastCompletedPlanId)
        assertEquals(0, userRepository.currentUser?.preferences?.workout?.lastCompletedPlanDayIndex)
        assertTrue(userRepository.currentUser?.preferences?.workout?.upNextPlanDayIndices.orEmpty().isEmpty())
        assertTrue(userRepository.currentUser?.preferences?.workout?.upNextDates.orEmpty().isEmpty())
        assertEquals("plan-a-day-2", workoutScreenModel.uiState.value.nextWorkoutDay?.template?.id)
    }

    @Test
    fun `planned workout started in a deload week begins with fewer working sets`() = runTest {
        val deloadPlan = plan("plan-a", 1).copy(
            createdAt = Instant.parse("2026-08-01T00:00:00Z"),
            blockStartedOn = LocalDate(2026, 8, 3),
            deloadWeeks = setOf(2),
        )
        val trainingWeek = WorkoutSession(
            sessionId = "week-1", templateId = "plan-a-day-1", planId = "plan-a", name = "Day 1",
            startedAt = Instant.parse("2026-08-05T12:00:00Z"), status = SessionStatus.COMPLETED,
        )
        val started = testSession().copy(
            exercises = listOf(
                ExerciseInSession(
                    exercise = Exercise("press", "Press"),
                    order = 0,
                    plannedSetTargets = (1..5).map { app.kinetic.workout.domain.model.TemplateSetTarget(it) },
                ),
            ),
        )
        val sessionRepository = FakeProgressionSessionRepository(session = started, history = listOf(trainingWeek))
        val model = createWorkoutScreenModel(
            plans = listOf(deloadPlan),
            userRepository = FakeProgressionUserRepository(testUser("plan-a")),
            sessionRepository = sessionRepository,
        )
        advanceUntilIdle()

        model.startWorkout("plan-a-day-1", "Day 1", planDayIndex = 0) {}
        advanceUntilIdle()

        val deload = sessionRepository.updatedSessions.single().exercises.single()
        assertEquals(listOf(1, 2, 3), deload.plannedSetTargets.map { it.order })
        assertEquals(3, deload.targetSets)
    }

    @Test
    fun `weekday configuration persists and recreates the same local occurrence`() = runTest {
        val userRepository = FakeProgressionUserRepository(testUser("plan-a"))
        val fixedNow = Instant.parse("2026-08-12T23:30:00Z")
        val model = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 3)),
            userRepository = userRepository,
            now = { fixedNow },
            timeZone = { TimeZone.of("Pacific/Kiritimati") },
        )
        advanceUntilIdle()

        model.setPlanDayWeekday("plan-a", dayIndex = 0, isoWeekday = 7)
        advanceUntilIdle()

        assertEquals(listOf(7, 3, 5), userRepository.currentUser?.preferences?.workout?.planDayWeekdays?.get("plan-a"))
        assertEquals(LocalDate(2026, 8, 16), model.uiState.value.upNextWorkout?.date)

        model.onDispose()
        val recreated = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 3)),
            userRepository = userRepository,
            now = { fixedNow },
            timeZone = { TimeZone.of("Pacific/Kiritimati") },
        )
        advanceUntilIdle()

        assertEquals(7, recreated.uiState.value.scheduledWeekdays.first())
        assertEquals(LocalDate(2026, 8, 16), recreated.uiState.value.upNextWorkout?.date)
    }

    @Test
    fun `skip advances only schedule cursor and reschedule changes only occurrence date`() = runTest {
        val userRepository = FakeProgressionUserRepository(testUser("plan-a"))
        val fixedNow = Instant.parse("2026-08-12T12:00:00Z")
        val model = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 3)),
            userRepository = userRepository,
            now = { fixedNow },
        )
        advanceUntilIdle()

        model.skipUpNext()
        advanceUntilIdle()

        val skipped = assertNotNull(userRepository.currentUser?.preferences?.workout)
        assertEquals("plan-a", skipped.lastCompletedPlanId)
        assertEquals(null, skipped.lastCompletedPlanDayIndex)
        assertEquals(1, skipped.upNextPlanDayIndices["plan-a"])
        assertEquals("2026-08-19", skipped.upNextDates["plan-a"])
        assertEquals("plan-a-day-2", model.uiState.value.nextWorkoutDay?.template?.id)

        model.rescheduleUpNext(assertNotNull(model.uiState.value.upNextWorkout), LocalDate(2026, 8, 22))
        advanceUntilIdle()

        val rescheduled = assertNotNull(userRepository.currentUser?.preferences?.workout)
        assertEquals(1, rescheduled.upNextPlanDayIndices["plan-a"])
        assertEquals("2026-08-22", rescheduled.upNextDates["plan-a"])
        assertEquals("plan-a", rescheduled.lastCompletedPlanId)
    }

    @Test
    fun `reschedule aborts when the dialog occurrence is no longer up next`() = runTest {
        val userRepository = FakeProgressionUserRepository(testUser("plan-a"))
        val fixedNow = Instant.parse("2026-08-12T12:00:00Z")
        val model = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 3)),
            userRepository = userRepository,
            now = { fixedNow },
        )
        advanceUntilIdle()
        val dialogOccurrence = assertNotNull(model.uiState.value.upNextWorkout)

        model.skipUpNext()
        advanceUntilIdle()
        val skipped = assertNotNull(userRepository.currentUser?.preferences?.workout)

        model.rescheduleUpNext(dialogOccurrence, LocalDate(2026, 8, 30))
        advanceUntilIdle()

        assertEquals("This workout is no longer up next.", model.uiState.value.message)
        assertEquals(skipped, userRepository.currentUser?.preferences?.workout)
    }

    @Test
    fun `past reschedule and preference failure do not mutate schedule`() = runTest {
        val userRepository = FakeProgressionUserRepository(testUser("plan-a"))
        val fixedNow = Instant.parse("2026-08-12T12:00:00Z")
        val model = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 2)),
            userRepository = userRepository,
            now = { fixedNow },
        )
        advanceUntilIdle()

        model.rescheduleUpNext(assertNotNull(model.uiState.value.upNextWorkout), LocalDate(2026, 8, 11))
        advanceUntilIdle()
        assertEquals("Choose today or a future date.", model.uiState.value.message)
        assertTrue(userRepository.currentUser?.preferences?.workout?.upNextDates.orEmpty().isEmpty())

        userRepository.preferenceUpdateResult = AppResult.Error(DomainError.UserError.NotFound)
        model.skipUpNext()
        advanceUntilIdle()

        assertEquals("Could not skip this workout. Please try again.", model.uiState.value.message)
        assertTrue(userRepository.currentUser?.preferences?.workout?.upNextPlanDayIndices.orEmpty().isEmpty())
        assertFalse(model.uiState.value.isScheduleBusy)
    }

    @Test
    fun `starting while another workout is active explains how to recover`() = runTest {
        val model = createWorkoutScreenModel(
            sessionRepository = FakeProgressionSessionRepository(
                startResult = AppResult.Error(DomainError.SessionError.AlreadyActive),
            ),
        )
        advanceUntilIdle()
        var started = false
        model.startWorkout(null, "Empty Workout") { started = true }
        advanceUntilIdle()
        assertFalse(started)
        assertEquals("Finish or discard the current workout first.", model.uiState.value.message)
    }

    @Test
    fun `failed starts, failed completion, and abandoned sessions do not advance progression`() = runTest {
        val userRepository = FakeProgressionUserRepository(testUser(null))
        val failedStartRepository = FakeProgressionSessionRepository(
            startResult = AppResult.Error(DomainError.SessionError.NotFound),
        )
        val failedStartModel = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 2)),
            userRepository = userRepository,
            sessionRepository = failedStartRepository,
        )
        advanceUntilIdle()
        failedStartModel.startWorkout("plan-a-day-1", "Day 1", planDayIndex = 0) {}
        advanceUntilIdle()
        assertEquals(0, userRepository.preferenceUpdateCalls)

        val sessionRepository = FakeProgressionSessionRepository(
            completionResult = AppResult.Error(DomainError.SessionError.VersionConflict),
        )
        val coordinator = WorkoutProgressionCoordinator()
        val workoutScreenModel = createWorkoutScreenModel(
            plans = listOf(plan("plan-a", 2)),
            userRepository = userRepository,
            sessionRepository = sessionRepository,
            progressionCoordinator = coordinator,
        )
        advanceUntilIdle()
        workoutScreenModel.startWorkout("plan-a-day-1", "Day 1", planDayIndex = 0) {}
        advanceUntilIdle()

        val activeModel = createActiveWorkoutScreenModel(userRepository, sessionRepository, coordinator)
        advanceUntilIdle()
        activeModel.completeSession()
        advanceUntilIdle()
        assertEquals(1, userRepository.preferenceUpdateCalls)
        assertEquals(null, userRepository.currentUser?.preferences?.workout?.lastCompletedPlanId)

        activeModel.discardSession()
        advanceUntilIdle()
        assertEquals(2, userRepository.preferenceUpdateCalls)
        assertEquals(null, userRepository.currentUser?.preferences?.workout?.pendingPlanId)
    }

    @Test
    fun `persisted pending progression survives a new active workout model`() = runTest {
        val userRepository = FakeProgressionUserRepository(
            testUser("plan-a").copy(
                preferences = KineticPreferences(
                    workout = WorkoutPreferences(
                        pendingSessionId = "session-1",
                        pendingPlanId = "plan-a",
                        pendingPlanDayIndex = 1,
                    ),
                ),
            ),
        )
        val sessionRepository = FakeProgressionSessionRepository()
        sessionRepository.startSession(templateId = "template", name = "Day 2")

        val activeModel = createActiveWorkoutScreenModel(
            userRepository = userRepository,
            sessionRepository = sessionRepository,
            progressionCoordinator = WorkoutProgressionCoordinator(),
        )
        advanceUntilIdle()

        activeModel.completeSession()
        advanceUntilIdle()

        assertEquals("plan-a", userRepository.currentUser?.preferences?.workout?.lastCompletedPlanId)
        assertEquals(1, userRepository.currentUser?.preferences?.workout?.lastCompletedPlanDayIndex)
        assertEquals(null, userRepository.currentUser?.preferences?.workout?.pendingPlanId)
        assertEquals(null, userRepository.currentUser?.preferences?.workout?.pendingPlanDayIndex)
        assertEquals(null, userRepository.currentUser?.preferences?.workout?.pendingSessionId)
    }

    @Test
    fun `duplicateTemplate generates copy name and persists duplicate`() = runTest {
        val template = WorkoutTemplate(id = "t1", name = "Upper Body")
        val templateRepository = FakeProgressionTemplateRepository(initialTemplates = listOf(template))
        val screenModel = createWorkoutScreenModel(
            templateRepository = templateRepository,
        )
        advanceUntilIdle()

        screenModel.duplicateTemplate(template)
        advanceUntilIdle()

        assertEquals("Duplicated as 'Upper Body (Copy)'", screenModel.uiState.value.message)
        val created = templateRepository.createdTemplates.single()
        assertEquals("Upper Body (Copy)", created.name)
        screenModel.onDispose()
    }

    @Test
    fun `duplicateTemplate increments copy suffix when copy name already exists`() = runTest {
        val template = WorkoutTemplate(id = "t1", name = "Upper Body")
        val existingCopy = WorkoutTemplate(id = "t2", name = "Upper Body (Copy)")
        val templateRepository = FakeProgressionTemplateRepository(
            initialTemplates = listOf(template, existingCopy),
        )
        val screenModel = createWorkoutScreenModel(
            templateRepository = templateRepository,
        )
        advanceUntilIdle()

        screenModel.duplicateTemplate(template)
        advanceUntilIdle()

        assertEquals("Duplicated as 'Upper Body (Copy 2)'", screenModel.uiState.value.message)
        val created = templateRepository.createdTemplates.single()
        assertEquals("Upper Body (Copy 2)", created.name)
        screenModel.onDispose()
    }

    @Test
    fun `deleteTemplate removes template and sets message`() = runTest {
        val template = WorkoutTemplate(id = "t1", name = "Upper Body")
        val templateRepository = FakeProgressionTemplateRepository(initialTemplates = listOf(template))
        val screenModel = createWorkoutScreenModel(
            templateRepository = templateRepository,
        )
        advanceUntilIdle()

        screenModel.deleteTemplate("t1")
        advanceUntilIdle()

        assertEquals("Template deleted", screenModel.uiState.value.message)
        assertEquals(listOf("t1"), templateRepository.deletedTemplateIds)

        screenModel.clearMessage()
        assertNull(screenModel.uiState.value.message)
        screenModel.onDispose()
    }

    @Test
    fun `routine export and import go through plan transfer`() = runTest {
        val transfer = FakeWorkoutPlanTransferRepository()
        val model = createWorkoutScreenModel(planTransferRepository = transfer)
        advanceUntilIdle()

        var exported: String? = null
        model.exportPlan("plan-a") { exported = it }
        advanceUntilIdle()
        assertEquals("plan-json", exported)
        assertEquals(listOf("plan-a"), transfer.exportedIds)

        model.previewImportedPlan("plan-json")
        advanceUntilIdle()
        assertEquals("Shared (Imported)", model.uiState.value.planImportPreview?.plannedPlanName)

        model.importPreviewedPlan(emptyMap())
        advanceUntilIdle()
        assertEquals(1, transfer.importCalls)
        assertNull(model.uiState.value.planImportPreview)
        assertEquals("Imported 'Shared (Imported)'", model.uiState.value.message)
        assertFalse(model.uiState.value.isPlanTransferBusy)
        model.onDispose()
    }

    @Test
    fun `invalid routine file shows an error and no preview`() = runTest {
        val model = createWorkoutScreenModel(planTransferRepository = FakeWorkoutPlanTransferRepository(validImport = false))
        advanceUntilIdle()

        model.previewImportedPlan("not json")
        advanceUntilIdle()

        assertNull(model.uiState.value.planImportPreview)
        assertEquals("Invalid or unsupported routine file.", model.uiState.value.message)
        model.onDispose()
    }

    @Test
    fun `removing and archiving days advance versions on every write`() = runTest {
        val original = plan("plan-a", 2).copy(version = 4)
        val repository = FakeProgressionPlanRepository(listOf(original))
        val model = createWorkoutScreenModel(
            userRepository = FakeProgressionUserRepository(testUser(original.id)),
            planRepository = repository,
        )
        advanceUntilIdle()

        val current = model.uiState.value.activePlan!!
        model.removeDayFromPlan(current.id, current.days.last())
        advanceUntilIdle()
        model.archiveCompletedPlan(original.id)
        advanceUntilIdle()
        model.archiveCompletedPlan(original.id)
        advanceUntilIdle()

        assertEquals(listOf(5L, 6L, 7L), repository.updates.map { it.version })
        assertEquals(1, repository.updates.last().days.size)
        assertTrue(repository.updates.last().isArchived)
        model.onDispose()
    }

    private fun createWorkoutScreenModel(
        plans: List<WorkoutPlan> = emptyList(),
        userRepository: FakeProgressionUserRepository = FakeProgressionUserRepository(null),
        sessionRepository: FakeProgressionSessionRepository = FakeProgressionSessionRepository(),
        progressionCoordinator: WorkoutProgressionCoordinator = WorkoutProgressionCoordinator(),
        templateRepository: WorkoutTemplateRepository? = null,
        transferRepository: TemplateTransferRepository? = null,
        planTransferRepository: PlanTransferRepository? = null,
        planRepository: WorkoutPlanRepository = FakeProgressionPlanRepository(plans),
        now: () -> Instant = { Instant.parse("2026-08-12T12:00:00Z") },
        timeZone: () -> TimeZone = { TimeZone.UTC },
    ): WorkoutScreenModel = WorkoutScreenModel(
        planUseCases = planUseCases(planRepository),
        sessionUseCases = sessionUseCases(sessionRepository),
        userUseCases = userUseCases(userRepository),
        templateUseCases = templateUseCases(
            templateRepository ?: FakeProgressionTemplateRepository(
                flowOf(plans.flatMap { plan -> plan.days.mapNotNull { it.template } }),
            ),
        ),
        writeCoordinator = UserDataWriteCoordinator(),
        progressionCoordinator = progressionCoordinator,
        now = now,
        timeZone = timeZone,
        templateTransferRepository = transferRepository,
        planTransferUseCases = planTransferRepository?.let {
            PlanTransferUseCases(ExportPlanUseCase(it), PreviewPlanImportUseCase(it), ImportPlanUseCase(it))
        },
    )

    private fun createActiveWorkoutScreenModel(
        userRepository: FakeProgressionUserRepository,
        sessionRepository: FakeProgressionSessionRepository,
        progressionCoordinator: WorkoutProgressionCoordinator,
    ): ActiveWorkoutScreenModel = ActiveWorkoutScreenModel(
        sessionRepository = sessionRepository,
        exerciseRepository = FakeProgressionExerciseRepository(),
        timerServiceManager = FakeProgressionTimerServiceManager(),
        userUseCases = userUseCases(userRepository),
        writeCoordinator = UserDataWriteCoordinator(),
        progressionCoordinator = progressionCoordinator,
        computationDispatcher = testDispatcher,
    )

    private fun planUseCases(repository: WorkoutPlanRepository) = PlanUseCases(
        getAll = GetAllPlansUseCase(repository),
        getById = GetPlanByIdUseCase(repository),
        create = CreatePlanUseCase(repository),
        update = UpdatePlanUseCase(repository),
        delete = DeletePlanUseCase(repository),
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

    private fun userUseCases(repository: UserRepository) = UserUseCases(
        getUser = GetUserUseCase(repository),
        observeUser = ObserveUserUseCase(repository),
        saveUser = SaveUserUseCase(repository),
        updatePreferences = UpdatePreferencesUseCase(repository),
    )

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

private fun plan(id: String, dayCount: Int): WorkoutPlan = WorkoutPlan(
    id = id,
    name = id,
    days = (1..dayCount).map { dayNumber ->
        WorkoutPlanDay(
            dayNumber = dayNumber,
            template = WorkoutTemplate(id = "$id-day-$dayNumber", name = "Day $dayNumber"),
        )
    },
)

private fun testUser(planId: String?, lastCompletedDayIndex: Int? = null): User = User(
    id = "user-1",
    username = null,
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
        workout = WorkoutPreferences(
            lastCompletedPlanId = planId,
            lastCompletedPlanDayIndex = lastCompletedDayIndex,
        ),
    ),
    createdAt = Instant.fromEpochMilliseconds(0),
    updatedAt = Instant.fromEpochMilliseconds(0),
    version = 1,
)

private class FakeProgressionUserRepository(
    initialUser: User?,
    private val observeUserGate: CompletableDeferred<Unit>? = null,
) : UserRepository {
    private val userFlow = MutableStateFlow<User?>(initialUser)
    var preferenceUpdateCalls: Int = 0
        private set
    var getUserCalls: Int = 0
        private set
    var preferenceUpdateResult: AppResult<User>? = null

    val currentUser: User?
        get() = userFlow.value

    override fun observeUser(): Flow<User?> = flow {
        observeUserGate?.await()
        emitAll(userFlow)
    }

    override suspend fun getUser(): AppResult<User> {
        getUserCalls++
        return userFlow.value?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.UserError.NotFound)
    }

    override suspend fun saveUser(user: User): AppResult<User> {
        userFlow.value = user
        return AppResult.Success(user)
    }

    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> {
        preferenceUpdateCalls++
        preferenceUpdateResult?.let { return it }
        val updated = (userFlow.value ?: error("user missing")).copy(preferences = preferences)
        userFlow.value = updated
        return AppResult.Success(updated)
    }
}

private class FakeProgressionPlanRepository(
    initialPlans: List<WorkoutPlan>,
    private val updateResult: AppResult<Unit> = AppResult.Success(Unit),
) : WorkoutPlanRepository {
    private val plans = MutableStateFlow(initialPlans)
    val updates = mutableListOf<WorkoutPlan>()

    override fun getAllPlans(): Flow<List<WorkoutPlan>> = plans

    override suspend fun getPlanById(id: String): AppResult<WorkoutPlan> =
        plans.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.PlanError.NotFound)

    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit> {
        updates += plan
        if (updateResult is AppResult.Success) {
            val stored = plans.value.first { it.id == plan.id }
            if (plan.version != stored.version + 1) return AppResult.Error(DomainError.PlanError.VersionConflict)
            plans.value = plans.value.map { if (it.id == plan.id) plan else it }
        }
        return updateResult
    }
    override suspend fun deletePlan(id: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakeProgressionSessionRepository(
    private val session: WorkoutSession = testSession(),
    var startResult: AppResult<WorkoutSession> = AppResult.Success(session),
    var completionResult: AppResult<WorkoutSession> = AppResult.Success(session.copy(status = SessionStatus.COMPLETED)),
    private val completionGate: CompletableDeferred<Unit>? = null,
    private val reorderGate: CompletableDeferred<Unit>? = null,
    private val reorderResult: AppResult<Unit> = AppResult.Success(Unit),
    private val history: List<WorkoutSession> = emptyList(),
) : WorkoutSessionRepository {
    private val activeSession = MutableStateFlow<WorkoutSession?>(null)
    var completionCalls: Int = 0
        private set
    val reorderCalls = mutableListOf<List<Long>>()

    override suspend fun getActiveSession(): WorkoutSession? = activeSession.value
    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override fun observeActiveSession(): Flow<WorkoutSession?> = activeSession
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = flowOf(history)

    override suspend fun startSession(
        templateId: String?,
        name: String,
        description: String?,
        startedAt: Instant?,
        planId: String?,
    ): AppResult<WorkoutSession> {
        when (val result = startResult) {
            is AppResult.Success -> activeSession.value = result.data.copy(planId = planId)
            is AppResult.Error -> Unit
        }
        return startResult
    }

    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)

    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)

    override suspend fun completeSession(sessionId: String, endedAt: Instant?): AppResult<WorkoutSession> {
        completionCalls++
        completionGate?.await()
        if (completionResult is AppResult.Success) activeSession.value = null
        return completionResult
    }

    val updatedSessions = mutableListOf<WorkoutSession>()
    override suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession> {
        updatedSessions += session
        return AppResult.Success(session)
    }
    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> =
        AppResult.Success(SessionImportResult(sessions.size, 0))
    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<app.kinetic.workout.domain.model.WorkoutTemplate>,
    ): AppResult<SessionImportResult> = importCompletedSessions(sessions)
    override suspend fun deleteSession(sessionId: String): AppResult<Unit> {
        activeSession.value = null
        return AppResult.Success(Unit)
    }

    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>): AppResult<Unit> {
        reorderCalls += sessionExerciseIds
        reorderGate?.await()
        return reorderResult
    }
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?): AppResult<WorkoutSession> =
        AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = null
}

private fun testSession(): WorkoutSession = WorkoutSession(
    sessionId = "session-1",
    name = "Day 1",
    startedAt = Instant.fromEpochMilliseconds(0),
)

private class FakeProgressionTemplateRepository(
    private val templates: Flow<List<WorkoutTemplate>>? = null,
    initialTemplates: List<WorkoutTemplate> = emptyList(),
) : WorkoutTemplateRepository {
    private val mutableTemplates = MutableStateFlow(initialTemplates)
    var observationCount = 0
        private set
    val createdTemplates = mutableListOf<WorkoutTemplate>()
    val deletedTemplateIds = mutableListOf<String>()
    var createResult: AppResult<Unit>? = null

    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = flow {
        observationCount++
        emitAll(templates ?: mutableTemplates)
    }
    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> =
        mutableTemplates.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.TemplateError.NotFound)
    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> {
        val result = createResult ?: AppResult.Success(Unit)
        if (result is AppResult.Success) {
            createdTemplates += template
            mutableTemplates.value = mutableTemplates.value + template
        }
        return result
    }
    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> {
        mutableTemplates.value = mutableTemplates.value.map { if (it.id == template.id) template else it }
        return AppResult.Success(Unit)
    }
    override suspend fun deleteTemplate(id: String): AppResult<Unit> {
        deletedTemplateIds += id
        mutableTemplates.value = mutableTemplates.value.filter { it.id != id }
        return AppResult.Success(Unit)
    }
}

private class FakeTemplateTransferRepository(
    private val templates: FakeProgressionTemplateRepository,
) : TemplateTransferRepository {
    override fun export(template: WorkoutTemplate): AppResult<String> =
        AppResult.Success(KineticTemplateShareCodec.encode(template))

    override suspend fun preview(contents: String): AppResult<TemplateImportPreview> {
        val share = (KineticTemplateShareCodec.decode(contents) as? TemplateShareDecodeResult.Success)?.share
            ?: return AppResult.Error(DomainError.TemplateError.InvalidName)
        return AppResult.Success(TemplateImportPreview(
            share.template.name,
            share.exercises.map { it.name },
            "${share.template.name} (Imported)",
            contents,
        ))
    }

    override suspend fun import(preview: TemplateImportPreview): AppResult<String> {
        val share = (KineticTemplateShareCodec.decode(preview.source) as TemplateShareDecodeResult.Success).share
        val exercises = share.exercises.associate { it.id to it.toDomain(idOverride = "new-${it.id}") }
        val template = share.template.toDomain(exercises, idOverride = "new-${share.template.id}")
            .copy(name = preview.importedName)
        return when (val result = templates.createTemplate(template)) {
            is AppResult.Success -> AppResult.Success(template.name)
            is AppResult.Error -> result
        }
    }
}

private class FakeProgressionExerciseRepository : ExerciseRepository {
    val created = mutableListOf<Exercise>()
    override fun getAllExercises(): Flow<List<Exercise>> = flowOf(emptyList())
    override suspend fun getExerciseById(id: String): AppResult<Exercise> = AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun searchExercises(query: String): List<Exercise> = emptyList()
    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> {
        created += exercise
        return AppResult.Success(Unit)
    }
    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> =
        AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakeProgressionTimerServiceManager : TimerServiceManager {
    override fun startTimer(durationMilliseconds: Long) = Unit
    override fun stopTimer() = Unit
    override fun pauseTimer(remainingMilliseconds: Long?) = Unit
    override fun resumeTimer() = Unit
}

private class FakeWorkoutPlanTransferRepository(private val validImport: Boolean = true) : PlanTransferRepository {
    val exportedIds = mutableListOf<String>()
    var importCalls = 0

    private val preview = PlanImportPreview(
        share = KineticPlanShare(
            plan = PlanSharePlan(
                id = "shared",
                name = "Shared",
                createdAt = Instant.parse("2026-08-01T00:00:00Z"),
                updatedAt = Instant.parse("2026-08-01T00:00:00Z"),
            ),
        ),
        plannedPlanId = "shared-imported",
        plannedPlanName = "Shared (Imported)",
        plannedTemplateIds = emptyMap(),
        plannedTemplateNames = emptyMap(),
        exerciseResolutions = emptyList(),
        conflicts = emptyList(),
        durationWeeks = null,
        deloadWeeks = emptyList(),
        routineCount = 0,
        exerciseCount = 0,
    )

    override suspend fun exportPlan(planId: String): AppResult<String> {
        exportedIds += planId
        return AppResult.Success("plan-json")
    }

    override suspend fun previewImport(contents: String): AppResult<PlanImportPreview> =
        if (validImport) AppResult.Success(preview) else AppResult.Error(DomainError.PlanError.InvalidShare)

    override suspend fun importPlan(preview: PlanImportPreview): AppResult<PlanImportResult> {
        importCalls++
        return AppResult.Success(PlanImportResult(preview.plannedPlanId, 0, 0))
    }
}
