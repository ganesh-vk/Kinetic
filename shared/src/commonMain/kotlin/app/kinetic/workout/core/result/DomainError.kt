package app.kinetic.workout.core.result

sealed interface DomainError {
    data object StorageError : DomainError

    sealed interface UserError : DomainError {
        data object NotFound : UserError

        data object AlreadyExists : UserError

        data object InvalidName : UserError

        data object InvalidPreferences : UserError
    }

    sealed interface ExerciseError : DomainError {
        data object NotFound : ExerciseError

        data object AlreadyExists : ExerciseError

        data object InvalidName : ExerciseError

        data object IncompatibleTrackingType : ExerciseError
    }

    sealed interface TemplateError : DomainError {
        data object NotFound : TemplateError

        data object AlreadyExists : TemplateError

        data object InvalidName : TemplateError

        data object NoExercises : TemplateError

        data object ExerciseConflict : TemplateError
    }

    sealed interface SessionError : DomainError {
        data object NotFound : SessionError

        data object AlreadyActive : SessionError

        data object AlreadyExists : SessionError

        data object AlreadyCompleted : SessionError

        data object InvalidWeight : SessionError

        data object InvalidReps : SessionError

        data object InvalidDuration : SessionError

        data object NoSetsLogged : SessionError

        data object VersionConflict : SessionError

        data object ImportFailed : SessionError

        data object InvalidExerciseOrder : SessionError

        data object InvalidTime : SessionError
    }

    sealed interface PlanError : DomainError {
        data object NotFound : PlanError

        data object VersionConflict : PlanError

        data object AlreadyExists : PlanError

        data object InvalidName : PlanError

        data object InvalidDays : PlanError

        data object TooManyDays : PlanError

        data object UnsupportedShare : PlanError

        data object InvalidShare : PlanError

        data object ShareExportFailed : PlanError

        data object ShareImportFailed : PlanError

        data object ShareConflict : PlanError
    }

    sealed interface BodyweightError : DomainError {
        data object NotFound : BodyweightError

        data object InvalidWeight : BodyweightError
    }

    sealed interface MeasurementError : DomainError {
        data object NotFound : MeasurementError

        data object InvalidDefinition : MeasurementError

        data object DuplicateDefinition : MeasurementError

        data object BuiltInDefinition : MeasurementError

        data object InvalidCheckIn : MeasurementError
    }

    sealed interface DataError : DomainError {
        data object ClearFailed : DataError

        data object BackupFailed : DataError

        data object UnsupportedBackup : DataError

        data object InvalidBackup : DataError

        data object RestoreFailed : DataError
    }
}
