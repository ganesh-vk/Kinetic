package app.kinetic.workout.navigation

import app.kinetic.workout.presentation.assistant.AssistantChatScreenModel
import app.kinetic.workout.presentation.assistant.AssistantSettingsScreenModel
import app.kinetic.workout.presentation.bodyweight.BodyweightScreenModel
import app.kinetic.workout.presentation.data.DataScreenModel
import app.kinetic.workout.presentation.exercise.ExerciseStatsScreenModel
import app.kinetic.workout.presentation.exercise.ImportExerciseCleanupScreenModel
import app.kinetic.workout.presentation.history.HistoricWorkoutEditorScreenModel
import app.kinetic.workout.presentation.home.HomeScreenModel
import app.kinetic.workout.presentation.plan.PlanEditorScreenModel
import app.kinetic.workout.presentation.settings.SettingsScreenModel
import app.kinetic.workout.presentation.template.TemplateEditorScreenModel
import app.kinetic.workout.presentation.workout.ActiveWorkoutScreenModel
import app.kinetic.workout.presentation.workout.WorkoutScreenModel
import app.kinetic.workout.presentation.workout.WorkoutSummaryScreenModel
import cafe.adriel.voyager.core.model.ScreenModel
import org.koin.core.Koin

internal class EntryScreenModelStore(private val koin: Koin) {
    private val models = mutableMapOf<NavDestination, ScreenModel>()

    fun ensure(destination: NavDestination) {
        if (destination in models || destination.usesSharedScreenModel()) return
        val model: ScreenModel = when (destination) {
            NavDestination.Home -> koin.get<HomeScreenModel>()
            NavDestination.Workout -> koin.get<WorkoutScreenModel>()
            NavDestination.Data -> koin.get<DataScreenModel>()
            NavDestination.Settings -> koin.get<SettingsScreenModel>()
            is NavDestination.PlanEditor -> koin.get<PlanEditorScreenModel>()
            is NavDestination.HistoricWorkout -> koin.get<HistoricWorkoutEditorScreenModel>()
            is NavDestination.ExerciseStats -> koin.get<ExerciseStatsScreenModel>()
            is NavDestination.WorkoutSummary -> koin.get<WorkoutSummaryScreenModel>()
            is NavDestination.TemplateEditor -> koin.get<TemplateEditorScreenModel>()
            NavDestination.Bodyweight -> koin.get<BodyweightScreenModel>()
            NavDestination.ImportExerciseCleanup -> koin.get<ImportExerciseCleanupScreenModel>()
            NavDestination.AssistantChat -> koin.get<AssistantChatScreenModel>()
            NavDestination.AssistantModels -> koin.get<AssistantSettingsScreenModel>()
            else -> return
        }
        models[destination] = model
    }

    private fun NavDestination.usesSharedScreenModel(): Boolean = when (this) {
        NavDestination.ActiveWorkout,
        NavDestination.ActiveExerciseReorder,
        is NavDestination.HistoricExerciseReorder,
        is NavDestination.TemplateExerciseReorder,
        NavDestination.MonthlyReport,
        NavDestination.RestTimerSettings,
        NavDestination.AssistantHistory,
        -> true
        else -> false
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : ScreenModel> get(destination: NavDestination): T = when (destination) {
        is NavDestination.HistoricExerciseReorder -> {
            models.entries.lastOrNull { (key, _) ->
                key is NavDestination.HistoricWorkout && key.sessionId == destination.sessionId
            }?.value?.let { it as T }
                ?: error("No matching historic workout editor for reorder destination")
        }
        is NavDestination.TemplateExerciseReorder -> {
            models.entries.lastOrNull { (key, _) ->
                key is NavDestination.TemplateEditor && key.templateId == destination.templateId
            }?.value?.let { it as T }
                ?: error("No matching template editor for reorder destination")
        }
        NavDestination.AssistantHistory -> models.getValue(NavDestination.AssistantChat) as T
        else -> models.getValue(destination) as T
    }

    fun disposeExcept(liveEntries: Set<NavDestination>) {
        models.keys.filter { it !in liveEntries }.forEach { key -> models.remove(key)?.onDispose() }
    }

    fun disposeAll() {
        models.values.forEach(ScreenModel::onDispose)
        models.clear()
    }
}

