package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.CompletedPlanSession
import app.kinetic.workout.domain.model.WorkoutActivity
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.datetime.Instant

interface WorkoutSessionRepository {
    suspend fun getLatestBodyweightKg(): AppResult<Double> = AppResult.Success(0.0)

    /** Returns null only when absent; storage failures and cancellation propagate. */
    suspend fun getActiveSession(): WorkoutSession?

    suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession>

    fun observeActiveSession(): Flow<WorkoutSession?>

    fun observeActiveSessionHeader(): Flow<ActiveSessionHeader?> =
        observeActiveSession()
            .map { session -> session?.let { ActiveSessionHeader(it.sessionId, it.name, it.startedAt) } }
            .distinctUntilChanged()

    fun observeHistory(filter: HistoryFilter = HistoryFilter()): Flow<List<WorkoutSession>>

    fun observePlanSessions(): Flow<List<CompletedPlanSession>> = observeHistory().map { sessions ->
        sessions.filter { it.status == SessionStatus.COMPLETED }.mapNotNull { session ->
            session.planId?.let { CompletedPlanSession(session.sessionId, it, session.startedAt) }
        }
    }

    fun observeActivity(): Flow<List<WorkoutActivity>> = observeHistory().map { sessions ->
        sessions.filter { it.status == SessionStatus.COMPLETED }.map { session ->
            WorkoutActivity(session.startedAt, session.exercises.sumOf { exercise ->
                exercise.sets.sumOf { if (it.setType == SetType.Warmup) 0.0 else (it.weightKg ?: 0.0) * it.reps }
            })
        }
    }

    fun observeCompletedSessionsForExercise(exerciseId: String): Flow<List<WorkoutSession>> =
        observeHistory(HistoryFilter(status = SessionStatus.COMPLETED)).map { sessions ->
            sessions.filter { session -> session.exercises.any { it.exercise.id == exerciseId } }
        }

    suspend fun startSession(
        templateId: String? = null,
        name: String,
        description: String? = null,
        startedAt: Instant? = null,
        planId: String? = null,
    ): AppResult<WorkoutSession>

    suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet): AppResult<WorkoutSession>

    suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int): AppResult<WorkoutSession>

    suspend fun updateSessionPhotos(sessionId: String, photos: List<String>): AppResult<WorkoutSession> =
        AppResult.Error(app.kinetic.workout.core.result.DomainError.StorageError)

    suspend fun completeSession(sessionId: String, endedAt: Instant? = null): AppResult<WorkoutSession>

    suspend fun completeReviewedSession(
        sessionId: String,
        endedAt: Instant,
        name: String,
        notes: String?,
        template: WorkoutTemplate? = null,
        expectedTemplate: WorkoutTemplate? = null,
    ): AppResult<WorkoutSession> = AppResult.Error(app.kinetic.workout.core.result.DomainError.StorageError)

    suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession>

    /** Originals may also include read-only dependencies saved independently as a template. */
    suspend fun saveHistoricDraft(
        session: WorkoutSession,
        originalExercises: Map<String, Exercise?>,
        editedExercises: Map<String, Exercise> = emptyMap(),
        isNew: Boolean = false,
    ): AppResult<WorkoutSession> = AppResult.Error(app.kinetic.workout.core.result.DomainError.StorageError)

    suspend fun createHistoricSession(session: WorkoutSession): AppResult<WorkoutSession> =
        AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)

    suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult>

    suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<WorkoutTemplate>,
    ): AppResult<SessionImportResult>

    suspend fun deleteSession(sessionId: String): AppResult<Unit>

    suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet>

    suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int): AppResult<WorkoutSession>

    suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String): AppResult<WorkoutSession>

    suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>): AppResult<Unit>

    suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?): AppResult<WorkoutSession>

    suspend fun updateExerciseNotesById(sessionId: String, occurrenceId: Long, notes: String?): AppResult<WorkoutSession> {
        val session = (getSessionById(sessionId) as? AppResult.Success)?.data
        val occurrence = session?.exercises?.firstOrNull { it.sessionExerciseId == occurrenceId }
            ?: return AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)
        return updateExerciseNotes(sessionId, occurrence.order, notes)
    }

    suspend fun updateExerciseRest(sessionId: String, occurrenceId: Long, seconds: Int): AppResult<WorkoutSession> =
        AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)

    /** Applies the given groups to an active session's occurrences, then keeps every superset contiguous. */
    suspend fun updateSupersetGroups(sessionId: String, groupsByOccurrenceId: Map<Long, Int?>): AppResult<WorkoutSession> =
        AppResult.Error(app.kinetic.workout.core.result.DomainError.SessionError.NotFound)

    suspend fun getLastExerciseNotes(exerciseId: String): String?

    suspend fun getLastExerciseNotes(exerciseIds: List<String>): Map<String, String?> =
        exerciseIds.distinct().associateWith { getLastExerciseNotes(it) }
}

data class ActiveSessionHeader(
    val sessionId: String,
    val name: String,
    val startedAt: Instant,
)

data class SessionImportResult(
    val importedWorkouts: Int,
    val skippedWorkouts: Int,
    val importedTemplates: Int = 0,
)
