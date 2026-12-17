package app.kinetic.workout.domain.usecase

import app.kinetic.workout.domain.usecase.bodyweight.DeleteBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.GetBodyweightHistoryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.LogBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.appdata.ExportAppBackupUseCase
import app.kinetic.workout.domain.usecase.appdata.RestoreAppBackupUseCase
import app.kinetic.workout.domain.usecase.exercise.CreateExerciseUseCase
import app.kinetic.workout.domain.usecase.exercise.GetAllExercisesUseCase
import app.kinetic.workout.domain.usecase.exercise.GetExerciseByIdUseCase
import app.kinetic.workout.domain.usecase.exercise.SearchExercisesUseCase
import app.kinetic.workout.domain.usecase.plan.CreatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.DeletePlanUseCase
import app.kinetic.workout.domain.usecase.plan.GetAllPlansUseCase
import app.kinetic.workout.domain.usecase.plan.GetPlanByIdUseCase
import app.kinetic.workout.domain.usecase.plan.UpdatePlanUseCase
import app.kinetic.workout.domain.usecase.session.CompleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.DeleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetSessionByIdUseCase
import app.kinetic.workout.domain.usecase.session.GetHistoryUseCase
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
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase

class UserUseCases(
    val getUser: GetUserUseCase,
    val observeUser: ObserveUserUseCase,
    val saveUser: SaveUserUseCase,
    val updatePreferences: UpdatePreferencesUseCase,
)

class ExerciseUseCases(
    val getAll: GetAllExercisesUseCase,
    val getById: GetExerciseByIdUseCase,
    val search: SearchExercisesUseCase,
    val create: CreateExerciseUseCase,
)

class TemplateUseCases(
    val getAll: GetAllTemplatesUseCase,
    val getById: GetTemplateByIdUseCase,
    val create: CreateTemplateUseCase,
    val update: UpdateTemplateUseCase,
    val delete: DeleteTemplateUseCase,
)

class SessionUseCases(
    val start: StartSessionUseCase,
    val logSet: LogSetUseCase,
    val complete: CompleteSessionUseCase,
    val getActive: GetActiveSessionUseCase,
    val getById: GetSessionByIdUseCase,
    val observeActive: ObserveActiveSessionUseCase,
    val getHistory: GetHistoryUseCase,
    val delete: DeleteSessionUseCase,
    val updateNotes: UpdateExerciseNotesUseCase,
    val update: UpdateSessionUseCase,
) {
    fun getHistoryForExercise(exerciseId: String) = getHistory.forExercise(exerciseId)
}

class PlanUseCases(
    val getAll: GetAllPlansUseCase,
    val getById: GetPlanByIdUseCase,
    val create: CreatePlanUseCase,
    val update: UpdatePlanUseCase,
    val delete: DeletePlanUseCase,
)

class BodyweightUseCases(
    val logEntry: LogBodyweightEntryUseCase,
    val getHistory: GetBodyweightHistoryUseCase,
    val deleteEntry: DeleteBodyweightEntryUseCase,
)

class AppBackupUseCases(
    val export: ExportAppBackupUseCase,
    val restore: RestoreAppBackupUseCase,
)
