package app.kinetic.workout.domain.usecase.session

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.validationError
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import kotlinx.coroutines.flow.Flow

class StartSessionUseCase(
    private val repository: WorkoutSessionRepository,
) {
    suspend operator fun invoke(
        templateId: String? = null,
        name: String,
        description: String? = null,
        planId: String? = null,
    ): AppResult<WorkoutSession> = repository.startSession(templateId, name, description, planId = planId)
}

class LogSetUseCase(
    private val repository: WorkoutSessionRepository,
) {
    suspend operator fun invoke(
        sessionId: String,
        exerciseOrder: Int,
        set: RecordedSet,
        trackingType: ExerciseTrackingType = ExerciseTrackingType.WEIGHT_REPS,
    ): AppResult<WorkoutSession> {
        set.validationError(trackingType)?.let { error ->
            return AppResult.Error(error)
        }
        return repository.logSet(sessionId, exerciseOrder, set)
    }
}

class CompleteSessionUseCase(
    private val repository: WorkoutSessionRepository,
) {
    suspend operator fun invoke(sessionId: String): AppResult<WorkoutSession> = repository.completeSession(sessionId)
}

class GetActiveSessionUseCase(
    private val repository: WorkoutSessionRepository,
) {
    suspend operator fun invoke(): WorkoutSession? = repository.getActiveSession()
}

class GetSessionByIdUseCase(
    private val repository: WorkoutSessionRepository,
) {
    suspend operator fun invoke(sessionId: String): AppResult<WorkoutSession> = repository.getSessionById(sessionId)
}

class UpdateSessionUseCase(
    private val repository: WorkoutSessionRepository,
) {
    suspend operator fun invoke(session: WorkoutSession): AppResult<WorkoutSession> = repository.updateSession(session)

    suspend fun createHistoric(session: WorkoutSession): AppResult<WorkoutSession> = repository.createHistoricSession(session)
}

class ObserveActiveSessionUseCase(
    private val repository: WorkoutSessionRepository,
) {
    operator fun invoke(): Flow<WorkoutSession?> = repository.observeActiveSession()

    fun header() = repository.observeActiveSessionHeader()
}

class GetHistoryUseCase(
    private val repository: WorkoutSessionRepository,
) {
    operator fun invoke(filter: HistoryFilter = HistoryFilter()): Flow<List<WorkoutSession>> = repository.observeHistory(filter)

    fun planSessions() = repository.observePlanSessions()

    fun activity() = repository.observeActivity()

    fun forExercise(exerciseId: String): Flow<List<WorkoutSession>> =
        repository.observeCompletedSessionsForExercise(exerciseId)
}

class DeleteSessionUseCase(
    private val repository: WorkoutSessionRepository,
) {
    suspend operator fun invoke(sessionId: String): AppResult<Unit> = repository.deleteSession(sessionId)
}

class UpdateExerciseNotesUseCase(
    private val repository: WorkoutSessionRepository,
) {
    suspend operator fun invoke(sessionId: String, exerciseOrder: Int, notes: String?): AppResult<WorkoutSession> =
        repository.updateExerciseNotes(sessionId, exerciseOrder, notes)
}
