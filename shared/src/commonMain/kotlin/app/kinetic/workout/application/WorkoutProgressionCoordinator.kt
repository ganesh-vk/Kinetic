package app.kinetic.workout.application

data class PlannedWorkout(
    val planId: String,
    val dayIndex: Int,
)

/** Keeps the planned workout associated with an in-progress session until it completes. */
class WorkoutProgressionCoordinator {
    private val pendingWorkouts = mutableMapOf<String, PlannedWorkout>()

    fun register(sessionId: String, plannedWorkout: PlannedWorkout) {
        pendingWorkouts[sessionId] = plannedWorkout
    }

    fun peek(sessionId: String): PlannedWorkout? = pendingWorkouts[sessionId]

    fun clear(sessionId: String) {
        pendingWorkouts.remove(sessionId)
    }
}
