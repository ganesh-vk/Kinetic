package app.kinetic.workout.application

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.usecase.UserUseCases

/**
 * Keeps saved progress on the same workouts after a plan's days were added, removed or reordered. [origins] holds the
 * old index of each day in its new order, or null for an added day; an empty list means the plan was deleted.
 */
suspend fun UserUseCases.movePlanProgress(
    planId: String,
    origins: List<Int?>,
    progressionCoordinator: WorkoutProgressionCoordinator,
    generation: Long,
): AppResult<User> {
    var pendingSessionId: String? = null
    val result = updatePreferences(
        { preferences ->
            val workout = preferences.workout
            pendingSessionId = workout.pendingSessionId.takeIf { workout.pendingPlanId == planId }
            preferences.copy(workout = workout.withMovedPlanDays(planId, origins))
        },
        generation,
    )
    val sessionId = pendingSessionId
    if (result is AppResult.Success && sessionId != null) {
        val dayIndex = result.data.preferences.workout.pendingPlanDayIndex
        if (dayIndex == null) {
            progressionCoordinator.clear(sessionId)
        } else {
            progressionCoordinator.register(sessionId, PlannedWorkout(planId, dayIndex))
        }
    }
    return result
}

/**
 * Indices follow their workout. When it was removed, the last completed index falls back to the workout before it and
 * Up next moves on to the one after it, wrapping round.
 */
internal fun WorkoutPreferences.withMovedPlanDays(planId: String, origins: List<Int?>): WorkoutPreferences {
    val kept = origins.filterNotNull().sorted()
    val lastCompleted = if (lastCompletedPlanId == planId) {
        lastCompletedPlanDayIndex?.let { old -> kept.lastOrNull { it <= old } }?.let(origins::indexOf)
    } else {
        lastCompletedPlanDayIndex
    }
    val upNext = upNextPlanDayIndices[planId]
        ?.let { old -> kept.firstOrNull { it >= old } ?: kept.firstOrNull() }
        ?.let(origins::indexOf)
    val pending = if (pendingPlanId == planId) {
        pendingPlanDayIndex?.takeIf { it in kept }?.let(origins::indexOf)
    } else {
        pendingPlanDayIndex
    }
    val removesPending = pendingPlanId == planId && pendingPlanDayIndex != null && pending == null
    val weekdays = planDayWeekdays[planId]?.filterIndexed { index, _ -> index in kept }
    return copy(
        lastCompletedPlanDayIndex = lastCompleted,
        pendingSessionId = pendingSessionId.takeUnless { removesPending },
        pendingPlanDayIndex = pending,
        pendingPlanId = pendingPlanId.takeUnless { removesPending },
        planDayWeekdays = if (weekdays.isNullOrEmpty()) planDayWeekdays - planId else planDayWeekdays + (planId to weekdays),
        upNextPlanDayIndices = if (upNext == null) upNextPlanDayIndices - planId else upNextPlanDayIndices + (planId to upNext),
        upNextDates = if (upNextPlanDayIndices[planId] in kept) upNextDates else upNextDates - planId,
    )
}
