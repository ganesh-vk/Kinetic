package app.kinetic.workout.application

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlinx.datetime.TimeZone

data class PreparedHevyImport(
    internal val sessions: List<WorkoutSession>,
    internal val templates: List<WorkoutTemplate>,
    val workoutCount: Int,
    val duplicateWorkoutCount: Int,
    val exerciseCount: Int,
    val setCount: Int,
    val customExerciseCount: Int,
    val skippedRowCount: Int,
    val warnings: List<String>,
)

data class HevyImportResult(
    val importedWorkoutCount: Int,
    val duplicateWorkoutCount: Int,
    val customExerciseCount: Int,
    val skippedRowCount: Int,
    val warnings: List<String>,
)

/** Preview and apply workout transfers without exposing parser or storage implementations. */
interface WorkoutImportService {
    suspend fun exportCompletedWorkouts(timeZone: TimeZone = TimeZone.currentSystemDefault()): String
    suspend fun prepare(csv: String, timeZone: TimeZone = TimeZone.currentSystemDefault()): PreparedHevyImport
    suspend fun import(prepared: PreparedHevyImport): AppResult<HevyImportResult>
}
