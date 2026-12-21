package app.kinetic.workout.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.kinetic.workout.data.local.entity.PlanDayEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutPlanEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant

@Dao
interface WorkoutPlanDao {
    @Transaction
    @Query("SELECT * FROM workout_plans ORDER BY created_at DESC")
    fun getAllPlans(): Flow<List<PlanReadGraph>>

    @Query("SELECT * FROM workout_plans WHERE id = :id")
    suspend fun getPlanById(id: String): WorkoutPlanEntity?

    @Transaction
    @Query("SELECT * FROM workout_plans WHERE id = :id")
    suspend fun getPlanGraphById(id: String): PlanReadGraph?

    @Query("SELECT * FROM workout_plans WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun getPlanByName(name: String): WorkoutPlanEntity?

    @Query("SELECT * FROM plan_days WHERE plan_id = :planId ORDER BY day_number ASC")
    suspend fun getDaysForPlan(planId: String): List<PlanDayEntity>

    @Transaction
    suspend fun insertPlanWithDays(plan: WorkoutPlanEntity, days: List<PlanDayEntity>) {
        insertPlan(plan)
        insertDays(days)
    }

    @Transaction
    suspend fun insertPlanWithNewTemplates(
        plan: WorkoutPlanEntity,
        days: List<PlanDayEntity>,
        templates: List<WorkoutTemplateEntity>,
        exercises: List<TemplateExerciseEntity>,
        setTargets: List<TemplateSetTargetEntity>,
    ) {
        insertNewTemplates(templates)
        insertNewTemplateExercises(exercises)
        insertNewTemplateSetTargets(setTargets)
        insertPlanWithDays(plan, days)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNewTemplates(templates: List<WorkoutTemplateEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNewTemplateExercises(exercises: List<TemplateExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNewTemplateSetTargets(setTargets: List<TemplateSetTargetEntity>)

    @Transaction
    suspend fun updatePlanWithDays(plan: WorkoutPlanEntity, days: List<PlanDayEntity>): Boolean {
        if (updatePlan(
                id = plan.id,
                name = plan.name,
                description = plan.description,
                durationWeeks = plan.durationWeeks,
                blockStartedOn = plan.blockStartedOn,
                deloadWeeksJson = plan.deloadWeeksJson,
                archivedAt = plan.archivedAt,
                updatedAt = plan.updatedAt,
                version = plan.version,
            ) != 1
        ) {
            return false
        }
        deleteDaysForPlan(plan.id)
        insertDays(days)
        return true
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlan(plan: WorkoutPlanEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDays(days: List<PlanDayEntity>)

    @Query("DELETE FROM plan_days WHERE plan_id = :planId")
    suspend fun deleteDaysForPlan(planId: String)

    @Query(
        "UPDATE workout_plans SET name = :name, description = :description, duration_weeks = :durationWeeks, " +
            "block_started_on = :blockStartedOn, deload_weeks_json = :deloadWeeksJson, archived_at = :archivedAt, " +
            "updated_at = :updatedAt, version = :version WHERE id = :id AND version = :version - 1",
    )
    @Suppress("LongParameterList")
    suspend fun updatePlan(
        id: String,
        name: String,
        description: String?,
        durationWeeks: Int?,
        blockStartedOn: kotlinx.datetime.LocalDate?,
        deloadWeeksJson: String,
        archivedAt: Instant?,
        updatedAt: Instant,
        version: Long,
    ): Int

    @Delete
    suspend fun deletePlan(plan: WorkoutPlanEntity)

    @Transaction
    suspend fun deletePlanWithDays(plan: WorkoutPlanEntity) {
        deleteDaysForPlan(plan.id)
        deletePlan(plan)
    }
}
