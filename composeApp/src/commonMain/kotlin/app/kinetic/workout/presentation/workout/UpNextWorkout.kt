package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences

data class UpNextWorkout(
    val planId: String,
    val planName: String,
    val dayIndex: Int,
    val day: WorkoutPlanDay,
)

/** The workout after a skip when one is stored, otherwise the one after the last completed, wrapping round. */
internal fun upNextWorkout(plan: WorkoutPlan?, preferences: WorkoutPreferences?): UpNextWorkout? {
    if (plan == null || preferences == null) return null
    val routineIndices = plan.days.indices.filter { plan.days[it].template != null }
    if (routineIndices.isEmpty()) return null

    val lastCompletedIndex = preferences.lastCompletedPlanDayIndex
        ?.takeIf { preferences.lastCompletedPlanId == plan.id }
    val dayIndex = preferences.upNextPlanDayIndices[plan.id]
        ?.takeIf { it in routineIndices }
        ?: nextRoutineIndex(routineIndices, lastCompletedIndex)
    return UpNextWorkout(plan.id, plan.name, dayIndex, plan.days[dayIndex])
}

internal fun nextRoutineIndex(routineIndices: List<Int>, currentIndex: Int?): Int {
    return routineIndices.firstOrNull { currentIndex == null || it > currentIndex }
        ?: routineIndices.first()
}
