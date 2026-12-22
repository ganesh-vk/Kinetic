package app.kinetic.workout.presentation.plan

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.DEFAULT_PLAN_DURATION_WEEKS
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.plan.CreatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.DeletePlanUseCase
import app.kinetic.workout.domain.usecase.plan.GetAllPlansUseCase
import app.kinetic.workout.domain.usecase.plan.GetPlanByIdUseCase
import app.kinetic.workout.domain.usecase.plan.ExportPlanUseCase
import app.kinetic.workout.domain.usecase.plan.ImportPlanUseCase
import app.kinetic.workout.domain.usecase.plan.PlanTransferUseCases
import app.kinetic.workout.domain.usecase.plan.PreviewPlanImportUseCase
import app.kinetic.workout.domain.usecase.plan.UpdatePlanUseCase
import app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import app.kinetic.workout.domain.model.planshare.KineticPlanShare
import app.kinetic.workout.domain.model.planshare.PlanImportPreview
import app.kinetic.workout.domain.model.planshare.PlanSharePlan
import app.kinetic.workout.domain.model.planshare.PlanImportExerciseResolution
import app.kinetic.workout.domain.repository.PlanImportResult
import app.kinetic.workout.domain.repository.PlanTransferRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlanEditorScreenModelTest {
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
    fun `removing a day renumbers remaining days and preserves templates`() = runTest {
        val push = WorkoutTemplate(id = "push", name = "Push")
        val pull = WorkoutTemplate(id = "pull", name = "Pull")
        val legs = WorkoutTemplate(id = "legs", name = "Legs")
        val plan = planWithDays(
            WorkoutPlanDay(dayNumber = 1, label = "Push", template = push),
            WorkoutPlanDay(dayNumber = 2, label = "Pull", template = pull),
            WorkoutPlanDay(dayNumber = 3, label = "Legs", template = legs),
        )
        val screenModel = editor(FakePlanRepository(plan), listOf(push, pull, legs))

        screenModel.loadPlan(plan.id)
        advanceUntilIdle()
        screenModel.removeDay(2)

        assertEquals(listOf(1, 2), screenModel.state.value.days.map { it.dayNumber })
        assertEquals(listOf(push, legs), screenModel.state.value.days.map { it.template })
    }

    @Test
    fun `saving moves progress with reordered and removed workouts`() = runTest {
        val plan = planWithDays(WorkoutPlanDay(1, "Push"), WorkoutPlanDay(2, "Pull"), WorkoutPlanDay(3, "Legs"))
        val users = FakeUserRepository(
            WorkoutPreferences(lastCompletedPlanId = plan.id, lastCompletedPlanDayIndex = 0, upNextPlanDayIndices = mapOf(plan.id to 1)),
        )
        val screenModel = editor(FakePlanRepository(plan), users = users)
        screenModel.loadPlan(plan.id)
        advanceUntilIdle()

        screenModel.reorderDays(0, 2)
        screenModel.savePlan()
        advanceUntilIdle()
        assertEquals(2 to mapOf(plan.id to 0), users.workout.lastCompletedPlanDayIndex to users.workout.upNextPlanDayIndices)

        // Pull, Legs, Push: without Pull, Legs is up next.
        screenModel.removeDay(1)
        screenModel.savePlan()
        advanceUntilIdle()
        assertEquals(1 to mapOf(plan.id to 0), users.workout.lastCompletedPlanDayIndex to users.workout.upNextPlanDayIndices)
    }

    @Test
    fun `reordering days updates order and renumbers days contiguously`() = runTest {
        val push = WorkoutTemplate(id = "push", name = "Push")
        val pull = WorkoutTemplate(id = "pull", name = "Pull")
        val legs = WorkoutTemplate(id = "legs", name = "Legs")
        val plan = planWithDays(
            WorkoutPlanDay(dayNumber = 1, label = "Push", template = push),
            WorkoutPlanDay(dayNumber = 2, label = "Pull", template = pull),
            WorkoutPlanDay(dayNumber = 3, label = "Legs", template = legs),
        )
        val screenModel = editor(FakePlanRepository(plan), listOf(push, pull, legs))

        screenModel.loadPlan(plan.id)
        advanceUntilIdle()

        // Move Legs (index 2) to first (index 0)
        screenModel.reorderDays(fromIndex = 2, toIndex = 0)

        assertEquals(listOf(1, 2, 3), screenModel.state.value.days.map { it.dayNumber })
        assertEquals(listOf(legs, push, pull), screenModel.state.value.days.map { it.template })
        assertEquals(listOf("Legs", "Push", "Pull"), screenModel.state.value.days.map { it.label })

        // Test moveDayDown on index 0 (Legs moves down to index 1)
        screenModel.moveDayDown(0)
        assertEquals(listOf(push, legs, pull), screenModel.state.value.days.map { it.template })

        // Test moveDayUp on index 2 (Pull moves up to index 1)
        screenModel.moveDayUp(2)
        assertEquals(listOf(push, pull, legs), screenModel.state.value.days.map { it.template })
    }

    @Test
    fun `adding after removal uses the next contiguous day number`() = runTest {
        val plan = planWithDays(
            WorkoutPlanDay(dayNumber = 1),
            WorkoutPlanDay(dayNumber = 2),
            WorkoutPlanDay(dayNumber = 3),
        )
        val screenModel = editor(FakePlanRepository(plan))

        screenModel.loadPlan(plan.id)
        advanceUntilIdle()
        screenModel.removeDay(2)
        screenModel.addDay()

        assertEquals(listOf(1, 2, 3), screenModel.state.value.days.map { it.dayNumber })
        assertNull(screenModel.state.value.days.last().template)
    }

    @Test
    fun `returned save failure clears saving state`() = runTest {
        val repository = FakePlanRepository(
            saveResult = AppResult.Error(DomainError.PlanError.InvalidDays),
        )
        val screenModel = editor(repository)

        screenModel.updatePlanName("Test plan")
        screenModel.savePlan()
        advanceUntilIdle()

        assertFalse(screenModel.state.value.isSaving)
        assertEquals("Failed to save plan", screenModel.state.value.error)
    }

    @Test
    fun `name day and label edits after a save clear the saved indicator`() = runTest {
        val screenModel = editor(FakePlanRepository())
        screenModel.loadPlan(null)
        advanceUntilIdle()
        val edits = listOf<() -> Unit>(
            { screenModel.updatePlanName("Renamed") },
            { screenModel.updatePlanDescription("Notes") },
            { screenModel.addDay() },
            { screenModel.updateDayLabel(1, "Push") },
            { screenModel.removeDay(1) },
        )
        screenModel.updatePlanName("Test plan")
        edits.forEach { edit ->
            screenModel.savePlan()
            advanceUntilIdle()
            assertTrue(screenModel.state.value.isSaved)
            edit()
            assertFalse(screenModel.state.value.isSaved)
        }
    }

    @Test
    fun `unsaved changes follow the loaded and saved plan and save before leaving`() = runTest {
        val push = WorkoutTemplate(id = "push", name = "Push")
        val plan = planWithDays(WorkoutPlanDay(dayNumber = 1, template = push))
        val screenModel = editor(FakePlanRepository(plan), templates = listOf(push))
        screenModel.loadPlan(plan.id)
        advanceUntilIdle()
        assertFalse(screenModel.hasUnsavedChanges())
        screenModel.updatePlanName("Renamed")
        assertTrue(screenModel.hasUnsavedChanges())
        screenModel.updatePlanName(plan.name)
        assertFalse(screenModel.hasUnsavedChanges())
        screenModel.updateDayLabel(1, "Push day")
        assertTrue(screenModel.hasUnsavedChanges())
        var left = 0
        screenModel.savePlan(onSaved = { left++ })
        advanceUntilIdle()
        assertEquals(1, left)
        assertFalse(screenModel.hasUnsavedChanges())
        screenModel.addDay()
        assertTrue(screenModel.hasUnsavedChanges())
    }

    @Test
    fun `failed save keeps unsaved changes and stays on the editor`() = runTest {
        val screenModel = editor(FakePlanRepository(saveResult = AppResult.Error(DomainError.PlanError.InvalidDays)))
        screenModel.loadPlan(null)
        advanceUntilIdle()
        assertFalse(screenModel.hasUnsavedChanges())
        screenModel.updatePlanName("New plan")
        var left = false
        screenModel.savePlan(onSaved = { left = true })
        advanceUntilIdle()
        assertFalse(left)
        assertTrue(screenModel.hasUnsavedChanges())
    }

    @Test
    fun `rapid duplicate saves create one plan`() = runTest {
        val repository = FakePlanRepository()
        val screenModel = editor(repository)
        screenModel.loadPlan(null)
        advanceUntilIdle()
        screenModel.updatePlanName("Test plan")

        screenModel.savePlan()
        screenModel.savePlan()
        advanceUntilIdle()

        assertEquals(1, repository.createCalls)
    }

    @Test
    fun `validation exception during save clears saving state`() = runTest {
        val repository = FakePlanRepository(
            saveException = IllegalArgumentException("duplicate day"),
        )
        val screenModel = editor(repository)

        screenModel.updatePlanName("Test plan")
        screenModel.savePlan()
        advanceUntilIdle()

        assertFalse(screenModel.state.value.isSaving)
        assertEquals("Invalid routine: duplicate day", screenModel.state.value.error)
    }

    @Test
    fun `creating multiple plans keeps each plan and its days intact`() = runTest {
        val repository = FakePlanRepository()
        val firstEditor = editor(repository)
        firstEditor.updatePlanName("Push")
        firstEditor.addDay()
        firstEditor.updateDayLabel(1, "Push day")
        firstEditor.savePlan()
        advanceUntilIdle()

        val firstPlan = firstEditor.state.value.plan ?: error("First plan was not saved")

        val secondEditor = editor(repository)
        secondEditor.updatePlanName("Pull")
        secondEditor.addDay()
        secondEditor.updateDayLabel(1, "Pull day")
        secondEditor.savePlan()
        advanceUntilIdle()

        val secondPlan = secondEditor.state.value.plan ?: error("Second plan was not saved")
        val persistedPlans = repository.getAllPlans().first()

        assertNotEquals(firstPlan.id, "")
        assertNotEquals(secondPlan.id, "")
        assertNotEquals(firstPlan.id, secondPlan.id)
        assertEquals(2, persistedPlans.size)
        assertEquals("Push day", persistedPlans.single { it.id == firstPlan.id }.days.single().label)
        assertEquals("Pull day", persistedPlans.single { it.id == secondPlan.id }.days.single().label)

        val editEditor = editor(repository)
        editEditor.loadPlan(firstPlan.id)
        advanceUntilIdle()
        editEditor.updatePlanName("Push updated")
        editEditor.savePlan()
        advanceUntilIdle()

        val editedPlans = repository.getAllPlans().first()
        assertEquals(2, editedPlans.size)
        assertEquals(firstPlan.id, editedPlans.single { it.name == "Push updated" }.id)
        assertEquals("Pull", editedPlans.single { it.id == secondPlan.id }.name)
    }

    @Test
    fun `attaching an existing template is persisted with the plan day`() = runTest {
        val template = WorkoutTemplate(id = "push", name = "Push")
        val repository = FakePlanRepository(planWithDays(WorkoutPlanDay(dayNumber = 1)))
        val screenModel = editor(repository, listOf(template))

        screenModel.loadPlan("plan-1")
        advanceUntilIdle()
        screenModel.attachTemplate(dayNumber = 1, templateId = template.id)
        advanceUntilIdle()
        screenModel.savePlan()
        advanceUntilIdle()

        assertEquals(
            template,
            repository.getAllPlans().first().single().days.single().template,
        )
    }

    @Test
    fun `a newly created template can be attached to an empty day`() = runTest {
        val template = WorkoutTemplate(id = "pull", name = "Pull")
        val plan = planWithDays(WorkoutPlanDay(dayNumber = 1))
        val repository = FakePlanRepository(plan)
        val templateRepository = FakeTemplateRepository()
        val templateUseCases = templateUseCases(templateRepository)

        templateUseCases.create(template)
        val screenModel = PlanEditorScreenModel(
            planUseCases = planUseCases(repository),
            templateUseCases = templateUseCases,
        )

        screenModel.loadPlan(plan.id)
        advanceUntilIdle()
        screenModel.addDay()
        val attached = screenModel.attachTemplateAndSave(dayNumber = 2, templateId = template.id)
        advanceUntilIdle()

        assertTrue(attached)
        val savedPlan = repository.getAllPlans().first().single()
        assertEquals(listOf(1, 2), savedPlan.days.map { it.dayNumber })
        assertEquals(template, savedPlan.days[1].template)
    }

    @Test
    fun `template attachment failure remains visible`() = runTest {
        val plan = planWithDays(WorkoutPlanDay(dayNumber = 1))
        val screenModel = editor(FakePlanRepository(plan))

        screenModel.loadPlan(plan.id)
        advanceUntilIdle()
        screenModel.attachTemplate(dayNumber = 1, templateId = "missing")
        advanceUntilIdle()

        assertEquals("Failed to attach workout", screenModel.state.value.error)
    }

    @Test
    fun `new plans default to a finite duration and save the selected duration`() = runTest {
        val repository = FakePlanRepository()
        val screenModel = editor(repository)

        screenModel.loadPlan(null)
        advanceUntilIdle()
        assertEquals("$DEFAULT_PLAN_DURATION_WEEKS", screenModel.state.value.durationWeeksInput)
        assertFalse(screenModel.state.value.isIndefiniteDuration)

        screenModel.updatePlanName("Finite plan")
        screenModel.updateDurationWeeks("12")
        screenModel.savePlan()
        advanceUntilIdle()

        assertEquals(12, repository.getAllPlans().first().single().durationWeeks)
    }

    @Test
    fun `indefinite duration is persisted and invalid finite duration is rejected`() = runTest {
        val repository = FakePlanRepository()
        val screenModel = editor(repository)

        screenModel.updatePlanName("Indefinite plan")
        screenModel.setIndefiniteDuration(true)
        screenModel.savePlan()
        advanceUntilIdle()

        assertEquals(null, repository.getAllPlans().first().single().durationWeeks)

        val invalid = editor(FakePlanRepository())
        invalid.updatePlanName("Invalid")
        invalid.updateDurationWeeks("0")
        invalid.savePlan()
        advanceUntilIdle()
        assertEquals("Enter a positive number of weeks or choose indefinite", invalid.state.value.error)
    }

    @Test
    fun `deload weeks are editable and clipped when duration shrinks`() = runTest {
        val repository = FakePlanRepository()
        val screenModel = editor(repository)
        screenModel.updatePlanName("Block")
        screenModel.updateDurationWeeks("4")
        screenModel.toggleDeloadWeek(2)
        screenModel.toggleDeloadWeek(4)
        screenModel.updateDurationWeeks("3")
        screenModel.savePlan()
        advanceUntilIdle()

        assertEquals(setOf(2), repository.getAllPlans().first().single().deloadWeeks)
    }

    @Test
    fun `typing a longer duration keeps deload weeks beyond intermediate values`() = runTest {
        val existing = WorkoutPlan(id = "block", name = "Block", durationWeeks = 12, deloadWeeks = setOf(4, 8, 12))
        val repository = FakePlanRepository(existing)
        val screenModel = editor(repository)
        screenModel.loadPlan("block")
        advanceUntilIdle()

        // Replacing "12" with "16" passes through "1".
        screenModel.updateDurationWeeks("1")
        assertEquals(emptySet(), screenModel.state.value.visibleDeloadWeeks)
        screenModel.updateDurationWeeks("16")
        assertEquals(setOf(4, 8, 12), screenModel.state.value.visibleDeloadWeeks)
        screenModel.savePlan()
        advanceUntilIdle()

        assertEquals(16, repository.lastSavedPlan?.durationWeeks)
        assertEquals(setOf(4, 8, 12), repository.lastSavedPlan?.deloadWeeks)
    }

    @Test
    fun `day keys stay attached to their days across reorder add and remove`() = runTest {
        val plan = planWithDays(
            WorkoutPlanDay(dayNumber = 1, label = "Push"),
            WorkoutPlanDay(dayNumber = 2, label = "Pull"),
            WorkoutPlanDay(dayNumber = 3, label = "Legs"),
        )
        val screenModel = editor(FakePlanRepository(plan))
        screenModel.loadPlan(plan.id)
        advanceUntilIdle()
        fun keyByLabel() = screenModel.state.value.let { state ->
            state.days.map { it.label }.zip(state.dayKeys).toMap()
        }
        val original = keyByLabel()
        assertEquals(3, original.values.distinct().size)

        screenModel.reorderDays(fromIndex = 0, toIndex = 1)
        assertEquals(listOf("Pull", "Push", "Legs"), screenModel.state.value.days.map { it.label })
        assertEquals(original, keyByLabel())

        screenModel.removeDay(1)
        assertEquals(listOf("Push", "Legs"), screenModel.state.value.days.map { it.label })
        assertEquals(original - "Pull", keyByLabel())

        screenModel.addDay()
        val keys = screenModel.state.value.dayKeys
        assertEquals(3, keys.size)
        assertEquals(3, keys.distinct().size)
        assertEquals(listOf(original["Push"], original["Legs"]), keys.take(2))
    }

    @Test
    fun `plan import previews without writing until confirmation`() = runTest {
        val transfer = FakePlanTransferRepository()
        val screenModel = editor(FakePlanRepository(), transfer = transfer)

        screenModel.previewImportedPlan("plan-json")
        advanceUntilIdle()

        assertTrue(screenModel.state.value.planImportPreview != null)
        assertEquals(0, transfer.importCalls)

        screenModel.cancelPlanImport()
        assertNull(screenModel.state.value.planImportPreview)
        assertEquals(0, transfer.importCalls)

        screenModel.previewImportedPlan("plan-json")
        advanceUntilIdle()
        screenModel.importPreviewedPlan()
        advanceUntilIdle()

        assertEquals(1, transfer.importCalls)
    }

    @Test
    fun `setDeloadWeeks updates state and persists deload weeks on save`() = runTest {
        val repository = FakePlanRepository()
        val screenModel = editor(repository)
        screenModel.loadPlan(null)
        advanceUntilIdle()

        screenModel.updatePlanName("4-Week Meso")
        screenModel.updateDurationWeeks("4")
        screenModel.setDeloadWeeks(setOf(4))
        screenModel.addDay()
        screenModel.updateDayLabel(1, "Day 1")

        assertEquals(setOf(4), screenModel.state.value.deloadWeeks)

        screenModel.savePlan()
        advanceUntilIdle()

        assertEquals(setOf(4), repository.lastSavedPlan?.deloadWeeks)
        assertEquals(4, repository.lastSavedPlan?.durationWeeks)
    }

    @Test
    fun `periodic schedule saves for indefinite plans and rejects invalid interval`() = runTest {
        val repository = FakePlanRepository()
        val screenModel = editor(repository)
        screenModel.loadPlan(null)
        advanceUntilIdle()
        screenModel.updatePlanName("Open")
        screenModel.updateDurationWeeks("4")
        screenModel.setDeloadWeeks(setOf(4))
        screenModel.setIndefiniteDuration(true)
        screenModel.setPeriodicDeload(true)
        screenModel.updatePeriodicDeloadWeeks("0")
        screenModel.savePlan()
        advanceUntilIdle()
        assertEquals("Enter a positive deload interval", screenModel.state.value.error)

        screenModel.updatePeriodicDeloadWeeks("4")
        screenModel.savePlan()
        advanceUntilIdle()
        assertEquals(null, repository.lastSavedPlan?.durationWeeks)
        assertEquals(4, repository.lastSavedPlan?.periodicDeloadEveryWeeks)
        assertEquals(emptySet(), repository.lastSavedPlan?.deloadWeeks)
        screenModel.setIndefiniteDuration(false)
        screenModel.setPeriodicDeload(false)
        screenModel.setDeloadWeeks(setOf(2))
        screenModel.savePlan()
        advanceUntilIdle()
        assertEquals(null, repository.lastSavedPlan?.periodicDeloadEveryWeeks)
        assertEquals(setOf(2), repository.lastSavedPlan?.deloadWeeks)
    }

    @Test
    fun `editing legacy indefinite plan keeps existing selected weeks until cleared`() = runTest {
        val existing = WorkoutPlan(id = "legacy", name = "Legacy", durationWeeks = null, deloadWeeks = setOf(4))
        val repository = FakePlanRepository(existing)
        val screenModel = editor(repository)
        screenModel.loadPlan("legacy")
        advanceUntilIdle()
        screenModel.updatePlanName("Renamed")
        screenModel.savePlan()
        advanceUntilIdle()
        assertEquals(setOf(4), repository.lastSavedPlan?.deloadWeeks)

        screenModel.setPeriodicDeload(false)
        screenModel.savePlan()
        advanceUntilIdle()
        assertEquals(emptySet(), repository.lastSavedPlan?.deloadWeeks)
    }

    @Test
    fun `re-calling loadPlan on the same draft preserves uncommitted changes`() = runTest {
        val repository = FakePlanRepository()
        val screenModel = editor(repository)
        screenModel.loadPlan(null)
        advanceUntilIdle()

        screenModel.updatePlanName("In-progress Split")
        screenModel.updateDurationWeeks("6")
        screenModel.setDeloadWeeks(setOf(6))

        // Simulate returning to screen from sub-flow
        screenModel.loadPlan(null)
        advanceUntilIdle()

        assertEquals("In-progress Split", screenModel.state.value.planName)
        assertEquals("6", screenModel.state.value.durationWeeksInput)
        assertEquals(setOf(6), screenModel.state.value.deloadWeeks)
    }

    @Test
    fun `re-calling loadPlan on existing plan preserves uncommitted edits`() = runTest {
        val existing = WorkoutPlan(
            id = "plan-existing",
            name = "Original Name",
            durationWeeks = 4,
            days = emptyList(),
        )
        val repository = FakePlanRepository(existing)
        val screenModel = editor(repository)
        screenModel.loadPlan("plan-existing")
        advanceUntilIdle()

        screenModel.updatePlanName("Locally Edited Name")

        // Simulate re-entry
        screenModel.loadPlan("plan-existing")
        advanceUntilIdle()

        assertEquals("Locally Edited Name", screenModel.state.value.planName)
    }

    @Test
    fun `savePlan with duplicate name returns error message`() = runTest {
        val repository = FakePlanRepository(
            saveResult = AppResult.Error(DomainError.PlanError.AlreadyExists),
        )
        val screenModel = editor(repository)
        screenModel.loadPlan(null)
        advanceUntilIdle()

        screenModel.updatePlanName("Existing Split")
        screenModel.savePlan()
        advanceUntilIdle()

        assertFalse(screenModel.state.value.isSaving)
        assertEquals("A workout plan named 'Existing Split' already exists", screenModel.state.value.error)
    }

    private fun planWithDays(vararg days: WorkoutPlanDay) = WorkoutPlan(
        id = "plan-1",
        name = "Test plan",
        days = days.toList(),
    )

    private fun planUseCases(repository: WorkoutPlanRepository) = PlanUseCases(
        getAll = GetAllPlansUseCase(repository),
        getById = GetPlanByIdUseCase(repository),
        create = CreatePlanUseCase(repository),
        update = UpdatePlanUseCase(repository),
        delete = DeletePlanUseCase(repository),
    )

    private fun editor(
        repository: WorkoutPlanRepository,
        templates: List<WorkoutTemplate> = emptyList(),
        transfer: PlanTransferRepository? = null,
        users: UserRepository? = null,
    ) = PlanEditorScreenModel(
        planUseCases = planUseCases(repository),
        templateUseCases = templateUseCases(FakeTemplateRepository(templates)),
        planTransferUseCases = transfer?.let {
            PlanTransferUseCases(
                export = ExportPlanUseCase(it),
                previewImport = PreviewPlanImportUseCase(it),
                import = ImportPlanUseCase(it),
            )
        },
        userUseCases = users?.let {
            UserUseCases(GetUserUseCase(it), ObserveUserUseCase(it), SaveUserUseCase(it), UpdatePreferencesUseCase(it))
        },
    )

    private fun templateUseCases(repository: WorkoutTemplateRepository) = TemplateUseCases(
        getAll = GetAllTemplatesUseCase(repository),
        getById = GetTemplateByIdUseCase(repository),
        create = CreateTemplateUseCase(repository),
        update = UpdateTemplateUseCase(repository),
        delete = DeleteTemplateUseCase(repository),
    )
}

