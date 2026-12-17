package app.kinetic.workout.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutTemplateDao {
    @Transaction
    @Query("SELECT * FROM workout_templates ORDER BY name ASC")
    fun getAllTemplates(): Flow<List<TemplateReadGraph>>

    @Query("SELECT name FROM workout_templates")
    suspend fun getTemplateNames(): List<String>

    @Query("SELECT * FROM workout_templates WHERE id = :id")
    suspend fun getTemplateById(id: String): WorkoutTemplateEntity?

    @Transaction
    @Query("SELECT * FROM workout_templates WHERE id = :id")
    suspend fun getTemplateGraphById(id: String): TemplateReadGraph?

    @Query("SELECT * FROM workout_templates WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun getTemplateByName(name: String): WorkoutTemplateEntity?

    @Query("SELECT * FROM template_exercises WHERE template_id = :templateId ORDER BY exercise_order ASC")
    suspend fun getExercisesForTemplate(templateId: String): List<TemplateExerciseEntity>

    @Query("SELECT * FROM template_set_targets WHERE template_id = :templateId ORDER BY exercise_order ASC, set_order ASC")
    suspend fun getSetTargetsForTemplate(templateId: String): List<TemplateSetTargetEntity>

    @Transaction
    suspend fun insertTemplateWithExercises(
        template: WorkoutTemplateEntity,
        exercises: List<TemplateExerciseEntity>,
        setTargets: List<TemplateSetTargetEntity>,
    ) {
        insertTemplate(template)
        insertExercises(exercises)
        insertSetTargets(setTargets)
    }

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun getCatalogExercise(id: String): ExerciseEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNewCatalogExercises(exercises: List<ExerciseEntity>)

    @Transaction
    suspend fun insertTemplateWithNewExercises(
        template: WorkoutTemplateEntity,
        exercises: List<TemplateExerciseEntity>,
        setTargets: List<TemplateSetTargetEntity>,
        newExercises: List<ExerciseEntity>,
    ): Boolean {
        val newIds = newExercises.map { it.id }.toSet()
        if (newExercises.any { getCatalogExercise(it.id) != null }) return false
        if (exercises.any { it.exerciseId !in newIds && getCatalogExercise(it.exerciseId) == null }) return false
        insertNewCatalogExercises(newExercises)
        insertTemplateWithExercises(template, exercises, setTargets)
        return true
    }

    @Transaction
    suspend fun updateTemplateWithExercises(
        template: WorkoutTemplateEntity,
        exercises: List<TemplateExerciseEntity>,
        setTargets: List<TemplateSetTargetEntity>,
    ) {
        updateTemplate(
            id = template.id,
            name = template.name,
            description = template.description,
            estimatedDurationSeconds = template.estimatedDurationSeconds,
            notes = template.notes,
        )
        deleteExercisesForTemplate(template.id)
        deleteSetTargetsForTemplate(template.id)
        insertExercises(exercises)
        insertSetTargets(setTargets)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTemplate(template: WorkoutTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExercises(exercises: List<TemplateExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetTargets(setTargets: List<TemplateSetTargetEntity>)

    @Query("DELETE FROM template_exercises WHERE template_id = :templateId")
    suspend fun deleteExercisesForTemplate(templateId: String)

    @Query("DELETE FROM template_set_targets WHERE template_id = :templateId")
    suspend fun deleteSetTargetsForTemplate(templateId: String)

    @Query(
        "UPDATE workout_templates SET name = :name, description = :description, " +
            "estimated_duration_seconds = :estimatedDurationSeconds, notes = :notes WHERE id = :id",
    )
    suspend fun updateTemplate(id: String, name: String, description: String?, estimatedDurationSeconds: Long?, notes: String?)

    @Delete
    suspend fun deleteTemplate(template: WorkoutTemplateEntity)

    /** Plan days have no template foreign key, so clear their references in the same write. */
    @Transaction
    suspend fun deleteTemplateAndPlanDayReferences(template: WorkoutTemplateEntity) {
        // A plan whose days change gets a new version, so an editor holding the old days cannot restore the reference.
        advancePlanVersionsReferencingTemplate(template.id)
        clearPlanDayTemplateReferences(template.id)
        deleteTemplate(template)
    }

    @Query("UPDATE workout_plans SET version = version + 1 WHERE id IN (SELECT plan_id FROM plan_days WHERE template_id = :templateId)")
    suspend fun advancePlanVersionsReferencingTemplate(templateId: String)

    @Query("UPDATE plan_days SET template_id = NULL WHERE template_id = :templateId")
    suspend fun clearPlanDayTemplateReferences(templateId: String)
}
