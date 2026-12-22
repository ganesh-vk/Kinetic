package app.kinetic.workout.di

import app.kinetic.workout.presentation.workout.WorkoutScreenModel
import app.kinetic.workout.presentation.history.HistoricWorkoutEditorScreenModel
import app.kinetic.workout.presentation.home.HomeScreenModel
import app.kinetic.workout.presentation.plan.PlanEditorScreenModel
import app.kinetic.workout.presentation.settings.SettingsScreenModel
import app.kinetic.workout.presentation.workout.ActiveWorkoutScreenModel
import app.kinetic.workout.presentation.data.DataScreenModel
import app.kinetic.workout.presentation.exercise.ExerciseStatsScreenModel
import app.kinetic.workout.presentation.workout.WorkoutSummaryScreenModel
import app.kinetic.workout.presentation.template.TemplateEditorScreenModel
import app.kinetic.workout.presentation.bodyweight.BodyweightScreenModel
import app.kinetic.workout.presentation.exercise.ImportExerciseCleanupScreenModel
import app.kinetic.workout.presentation.assistant.AssistantChatScreenModel
import app.kinetic.workout.presentation.assistant.AssistantChatSession
import app.kinetic.workout.presentation.assistant.AssistantSettingsScreenModel
import app.kinetic.workout.presentation.assistant.VisualActions
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.domain.usecase.appdata.ClearAllAppDataUseCase
import app.kinetic.workout.timer.TimerServiceManager
import app.kinetic.workout.ui.theme.ThemeStateHolder
import org.koin.dsl.module

val presentationModule = module {
    single { ThemeStateHolder(userUseCases = get()) }

    factory {
        WorkoutScreenModel(
            planUseCases = get(),
            sessionUseCases = get(),
            userUseCases = get(),
            templateUseCases = get(),
            writeCoordinator = get(),
            progressionCoordinator = get(),
            templateTransferRepository = get(),
            planTransferUseCases = get(),
        )
    }
    factory {
        ActiveWorkoutScreenModel(
            sessionRepository = get(),
            exerciseRepository = get(),
            timerServiceManager = get(),
            userUseCases = get(),
            writeCoordinator = get(),
            progressionCoordinator = get(),
            templateUseCases = get(),
            planUseCases = get(),
        )
    }
    factory { HomeScreenModel(sessionUseCases = get(), userUseCases = get()) }
    factory {
        DataScreenModel(
            sessionUseCases = get(),
            userUseCases = get(),
            analyticsCacheRepository = get(),
            bodyweightUseCases = get(),
            measurementUseCases = get(),
            writeCoordinator = get<UserDataWriteCoordinator>(),
        )
    }
    factory {
        SettingsScreenModel(
            userUseCases = get(),
            hevyImporter = get(),
            clearAllAppDataUseCase = get<ClearAllAppDataUseCase>(),
            appBackupUseCases = get(),
            timerServiceManager = get(),
            workoutReminderScheduler = get(),
            writeCoordinator = get(),
            bodyweightUseCases = get(),
        )
    }
    factory {
        PlanEditorScreenModel(
            planUseCases = get(),
            templateUseCases = get(),
            planTransferUseCases = get(),
            userUseCases = get(),
            progressionCoordinator = get(),
            writeCoordinator = get(),
        )
    }
    factory {
        HistoricWorkoutEditorScreenModel(
            sessionUseCases = get(),
            sessionRepository = get(),
            exerciseRepository = get(),
            userUseCases = get(),
            templateUseCases = get(),
        )
    }
    factory { ExerciseStatsScreenModel(sessionUseCases = get(), exerciseRepository = get(), userUseCases = get()) }
    factory {
        WorkoutSummaryScreenModel(sessionUseCases = get(), templateUseCases = get(), userUseCases = get(), planUseCases = get())
    }
    factory { TemplateEditorScreenModel(templateUseCases = get(), exerciseUseCases = get(), userUseCases = get()) }
    factory { BodyweightScreenModel(bodyweightUseCases = get(), userUseCases = get(), measurementUseCases = get()) }
    factory { ImportExerciseCleanupScreenModel(exerciseRepository = get()) }
    factory { AssistantSettingsScreenModel(settings = get()) }
    single { AssistantChatSession(agent = get(), settings = get(), conversations = get()) }
    factory { AssistantChatScreenModel(session = get()) }
    single { VisualActions(templates = get(), plans = get(), sessions = get(), writeCoordinator = get()) }
}
