package app.kinetic.workout.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.kinetic.workout.data.local.entity.ExerciseEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercises ORDER BY name ASC")
    fun getAllExercises(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises")
    suspend fun getExercisesSnapshot(): List<ExerciseEntity>

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun getExerciseById(id: String): ExerciseEntity?

    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun getExerciseCount(): Int

    @Query("SELECT id FROM exercises")
    suspend fun getExerciseIds(): List<String>

    @Query("SELECT * FROM exercises WHERE name LIKE '%' || :query || '%' AND :query != '' ORDER BY name ASC")
    suspend fun searchExercises(query: String): List<ExerciseEntity>

    @Upsert
    suspend fun insertExerciseRaw(exercise: ExerciseEntity)

    @Query("UPDATE workout_sessions SET version = version + 1 WHERE session_id IN (SELECT session_id FROM session_exercises WHERE exercise_id = :exerciseId)")
    suspend fun advanceSessionVersions(exerciseId: String)

    @Transaction
    suspend fun insertExercise(exercise: ExerciseEntity) {
        insertExerciseRaw(exercise)
        advanceSessionVersions(exercise.id)
    }

    @Upsert
    suspend fun insertExercisesRaw(exercises: List<ExerciseEntity>)

    @Transaction
    suspend fun insertExercises(exercises: List<ExerciseEntity>) {
        insertExercisesRaw(exercises)
        exercises.forEach { advanceSessionVersions(it.id) }
    }

    @Query("UPDATE session_exercises SET exercise_id = :targetExerciseId WHERE exercise_id = :sourceExerciseId")
    suspend fun replaceSessionExerciseReferencesRaw(sourceExerciseId: String, targetExerciseId: String)

    @Transaction
    suspend fun replaceSessionExerciseReferences(sourceExerciseId: String, targetExerciseId: String) {
        advanceSessionVersions(sourceExerciseId)
        replaceSessionExerciseReferencesRaw(sourceExerciseId, targetExerciseId)
    }

    @Query("UPDATE template_exercises SET exercise_id = :targetExerciseId WHERE exercise_id = :sourceExerciseId")
    suspend fun replaceTemplateExerciseReferences(sourceExerciseId: String, targetExerciseId: String)

    @Query(
        """
        SELECT COUNT(*) FROM session_exercises source
        JOIN session_exercises target ON source.session_id = target.session_id
        WHERE source.exercise_id = :sourceExerciseId AND target.exercise_id = :targetExerciseId
        """,
    )
    suspend fun countSessionsContainingBoth(sourceExerciseId: String, targetExerciseId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM template_exercises source
        JOIN template_exercises target ON source.template_id = target.template_id
        WHERE source.exercise_id = :sourceExerciseId AND target.exercise_id = :targetExerciseId
        """,
    )
    suspend fun countTemplatesContainingBoth(sourceExerciseId: String, targetExerciseId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM recorded_sets rs
        JOIN session_exercises se ON rs.session_exercise_id = se.id
        WHERE se.exercise_id = :exerciseId
        """,
    )
    suspend fun countRecordedSets(exerciseId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM recorded_sets rs
        JOIN session_exercises se ON rs.session_exercise_id = se.id
        WHERE se.exercise_id = :exerciseId AND se.session_id != :sessionId
        """,
    )
    suspend fun countRecordedSetsOutsideSession(exerciseId: String, sessionId: String): Int

    @Query("DELETE FROM exercises WHERE id = :exerciseId")
    suspend fun deleteExerciseByIdRaw(exerciseId: String)

    @Transaction
    suspend fun deleteExerciseById(exerciseId: String) {
        advanceSessionVersions(exerciseId)
        deleteExerciseByIdRaw(exerciseId)
    }

    @Query("UPDATE exercises SET aliases_json = :aliasesJson, updated_at = :updatedAt WHERE id = :exerciseId")
    suspend fun updateAliasesRaw(exerciseId: String, aliasesJson: String, updatedAt: Instant)

    @Transaction
    suspend fun updateAliases(exerciseId: String, aliasesJson: String, updatedAt: Instant) {
        updateAliasesRaw(exerciseId, aliasesJson, updatedAt)
        advanceSessionVersions(exerciseId)
    }

    @Transaction
    suspend fun mergeExercise(
        sourceExerciseId: String,
        targetExerciseId: String,
        targetAliasesJson: String,
        updatedAt: Instant,
    ): Boolean {
        updateAliases(targetExerciseId, targetAliasesJson, updatedAt)
        replaceSessionExerciseReferences(sourceExerciseId, targetExerciseId)
        replaceTemplateExerciseReferences(sourceExerciseId, targetExerciseId)
        deleteExerciseById(sourceExerciseId)
        return true
    }

    @Transaction
    suspend fun deleteExercise(exercise: ExerciseEntity) = deleteExerciseById(exercise.id)
}
