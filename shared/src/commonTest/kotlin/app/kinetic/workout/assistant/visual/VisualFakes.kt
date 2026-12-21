package app.kinetic.workout.assistant.visual

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.BodyweightEntryRepository
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.Instant

private fun unused(): Nothing = error("Not used by visuals.")

internal class FakeUsers(unit: WeightUnit) : UserRepository {
    private val epoch = Instant.fromEpochMilliseconds(0)
    private val user = User(
        id = "user", username = null, displayName = "Sam", firstName = null, lastName = null, bio = null, profilePhotoUrl = null,
        birthDate = null, gender = null, experienceLevel = ExperienceLevel.INTERMEDIATE, bodyWeight = null, height = null,
        preferences = KineticPreferences(user = UserPreferences(weightUnit = unit)), createdAt = epoch, updatedAt = epoch, version = 1,
    )

    override fun observeUser(): Flow<User?> = flowOf(user)
    override suspend fun getUser(): AppResult<User> = AppResult.Success(user)
    override suspend fun saveUser(user: User): AppResult<User> = unused()
    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> = unused()
}

internal class FakeExercises(private val exercises: List<Exercise>) : ExerciseRepository {
    override fun getAllExercises(): Flow<List<Exercise>> = flowOf(exercises)
    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        exercises.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.StorageError)
    override suspend fun searchExercises(query: String): List<Exercise> = unused()
    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> = unused()
    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> = unused()
    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> = unused()
    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> = unused()
}

internal class FakeTemplates(private val templates: List<WorkoutTemplate>) : WorkoutTemplateRepository {
    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = flowOf(templates)
    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> =
        templates.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.TemplateError.NotFound)
    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> = unused()
    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> = unused()
    override suspend fun deleteTemplate(id: String): AppResult<Unit> = unused()
}

internal class FakePlans(private val plans: List<WorkoutPlan>) : WorkoutPlanRepository {
    override fun getAllPlans(): Flow<List<WorkoutPlan>> = flowOf(plans)
    override suspend fun getPlanById(id: String): AppResult<WorkoutPlan> =
        plans.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.StorageError)
    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> = unused()
    override suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit> = unused()
    override suspend fun deletePlan(id: String): AppResult<Unit> = unused()
}

internal class FakeBodyweight(private val entries: List<BodyweightEntry>) : BodyweightEntryRepository {
    override fun observeHistory(): Flow<List<BodyweightEntry>> = flowOf(entries)
    override suspend fun logEntry(entry: BodyweightEntry): AppResult<Unit> = unused()
    override suspend fun deleteEntry(id: String): AppResult<Unit> = unused()
}

/** Completed history only; the date range is applied as storage does. */
internal class FakeSessions(private val sessions: List<WorkoutSession>) : WorkoutSessionRepository {
    override suspend fun getActiveSession(): WorkoutSession? = null
    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> =
        sessions.firstOrNull { it.sessionId == sessionId }?.let { AppResult.Success(it) } ?: AppResult.Error(DomainError.SessionError.NotFound)
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> =
        flowOf(sessions.filter { filter.dateRange?.contains(it.startedAt) != false })
    override suspend fun startSession(templateId: String?, name: String, description: String?, startedAt: Instant?, planId: String?) = unused()
    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet) = unused()
    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int) = unused()
    override suspend fun completeSession(sessionId: String, endedAt: Instant?) = unused()
    override suspend fun updateSession(session: WorkoutSession) = unused()
    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>) = unused()
    override suspend fun importCompletedSessionsAndTemplates(sessions: List<WorkoutSession>, templates: List<WorkoutTemplate>) = unused()
    override suspend fun deleteSession(sessionId: String) = unused()
    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = unused()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int) = unused()
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String) = unused()
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>) = unused()
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?) = unused()
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = unused()
}
