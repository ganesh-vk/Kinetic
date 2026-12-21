package app.kinetic.workout.assistant

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.assistant.tools.AssistantTools
import app.kinetic.workout.assistant.tools.ExerciseTools
import app.kinetic.workout.assistant.tools.RoutineTools
import app.kinetic.workout.assistant.tools.TemplateTools
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.exercise.CreateExerciseUseCase
import app.kinetic.workout.domain.usecase.exercise.GetAllExercisesUseCase
import app.kinetic.workout.domain.usecase.exercise.GetExerciseByIdUseCase
import app.kinetic.workout.domain.usecase.exercise.SearchExercisesUseCase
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
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

// First: the exercises below read it while this file initializes.
internal val EPOCH = Instant.fromEpochMilliseconds(0)

internal val BENCH = exercise("bench", "Bench Press", Equipment.BARBELL)
internal val ROW = exercise("row", "Cable Row", Equipment.CABLE)
internal val PUSH_UP = exercise("push-up", "Push Up", Equipment.BODYWEIGHT)
internal val PLANK = exercise("plank", "Plank", Equipment.NONE).copy(trackingType = ExerciseTrackingType.DURATION)

private fun exercise(id: String, name: String, equipment: Equipment) =
    Exercise(id = id, name = name, equipment = setOf(equipment), createdAt = EPOCH, updatedAt = EPOCH)

/** The template, routine and exercise tools over in-memory data that behaves like the real repositories. */
internal class AssistantLibrary(unit: WeightUnit = WeightUnit.KG) :
    WorkoutTemplateRepository, WorkoutPlanRepository, ExerciseRepository, UserRepository {
    val templates = MutableStateFlow(emptyList<WorkoutTemplate>())
    val plans = MutableStateFlow(emptyList<WorkoutPlan>())
    val exercises = MutableStateFlow(listOf(BENCH, ROW, PUSH_UP, PLANK))
    private val user = MutableStateFlow(
        User(
            id = "user", username = null, displayName = "Sam", firstName = null, lastName = null, bio = null, profilePhotoUrl = null,
            birthDate = null, gender = null, experienceLevel = ExperienceLevel.INTERMEDIATE, bodyWeight = null, height = null,
            preferences = KineticPreferences(user = UserPreferences(weightUnit = unit)), createdAt = EPOCH, updatedAt = EPOCH, version = 1,
        ),
    )
    var failPlanCreation = false

    /** Every card shown, in order. */
    val approvals = mutableListOf<ToolApproval>()
    val coordinator = UserDataWriteCoordinator()
    val progression = WorkoutProgressionCoordinator()

    val preferences: WorkoutPreferences get() = user.value.preferences.workout

    fun updateWorkoutPreferences(update: (WorkoutPreferences) -> WorkoutPreferences) {
        user.value = user.value.copy(preferences = user.value.preferences.copy(workout = update(preferences)))
    }

    val userUseCases = UserUseCases(GetUserUseCase(this), ObserveUserUseCase(this), SaveUserUseCase(this), UpdatePreferencesUseCase(this))
    val templateUseCases = TemplateUseCases(
        GetAllTemplatesUseCase(this), GetTemplateByIdUseCase(this), CreateTemplateUseCase(this), UpdateTemplateUseCase(this), DeleteTemplateUseCase(this),
    )
    val planUseCases = PlanUseCases(
        GetAllPlansUseCase(this), GetPlanByIdUseCase(this), CreatePlanUseCase(this), UpdatePlanUseCase(this), DeletePlanUseCase(this),
    )
    private val exerciseUseCases = ExerciseUseCases(
        GetAllExercisesUseCase(this), GetExerciseByIdUseCase(this), SearchExercisesUseCase(this), CreateExerciseUseCase(this),
    )
    private val templateTools = TemplateTools(userUseCases, exerciseUseCases, templateUseCases, planUseCases, coordinator)
    val tools = AssistantTools(
        templateTools.tools() + RoutineTools(userUseCases, planUseCases, templateTools, progression, coordinator).tools() +
            ExerciseTools(exerciseUseCases, coordinator).tools(),
    )

    suspend fun call(name: String, arguments: String, approve: suspend (ToolApproval) -> Boolean = { true }): JsonObject =
        Json.parseToJsonElement(
            tools.execute(ToolCall("c", name, arguments)) { request ->
                approvals += request
                approve(request)
            },
        ).jsonObject

    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = templates

    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> =
        templates.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.TemplateError.NotFound)

    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> {
        templates.value += template
        return AppResult.Success(Unit)
    }

    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> {
        templates.value = templates.value.map { if (it.id == template.id) template else it }
        return AppResult.Success(Unit)
    }

    override suspend fun deleteTemplate(id: String): AppResult<Unit> {
        templates.value = templates.value.filterNot { it.id == id }
        plans.value = plans.value.map { plan ->
            if (plan.days.none { it.template?.id == id }) plan
            else plan.copy(version = plan.version + 1, days = plan.days.map { if (it.template?.id == id) it.copy(template = null) else it })
        }
        return AppResult.Success(Unit)
    }

    override fun getAllPlans(): Flow<List<WorkoutPlan>> = plans.map { list -> list.sortedByDescending { it.createdAt } }

    override suspend fun getPlanById(id: String): AppResult<WorkoutPlan> =
        plans.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.PlanError.NotFound)

    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> = createPlanWithNewTemplates(plan, emptyList())

    override suspend fun createPlanWithNewTemplates(plan: WorkoutPlan, newTemplates: List<WorkoutTemplate>): AppResult<Unit> {
        if (failPlanCreation) return AppResult.Error(DomainError.StorageError)
        templates.value += newTemplates
        plans.value += plan
        return AppResult.Success(Unit)
    }

    override suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit> {
        if (plans.value.single { it.id == plan.id }.version != plan.version - 1) return AppResult.Error(DomainError.PlanError.VersionConflict)
        plans.value = plans.value.map { if (it.id == plan.id) plan else it }
        return AppResult.Success(Unit)
    }

    override suspend fun deletePlan(id: String): AppResult<Unit> {
        plans.value = plans.value.filterNot { it.id == id }
        return AppResult.Success(Unit)
    }

    override fun getAllExercises(): Flow<List<Exercise>> = exercises

    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        exercises.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.ExerciseError.NotFound)

    override suspend fun searchExercises(query: String): List<Exercise> = exercises.value

    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> {
        exercises.value += exercise
        return AppResult.Success(Unit)
    }

    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> = error("Not used by the assistant")

    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> = error("Not used by the assistant")

    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> = error("Not used by the assistant")

    override fun observeUser(): Flow<User?> = user

    override suspend fun getUser(): AppResult<User> = AppResult.Success(user.value)

    override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)

    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> {
        user.value = user.value.copy(preferences = preferences)
        return AppResult.Success(user.value)
    }
}
