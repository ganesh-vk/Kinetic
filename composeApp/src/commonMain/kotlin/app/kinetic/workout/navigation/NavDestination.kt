package app.kinetic.workout.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed class NavDestination {
    @Serializable
    data object Home : NavDestination()
    @Serializable
    data object Workout : NavDestination()
    @Serializable
    data object Data : NavDestination()
    @Serializable
    data object MonthlyReport : NavDestination()
    @Serializable
    data object Settings : NavDestination()
    @Serializable
    data object RestTimerSettings : NavDestination()
    @Serializable
    class PlanEditor(val planId: String? = null) : NavDestination()
    @Serializable
    class HistoricWorkout(val sessionId: String? = null) : NavDestination()
    @Serializable
    class HistoricExerciseReorder(val sessionId: String? = null) : NavDestination()
    @Serializable
    data object ActiveWorkout : NavDestination()
    @Serializable
    data object ActiveExerciseReorder : NavDestination()
    @Serializable
    class ExerciseStats(val exerciseId: String) : NavDestination()
    @Serializable
    class WorkoutSummary(val sessionId: String) : NavDestination()
    @Serializable
    class TemplateEditor(
        val templateId: String? = null,
        val attachToDay: Int? = null,
    ) : NavDestination()
    @Serializable
    class TemplateExerciseReorder(val templateId: String? = null) : NavDestination()
    @Serializable
    data object Bodyweight : NavDestination()
    @Serializable
    data object ImportExerciseCleanup : NavDestination()
    @Serializable
    data object AssistantChat : NavDestination()
    @Serializable
    data object AssistantModels : NavDestination()
    @Serializable
    data object AssistantHistory : NavDestination()
}

