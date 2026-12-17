package app.kinetic.workout.application

import app.kinetic.workout.application.PlannedWorkout
import app.kinetic.workout.domain.model.preferences.PlanAdherenceEvent
import app.kinetic.workout.domain.model.preferences.originalOccurrenceDate
import app.kinetic.workout.domain.model.preferences.withPlanAdherenceEvent
import kotlinx.datetime.LocalDate
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.usecase.UserUseCases
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Persists adherence and plan advancement after a successful session completion.
 * A failed preference write retains the pending association so it can be recovered.
 */
class WorkoutCompletionWorkflow(
    private val userUseCases: UserUseCases,
    private val progressionCoordinator: WorkoutProgressionCoordinator,
    private val timeZone: () -> TimeZone,
) {
    suspend fun record(completedSession: WorkoutSession, generation: Long): AppResult<*> {
        val plannedWorkout = progressionCoordinator.peek(completedSession.sessionId)
            ?: loadPendingWorkout(completedSession.sessionId)
        val result = persistCompletionEvent(completedSession, plannedWorkout, generation)
        if (result !is AppResult.Error) progressionCoordinator.clear(completedSession.sessionId)
        return result
    }

    private suspend fun persistCompletionEvent(
        completedSession: WorkoutSession,
        plannedWorkout: PlannedWorkout?,
        generation: Long,
    ): AppResult<*> {
        val completedAt = completedSession.endedAt ?: completedSession.startedAt
        val completedDate = completedSession.startedAt.toLocalDateTime(timeZone()).date
        return userUseCases.updatePreferences(
            { preferences ->
                val event = plannedWorkout?.let { planned ->
                    val scheduledDate = planned.scheduledDate ?: completedDate
                    PlanAdherenceEvent.plannedCompletion(
                        sessionId = completedSession.sessionId,
                        planId = planned.planId,
                        planDayIndex = planned.dayIndex,
                        date = completedDate,
                        occurrenceDate = preferences.workout.originalOccurrenceDate(
                            planId = planned.planId,
                            planDayIndex = planned.dayIndex,
                            scheduledDate = scheduledDate,
                        ),
                        recordedAtEpochMillis = completedAt.toEpochMilliseconds(),
                    )
                } ?: PlanAdherenceEvent.manualCompletion(
                    sessionId = completedSession.sessionId,
                    date = completedDate,
                    recordedAtEpochMillis = completedAt.toEpochMilliseconds(),
                )
                val updatedWorkout = plannedWorkout?.let {
                    preferences.workout.completePlannedWorkout(it)
                } ?: preferences.workout
                preferences.copy(
                    workout = updatedWorkout.withPlanAdherenceEvent(event),
                )
            },
            generation,
        )
    }

    private fun app.kinetic.workout.domain.model.preferences.WorkoutPreferences.completePlannedWorkout(
        plannedWorkout: PlannedWorkout,
    ) = copy(
        lastCompletedPlanDayIndex = plannedWorkout.dayIndex,
        lastCompletedPlanId = plannedWorkout.planId,
        pendingSessionId = null,
        pendingPlanDayIndex = null,
        pendingPlanId = null,
        upNextPlanDayIndices = upNextPlanDayIndices - plannedWorkout.planId,
        upNextDates = upNextDates - plannedWorkout.planId,
    )

    private suspend fun loadPendingWorkout(sessionId: String): PlannedWorkout? {
        return when (val result = userUseCases.getUser()) {
            is AppResult.Success -> {
                val preferences = result.data.preferences.workout
                val planId = preferences.pendingPlanId
                val dayIndex = preferences.pendingPlanDayIndex
                if (preferences.pendingSessionId == sessionId && planId != null && dayIndex != null) {
                    PlannedWorkout(
                        planId = planId,
                        dayIndex = dayIndex,
                        scheduledDate = preferences.upNextDates[planId]
                            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    )
                } else {
                    null
                }
            }
            is AppResult.Error -> null
        }
    }

}
