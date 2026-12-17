package app.kinetic.workout.presentation.plan

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.plan.CreatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.DeletePlanUseCase
import app.kinetic.workout.domain.usecase.plan.GetAllPlansUseCase
import app.kinetic.workout.domain.usecase.plan.GetPlanByIdUseCase
import app.kinetic.workout.domain.usecase.plan.UpdatePlanUseCase
import app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class PlanStaleSaveEditorTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun conflictKeepsDraftAndRequiresReopen() = runTest {
        val original = WorkoutPlan(id = "plan", name = "Original", version = 3)
        val repository = StaleSavePlanRepository(original)
        val editor = editor(repository)
        editor.loadPlan(original.id)
        advanceUntilIdle()
        editor.updatePlanName("My draft")

        repository.saveResult = AppResult.Error(DomainError.PlanError.VersionConflict)
        editor.savePlan()
        advanceUntilIdle()

        assertEquals(4L, repository.lastAttempt?.version)
        assertEquals("My draft", editor.state.value.planName)
        assertEquals(3L, editor.state.value.plan?.version)
        assertFalse(editor.state.value.isSaved)
        assertFalse(editor.state.value.isSaving)
        assertEquals("This plan changed. Reopen it to review the latest version before saving.", editor.state.value.error)

        repository.replaceStored(original.copy(name = "Archived", version = 4))
        editor.loadPlan(original.id)
        advanceUntilIdle()
        assertEquals("Archived", editor.state.value.planName)
        assertEquals(4L, editor.state.value.plan?.version)
        assertEquals(null, editor.state.value.error)
    }

    @Test
    fun successfulRepeatedSavesAdvanceEditorVersion() = runTest {
        val repository = StaleSavePlanRepository(WorkoutPlan(id = "plan", name = "Original"))
        val editor = editor(repository)
        editor.loadPlan("plan")
        advanceUntilIdle()

        editor.updatePlanName("First")
        editor.savePlan()
        advanceUntilIdle()
        assertEquals(1L, editor.state.value.plan?.version)

        editor.updatePlanName("Second")
        editor.savePlan()
        advanceUntilIdle()
        assertEquals(2L, repository.lastAttempt?.version)
        assertEquals(2L, editor.state.value.plan?.version)

        repository.saveResult = AppResult.Error(DomainError.PlanError.VersionConflict)
        editor.updatePlanName("Stale third save")
        editor.savePlan()
        advanceUntilIdle()
        assertFalse(editor.state.value.isSaved)
        assertEquals(2L, editor.state.value.plan?.version)
        assertEquals("Stale third save", editor.state.value.planName)
        editor.onDispose()
    }

    private fun editor(repository: StaleSavePlanRepository) = PlanEditorScreenModel(
        planUseCases = PlanUseCases(
            GetAllPlansUseCase(repository), GetPlanByIdUseCase(repository), CreatePlanUseCase(repository),
            UpdatePlanUseCase(repository), DeletePlanUseCase(repository),
        ),
        templateUseCases = TemplateUseCases(
            GetAllTemplatesUseCase(repository), GetTemplateByIdUseCase(repository), CreateTemplateUseCase(repository),
            UpdateTemplateUseCase(repository), DeleteTemplateUseCase(repository),
        ),
    )
}

private class StaleSavePlanRepository(private var plan: WorkoutPlan) : WorkoutPlanRepository, WorkoutTemplateRepository {
    var saveResult: AppResult<Unit> = AppResult.Success(Unit)
    var lastAttempt: WorkoutPlan? = null

    fun replaceStored(updated: WorkoutPlan) { plan = updated }

    override fun getAllPlans(): Flow<List<WorkoutPlan>> = flowOf(listOf(plan))
    override suspend fun getPlanById(id: String): AppResult<WorkoutPlan> = AppResult.Success(plan)
    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> = updatePlan(plan)
    override suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit> {
        lastAttempt = plan
        if (saveResult is AppResult.Success) this.plan = plan
        return saveResult
    }
    override suspend fun deletePlan(id: String): AppResult<Unit> = AppResult.Success(Unit)

    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = flowOf(emptyList())
    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> = AppResult.Error(DomainError.TemplateError.NotFound)
    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun deleteTemplate(id: String): AppResult<Unit> = AppResult.Success(Unit)
}
