package app.kinetic.workout.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import app.kinetic.workout.data.local.entity.AnalyticsCacheEntity
import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.MeasurementCheckInEntity
import app.kinetic.workout.data.local.entity.MeasurementDefinitionEntity
import app.kinetic.workout.data.local.entity.MeasurementValueEntity
import app.kinetic.workout.data.local.entity.PlanDayEntity
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.UserEntity
import app.kinetic.workout.data.local.entity.WorkoutPlanEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity

@Dao
@Suppress("TooManyFunctions")
interface AppDataDao {
    @Query("SELECT * FROM users ORDER BY id")
    suspend fun getAllUsers(): List<UserEntity>

    @Query("SELECT * FROM exercises ORDER BY id")
    suspend fun getAllExercises(): List<ExerciseEntity>

    @Query("SELECT * FROM workout_templates ORDER BY id")
    suspend fun getAllTemplates(): List<WorkoutTemplateEntity>

    @Query("SELECT * FROM template_exercises ORDER BY id")
    suspend fun getAllTemplateExercises(): List<TemplateExerciseEntity>

    @Query("SELECT * FROM template_set_targets ORDER BY id")
    suspend fun getAllTemplateSetTargets(): List<TemplateSetTargetEntity>

    @Query("SELECT * FROM bodyweight_entries ORDER BY id")
    suspend fun getAllBodyweightEntries(): List<BodyweightEntryEntity>

    @Query("SELECT * FROM measurement_definitions ORDER BY id")
    suspend fun getAllMeasurementDefinitions(): List<MeasurementDefinitionEntity>

    @Query("SELECT * FROM measurement_check_ins ORDER BY id")
    suspend fun getAllMeasurementCheckIns(): List<MeasurementCheckInEntity>

    @Query("SELECT * FROM measurement_values ORDER BY check_in_id, definition_id")
    suspend fun getAllMeasurementValues(): List<MeasurementValueEntity>

    @Query("SELECT * FROM workout_plans ORDER BY id")
    suspend fun getAllPlans(): List<WorkoutPlanEntity>

    @Query("SELECT * FROM plan_days ORDER BY id")
    suspend fun getAllPlanDays(): List<PlanDayEntity>

    @Query("SELECT * FROM workout_sessions ORDER BY row_id")
    suspend fun getAllWorkoutSessions(): List<WorkoutSessionEntity>

    @Query("SELECT * FROM session_exercises ORDER BY id")
    suspend fun getAllSessionExercises(): List<SessionExerciseEntity>

    @Query("SELECT * FROM session_planned_set_targets ORDER BY id")
    suspend fun getAllSessionPlannedSetTargets(): List<SessionPlannedSetTargetEntity>

    @Query("SELECT * FROM recorded_sets ORDER BY id")
    suspend fun getAllRecordedSets(): List<RecordedSetEntity>

    @Query("SELECT * FROM session_summaries ORDER BY session_id")
    suspend fun getAllSessionSummaries(): List<SessionSummaryEntity>

    @Query("SELECT * FROM analytics_cache ORDER BY cache_key")
    suspend fun getAllAnalyticsCache(): List<AnalyticsCacheEntity>

    @Insert
    suspend fun insertUsers(values: List<UserEntity>)

    @Insert
    suspend fun insertExercises(values: List<ExerciseEntity>)

    @Insert
    suspend fun insertTemplates(values: List<WorkoutTemplateEntity>)

    @Insert
    suspend fun insertTemplateExercises(values: List<TemplateExerciseEntity>)

    @Insert
    suspend fun insertTemplateSetTargets(values: List<TemplateSetTargetEntity>)

    @Insert
    suspend fun insertBodyweightEntries(values: List<BodyweightEntryEntity>)

    @Insert
    suspend fun insertMeasurementDefinitions(values: List<MeasurementDefinitionEntity>)

    @Insert
    suspend fun insertMeasurementCheckIns(values: List<MeasurementCheckInEntity>)

    @Insert
    suspend fun insertMeasurementValues(values: List<MeasurementValueEntity>)

    @Insert
    suspend fun insertPlans(values: List<WorkoutPlanEntity>)

    @Insert
    suspend fun insertPlanDays(values: List<PlanDayEntity>)

    @Insert
    suspend fun insertWorkoutSessions(values: List<WorkoutSessionEntity>)

    @Insert
    suspend fun insertSessionExercises(values: List<SessionExerciseEntity>)

    @Insert
    suspend fun insertSessionPlannedSetTargets(values: List<SessionPlannedSetTargetEntity>)

    @Insert
    suspend fun insertRecordedSets(values: List<RecordedSetEntity>)

    @Insert
    suspend fun insertSessionSummaries(values: List<SessionSummaryEntity>)

    @Insert
    suspend fun insertAnalyticsCache(values: List<AnalyticsCacheEntity>)

    @Query("DELETE FROM recorded_sets")
    suspend fun deleteAllRecordedSets()

    @Query("DELETE FROM session_planned_set_targets")
    suspend fun deleteAllSessionPlannedSetTargets()

    @Query("DELETE FROM session_exercises")
    suspend fun deleteAllSessionExercises()

    @Query("DELETE FROM session_summaries")
    suspend fun deleteAllSessionSummaries()

    @Query("DELETE FROM workout_sessions")
    suspend fun deleteAllWorkoutSessions()

    @Query("DELETE FROM template_set_targets")
    suspend fun deleteAllTemplateSetTargets()

    @Query("DELETE FROM template_exercises")
    suspend fun deleteAllTemplateExercises()

    @Query("DELETE FROM plan_days")
    suspend fun deleteAllPlanDays()

    @Query("DELETE FROM workout_plans")
    suspend fun deleteAllPlans()

    @Query("DELETE FROM workout_templates")
    suspend fun deleteAllTemplates()

    @Query("DELETE FROM bodyweight_entries")
    suspend fun deleteAllBodyweightEntries()

    @Query("DELETE FROM measurement_values")
    suspend fun deleteAllMeasurementValues()

    @Query("DELETE FROM measurement_check_ins")
    suspend fun deleteAllMeasurementCheckIns()

    @Query("DELETE FROM measurement_definitions")
    suspend fun deleteAllMeasurementDefinitions()

    @Query("DELETE FROM analytics_cache")
    suspend fun deleteAnalyticsCache()

    @Query("DELETE FROM exercises")
    suspend fun deleteAllExercises()

    @Query("DELETE FROM users")
    suspend fun deleteAllUsers()
}