private class FakeUserRepository(workout: WorkoutPreferences) : UserRepository {
    private val now = Instant.parse("2026-08-01T00:00:00Z")
    private var user = User(
        id = "user", username = null, displayName = "Sam", firstName = null, lastName = null, bio = null, profilePhotoUrl = null,
        birthDate = null, gender = null, experienceLevel = ExperienceLevel.INTERMEDIATE, bodyWeight = null, height = null,
        preferences = KineticPreferences(workout = workout), createdAt = now, updatedAt = now, version = 1,
    )
    val workout: WorkoutPreferences get() = user.preferences.workout

    override fun observeUser(): Flow<User?> = flowOf(user)

    override suspend fun getUser(): AppResult<User> = AppResult.Success(user)

    override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)

    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> {
        user = user.copy(preferences = preferences)
        return AppResult.Success(user)
    }
}

private class FakePlanRepository(
    private val initialPlan: WorkoutPlan? = null,
    private val saveResult: AppResult<Unit> = AppResult.Success(Unit),
    private val saveException: Throwable? = null,
) : WorkoutPlanRepository {
    private val plans = linkedMapOf<String, WorkoutPlan>().apply {
        initialPlan?.let { put(it.id, it) }
    }
    var createCalls: Int = 0
        private set
    var lastSavedPlan: WorkoutPlan? = null
        private set

    override fun getAllPlans(): Flow<List<WorkoutPlan>> =
        flowOf(plans.values.toList())

    override suspend fun getPlanById(id: String): AppResult<WorkoutPlan> =
        plans[id]?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.PlanError.NotFound)

    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> {
        createCalls++
        lastSavedPlan = plan
        return save(plan)
    }

    override suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit> {
        lastSavedPlan = plan
        return save(plan)
    }

    override suspend fun deletePlan(id: String): AppResult<Unit> = AppResult.Success(Unit)

    private fun save(plan: WorkoutPlan): AppResult<Unit> {
        saveException?.let { throw it }
        if (saveResult is AppResult.Success) {
            plans[plan.id] = plan
        }
        return saveResult
    }
}

private class FakeTemplateRepository(
    initialTemplates: List<WorkoutTemplate> = emptyList(),
) : WorkoutTemplateRepository {
    private val templates = MutableStateFlow(initialTemplates)

    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = templates

    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> =
        templates.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.TemplateError.NotFound)

    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> {
        templates.value = templates.value + template
        return AppResult.Success(Unit)
    }

    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun deleteTemplate(id: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakePlanTransferRepository : PlanTransferRepository {
    var importCalls: Int = 0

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
        exerciseResolutions = emptyList<PlanImportExerciseResolution>(),
        conflicts = emptyList(),
        durationWeeks = null,
        deloadWeeks = emptyList(),
        routineCount = 0,
        exerciseCount = 0,
    )

    override suspend fun exportPlan(planId: String): AppResult<String> = AppResult.Success("plan-json")

    override suspend fun previewImport(contents: String): AppResult<PlanImportPreview> = AppResult.Success(preview)

    override suspend fun importPlan(preview: PlanImportPreview): AppResult<PlanImportResult> {
        importCalls++
        return AppResult.Success(PlanImportResult("shared-imported", 0, 0))
    }
}
