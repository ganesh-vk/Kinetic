package app.kinetic.workout.di

import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.AppBackupUseCases
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.bodyweight.DeleteBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.GetBodyweightHistoryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.LogBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.exercise.CreateExerciseUseCase
import app.kinetic.workout.domain.usecase.exercise.GetAllExercisesUseCase
import app.kinetic.workout.domain.usecase.exercise.GetExerciseByIdUseCase
import app.kinetic.workout.domain.usecase.exercise.SearchExercisesUseCase
import app.kinetic.workout.domain.usecase.measurement.ArchiveMeasurementDefinitionUseCase
import app.kinetic.workout.domain.usecase.measurement.CreateMeasurementDefinitionUseCase
import app.kinetic.workout.domain.usecase.measurement.DeleteMeasurementCheckInUseCase
import app.kinetic.workout.domain.usecase.measurement.MeasurementUseCases
import app.kinetic.workout.domain.usecase.measurement.ObserveMeasurementsUseCase
import app.kinetic.workout.domain.usecase.measurement.SaveMeasurementCheckInUseCase
import app.kinetic.workout.domain.usecase.plan.CreatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.DeletePlanUseCase
import app.kinetic.workout.domain.usecase.plan.GetAllPlansUseCase
import app.kinetic.workout.domain.usecase.plan.GetPlanByIdUseCase
import app.kinetic.workout.domain.usecase.plan.UpdatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.ExportPlanUseCase
import app.kinetic.workout.domain.usecase.plan.PreviewPlanImportUseCase
import app.kinetic.workout.domain.usecase.plan.ImportPlanUseCase
import app.kinetic.workout.domain.usecase.plan.PlanTransferUseCases
import app.kinetic.workout.domain.usecase.session.CompleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.DeleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetHistoryUseCase
import app.kinetic.workout.domain.usecase.session.GetSessionByIdUseCase
import app.kinetic.workout.domain.usecase.session.LogSetUseCase
import app.kinetic.workout.domain.usecase.session.ObserveActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.StartSessionUseCase
import app.kinetic.workout.domain.usecase.session.UpdateExerciseNotesUseCase
import app.kinetic.workout.domain.usecase.session.UpdateSessionUseCase
import app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import app.kinetic.workout.domain.usecase.appdata.ClearAllAppDataUseCase
import app.kinetic.workout.domain.usecase.appdata.ExportAppBackupUseCase
import app.kinetic.workout.domain.usecase.appdata.RestoreAppBackupUseCase
import org.koin.dsl.module

val useCaseModule = module {
    single { ClearAllAppDataUseCase(get(), get()) }
    single { ExportAppBackupUseCase(get()) }
    single { RestoreAppBackupUseCase(get()) }
    single { AppBackupUseCases(get(), get()) }

    single { GetUserUseCase(get()) }
    single { ObserveUserUseCase(get()) }
    single { SaveUserUseCase(get()) }
    single { UpdatePreferencesUseCase(get()) }
    single { UserUseCases(get(), get(), get(), get()) }

    single { GetAllExercisesUseCase(get()) }
    single { GetExerciseByIdUseCase(get()) }
    single { SearchExercisesUseCase(get()) }
    single { CreateExerciseUseCase(get()) }
    single { ExerciseUseCases(get(), get(), get(), get()) }

    single { GetAllTemplatesUseCase(get()) }
    single { GetTemplateByIdUseCase(get()) }
    single { CreateTemplateUseCase(get()) }
    single { UpdateTemplateUseCase(get()) }
    single { DeleteTemplateUseCase(get()) }
    single { TemplateUseCases(get(), get(), get(), get(), get()) }

    single { StartSessionUseCase(get()) }
    single { LogSetUseCase(get()) }
    single { CompleteSessionUseCase(get()) }
    single { GetActiveSessionUseCase(get()) }
    single { GetSessionByIdUseCase(get()) }
    single { ObserveActiveSessionUseCase(get()) }
    single { GetHistoryUseCase(get()) }
    single { DeleteSessionUseCase(get()) }
    single { UpdateExerciseNotesUseCase(get()) }
    single { UpdateSessionUseCase(get()) }
    single { SessionUseCases(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }

    single { GetAllPlansUseCase(get()) }
    single { GetPlanByIdUseCase(get()) }
    single { CreatePlanUseCase(get()) }
    single { UpdatePlanUseCase(get()) }
    single { DeletePlanUseCase(get()) }
    single { PlanUseCases(get(), get(), get(), get(), get()) }
    single { ExportPlanUseCase(get()) }
    single { PreviewPlanImportUseCase(get()) }
    single { ImportPlanUseCase(get()) }
    single { PlanTransferUseCases(get(), get(), get()) }

    single { LogBodyweightEntryUseCase(get()) }
    single { GetBodyweightHistoryUseCase(get()) }
    single { DeleteBodyweightEntryUseCase(get()) }
    single { BodyweightUseCases(get(), get(), get()) }

    single { ObserveMeasurementsUseCase(get()) }
    single { CreateMeasurementDefinitionUseCase(get()) }
    single { ArchiveMeasurementDefinitionUseCase(get()) }
    single { SaveMeasurementCheckInUseCase(get()) }
    single { DeleteMeasurementCheckInUseCase(get()) }
    single { MeasurementUseCases(get(), get(), get(), get(), get()) }
}
