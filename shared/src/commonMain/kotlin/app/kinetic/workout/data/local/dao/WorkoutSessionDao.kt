package app.kinetic.workout.data.local.dao

import app.kinetic.workout.domain.model.CompletedPlanSession
import app.kinetic.workout.domain.model.WorkoutActivity
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import app.kinetic.workout.domain.model.normalizeSupersetGroups
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant

@Dao
@Suppress("TooManyFunctions")
interface WorkoutSessionDao {
    @Query("SELECT * FROM workout_sessions WHERE status = 'IN_PROGRESS' LIMIT 1")
    suspend fun getActiveSession(): WorkoutSessionEntity?

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE status = 'IN_PROGRESS' LIMIT 1")
    fun getActiveSessionFlow(): Flow<SessionReadGraph?>

    @Query("SELECT session_id AS sessionId, name, started_at AS startedAt FROM workout_sessions WHERE status = 'IN_PROGRESS' LIMIT 1")
    fun observeActiveSessionHeader(): Flow<ActiveSessionHeaderRow?>

    @Query("""
        SELECT session_id AS sessionId, plan_id AS planId, started_at AS startedAt
        FROM workout_sessions WHERE status = 'COMPLETED' AND plan_id IS NOT NULL
        ORDER BY started_at DESC, session_id ASC
    """)
    suspend fun completedPlanSessions(): List<CompletedPlanSession>

    // Older summary rows may include warmups. Use the performed load, including bodyweight snapshots.
    @Query("""
        SELECT w.started_at AS startedAt, COALESCE((
            SELECT SUM(r.weight_kg * r.reps) FROM session_exercises e
            JOIN recorded_sets r ON r.session_exercise_id = e.id
            WHERE e.session_id = w.session_id AND r.set_type != 'WARMUP'
        ), 0.0) AS volumeKg
        FROM workout_sessions w WHERE w.status = 'COMPLETED'
        ORDER BY w.started_at DESC, w.session_id ASC
    """)
    suspend fun completedActivity(): List<WorkoutActivity>

    @Query("SELECT (SELECT COUNT(*) FROM session_summaries) + (SELECT COUNT(*) FROM exercises)")
    fun observeCompletedHistoryTrigger(): Flow<Int>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE status = 'IN_PROGRESS' LIMIT 1")
    suspend fun getActiveSessionGraph(): SessionReadGraph?

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE session_id = :sessionId")
    suspend fun getSessionGraph(sessionId: String): SessionReadGraph?

    @Query("UPDATE workout_sessions SET version = version + 1 WHERE session_id = :sessionId")
    suspend fun advanceVersion(sessionId: String)

    @Query("UPDATE workout_sessions SET version = version + 1 WHERE session_id IN (SELECT session_id FROM session_exercises WHERE exercise_id = :exerciseId)")
    suspend fun advanceVersionsForDefinition(exerciseId: String)

    @Query("UPDATE workout_sessions SET version = version + 1 WHERE session_id IN (SELECT session_id FROM session_exercises WHERE id = :occurrenceId)")
    suspend fun advanceVersionForOccurrence(occurrenceId: Long)

    @Query("SELECT * FROM workout_sessions WHERE session_id = :sessionId")
    suspend fun getSessionById(sessionId: String): WorkoutSessionEntity?

    // Relations include child tables in invalidation and Room batches relation lookups.
    @Transaction
    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE status = 'COMPLETED'
          AND (:start IS NULL OR started_at >= :start)
          AND (:end IS NULL OR started_at <= :end)
          AND (:templateId IS NULL OR template_id = :templateId)
          AND (:status IS NULL OR status = :status)
          AND (:search IS NULL OR instr(lower(name), lower(:search)) > 0
            OR instr(lower(description), lower(:search)) > 0
            OR instr(lower(notes), lower(:search)) > 0
            OR instr(lower(template_name_snapshot), lower(:search)) > 0
            OR EXISTS (
                SELECT 1 FROM session_exercises se JOIN exercises e ON e.id = se.exercise_id
                WHERE se.session_id = workout_sessions.session_id
                  AND (instr(lower(e.name), lower(:search)) > 0 OR instr(lower(se.notes), lower(:search)) > 0
                    OR EXISTS (SELECT 1 FROM recorded_sets rs WHERE rs.session_exercise_id = se.id
                        AND instr(lower(rs.notes), lower(:search)) > 0))
            )
          )
        ORDER BY started_at DESC, session_id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    fun observeHistoryGraphs(
        start: Instant?,
        end: Instant?,
        templateId: String?,
        status: String?,
        search: String?,
        limit: Int,
        offset: Int,
    ): Flow<List<SessionReadGraph>>

    @Transaction
    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE status = 'COMPLETED'
          AND (:start IS NULL OR started_at >= :start)
          AND (:end IS NULL OR started_at <= :end)
          AND (:templateId IS NULL OR template_id = :templateId)
          AND (:status IS NULL OR status = :status)
          AND (:search IS NULL OR instr(lower(name), lower(:search)) > 0
            OR instr(lower(description), lower(:search)) > 0
            OR instr(lower(notes), lower(:search)) > 0
            OR instr(lower(template_name_snapshot), lower(:search)) > 0
            OR EXISTS (
                SELECT 1 FROM session_exercises se JOIN exercises e ON e.id = se.exercise_id
                WHERE se.session_id = workout_sessions.session_id
                  AND (instr(lower(e.name), lower(:search)) > 0 OR instr(lower(se.notes), lower(:search)) > 0
                    OR EXISTS (SELECT 1 FROM recorded_sets rs WHERE rs.session_exercise_id = se.id
                        AND instr(lower(rs.notes), lower(:search)) > 0))
            )
          )
        ORDER BY started_at DESC, session_id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getHistoryGraphs(
        start: Instant?,
        end: Instant?,
        templateId: String?,
        status: String?,
        search: String?,
        limit: Int,
        offset: Int,
    ): List<SessionReadGraph>

    @Transaction
    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE status = 'COMPLETED'
          AND EXISTS (
              SELECT 1 FROM session_exercises se
              WHERE se.session_id = workout_sessions.session_id
                AND se.exercise_id = :exerciseId
          )
        ORDER BY started_at DESC, session_id ASC
        """,
    )
    suspend fun getCompletedSessionGraphsForExercise(exerciseId: String): List<SessionReadGraph>

    @Query("SELECT * FROM workout_sessions WHERE started_at BETWEEN :start AND :end ORDER BY started_at DESC")
    suspend fun getSessionsInRange(start: Instant, end: Instant): List<WorkoutSessionEntity>

    @Query("SELECT * FROM session_exercises WHERE session_id = :sessionId ORDER BY exercise_order ASC")
    suspend fun getExercisesForSession(sessionId: String): List<SessionExerciseEntity>

    @Query("SELECT * FROM session_exercises WHERE session_id = :sessionId AND exercise_order = :exerciseOrder LIMIT 1")
    suspend fun getSessionExerciseByOrder(sessionId: String, exerciseOrder: Int): SessionExerciseEntity?

    @Query("SELECT * FROM recorded_sets WHERE session_exercise_id = :exerciseId ORDER BY set_order ASC")
    suspend fun getSetsForExercise(exerciseId: Long): List<RecordedSetEntity>

    @Query(
        """
        SELECT rs.* FROM recorded_sets rs
        JOIN session_exercises se ON rs.session_exercise_id = se.id
        WHERE se.session_id = :sessionId
        ORDER BY se.exercise_order ASC, rs.set_order ASC
        """,
    )
    suspend fun getSetsForSession(sessionId: String): List<RecordedSetEntity>

    @Query(
        """
        SELECT COALESCE(SUM(COALESCE(rs.weight_kg, 0.0) * rs.reps), 0.0)
        FROM recorded_sets rs
        JOIN session_exercises se ON rs.session_exercise_id = se.id
        WHERE se.session_id = :sessionId
          AND NOT (rs.session_exercise_id = :occurrenceId AND rs.set_order = :setOrder)
        """,
    )
    suspend fun getOtherSetsVolumeSum(sessionId: String, occurrenceId: Long, setOrder: Int): Double

    @Query("SELECT * FROM session_planned_set_targets WHERE session_exercise_id = :exerciseId ORDER BY set_order ASC")
    suspend fun getPlannedSetTargetsForExercise(exerciseId: Long): List<SessionPlannedSetTargetEntity>

    @Query(
        """
        SELECT pt.* FROM session_planned_set_targets pt
        JOIN session_exercises se ON pt.session_exercise_id = se.id
        WHERE se.session_id = :sessionId
        ORDER BY se.exercise_order ASC, pt.set_order ASC
        """,
    )
    suspend fun getPlannedSetTargetsForSession(sessionId: String): List<SessionPlannedSetTargetEntity>

    @Query(
        """
        SELECT rs.* FROM recorded_sets rs
        JOIN session_exercises se ON rs.session_exercise_id = se.id
        JOIN workout_sessions ws ON se.session_id = ws.session_id
        WHERE se.exercise_id = :exerciseId AND ws.status = 'COMPLETED'
          AND ws.ended_at = (
              SELECT MAX(ws2.ended_at) FROM workout_sessions ws2
              JOIN session_exercises se2 ON ws2.session_id = se2.session_id
              WHERE se2.exercise_id = :exerciseId AND ws2.status = 'COMPLETED' AND ws2.ended_at IS NOT NULL
          )
        ORDER BY se.exercise_order, rs.set_order
        """,
    )
    suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSetEntity>

    // Notes from the latest completed session containing the exercise (history order), even when that session has none.
    @Query(
        """
        SELECT NULLIF(se.notes, '') FROM session_exercises se
        JOIN workout_sessions ws ON se.session_id = ws.session_id
        WHERE se.exercise_id = :exerciseId AND ws.status = 'COMPLETED'
        ORDER BY ws.started_at DESC, ws.session_id ASC, IFNULL(se.notes, '') = '', se.exercise_order
        LIMIT 1
        """,
    )
    suspend fun getLastExerciseNotes(exerciseId: String): String?

    @Query(
        """
        SELECT e.id AS exerciseId, (
            SELECT NULLIF(se.notes, '') FROM session_exercises se
            JOIN workout_sessions ws ON se.session_id = ws.session_id
            WHERE se.exercise_id = e.id AND ws.status = 'COMPLETED'
            ORDER BY ws.started_at DESC, ws.session_id ASC, IFNULL(se.notes, '') = '', se.exercise_order
            LIMIT 1
        ) AS notes
        FROM exercises e WHERE e.id IN (:exerciseIds)
        """,
    )
    suspend fun getLastExerciseNotes(exerciseIds: List<String>): List<ExerciseNotes>

    // Raw helpers are transaction building blocks. Live graph writes must use the
    // version-advancing wrappers; creation/import/replacement own their parent version.
    @Query(
        "UPDATE session_exercises SET notes = :notes WHERE session_id = :sessionId AND exercise_order = :exerciseOrder",
    )
    suspend fun updateExerciseNotesRaw(sessionId: String, exerciseOrder: Int, notes: String?): Int

    @Transaction
    suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?) {
        if (updateExerciseNotesRaw(sessionId, exerciseOrder, notes) > 0) advanceVersion(sessionId)
    }

    @Query("UPDATE session_exercises SET notes = :notes WHERE session_id = :sessionId AND id = :occurrenceId")
    suspend fun updateExerciseNotesByIdRaw(sessionId: String, occurrenceId: Long, notes: String?): Int

    @Transaction
    suspend fun updateExerciseNotesById(sessionId: String, occurrenceId: Long, notes: String?): Int {
        val changed = updateExerciseNotesByIdRaw(sessionId, occurrenceId, notes)
        if (changed > 0) advanceVersion(sessionId)
        return changed
    }

    @Query("UPDATE session_exercises SET rest_between_sets_seconds = :seconds WHERE session_id = :sessionId AND id = :occurrenceId")
    suspend fun updateExerciseRestRaw(sessionId: String, occurrenceId: Long, seconds: Int): Int

    @Transaction
    suspend fun updateExerciseRest(sessionId: String, occurrenceId: Long, seconds: Int): Int {
        val changed = updateExerciseRestRaw(sessionId, occurrenceId, seconds)
        if (changed > 0) advanceVersion(sessionId)
        return changed
    }

    @Query("UPDATE exercises SET default_rest_seconds = :seconds WHERE id = :exerciseId")
    suspend fun updateExerciseDefaultRestRaw(exerciseId: String, seconds: Int)

    @Transaction
    suspend fun updateExerciseDefaultRest(exerciseId: String, seconds: Int) {
        updateExerciseDefaultRestRaw(exerciseId, seconds)
        advanceVersionsForDefinition(exerciseId)
    }

    @Transaction
    suspend fun updateExerciseRestAndDefault(sessionId: String, occurrenceId: Long, seconds: Int): Boolean {
        val occurrence = getExercisesForSession(sessionId).firstOrNull { it.id == occurrenceId } ?: return false
        if (updateExerciseRestRaw(sessionId, occurrenceId, seconds) != 1) return false
        updateExerciseDefaultRest(occurrence.exerciseId, seconds)
        return true
    }

    @Transaction
    suspend fun insertSessionWithExercises(
        session: WorkoutSessionEntity,
        exercises: List<ExerciseCreationGraph>,
    ) {
        insertSession(session)
        exercises.forEach { exercise ->
            val exerciseRowId = insertExerciseRaw(exercise.sessionExercise)
            insertPlannedSetTargetsRaw(exercise.plannedSetTargets.map { it.copy(sessionExerciseId = exerciseRowId) })
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: WorkoutSessionEntity): Long

    @Update
    suspend fun updateSessionEntity(session: WorkoutSessionEntity): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(session: WorkoutSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExercisesRaw(exercises: List<SessionExerciseEntity>)

    @Transaction
    suspend fun insertExercises(exercises: List<SessionExerciseEntity>) {
        insertExercisesRaw(exercises)
        exercises.map { it.sessionId }.distinct().forEach { advanceVersion(it) }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExerciseRaw(exercise: SessionExerciseEntity): Long

    @Transaction
    suspend fun insertExercise(exercise: SessionExerciseEntity): Long {
        val id = insertExerciseRaw(exercise)
        advanceVersion(exercise.sessionId)
        return id
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetsRaw(sets: List<RecordedSetEntity>)

    @Transaction
    suspend fun insertSets(sets: List<RecordedSetEntity>) {
        insertSetsRaw(sets)
        sets.map { it.sessionExerciseId }.distinct().forEach { advanceVersionForOccurrence(it) }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlannedSetTargetsRaw(targets: List<SessionPlannedSetTargetEntity>)

    @Transaction
    suspend fun insertPlannedSetTargets(targets: List<SessionPlannedSetTargetEntity>) {
        insertPlannedSetTargetsRaw(targets)
        targets.map { it.sessionExerciseId }.distinct().forEach { advanceVersionForOccurrence(it) }
    }

    @Query("SELECT * FROM exercises WHERE id = :exerciseId")
    suspend fun getExerciseForImport(exerciseId: String): ExerciseEntity?

    @Upsert
    suspend fun upsertHistoricExercise(exercise: ExerciseEntity)

    @Transaction
    suspend fun insertHistoricDraft(
        graph: SessionImportGraph,
        originalExercises: Map<String, ExerciseEntity?>,
        editedExercises: List<ExerciseEntity>,
    ): Boolean {
        if (getSessionById(graph.session.sessionId) != null) return false
        if (originalExercises.any { (id, original) -> getExerciseForImport(id) != original }) return false
        editedExercises.forEach { exercise ->
            upsertHistoricExercise(exercise)
            if (originalExercises[exercise.id] != null) advanceVersionsForDefinition(exercise.id)
        }
        check(importCompletedSessionsAndTemplates(listOf(graph), emptyList()).importedWorkouts == 1)
        return true
    }

    @Transaction
    suspend fun saveHistoricDraft(
        graph: SessionReplacementGraph,
        originalExercises: Map<String, ExerciseEntity?>,
        editedExercises: List<ExerciseEntity>,
    ): Boolean {
        val current = getSessionById(graph.session.sessionId) ?: return false
        if (current.version != graph.session.version - 1 || current.status != graph.session.status) return false
        if (originalExercises.any { (id, original) -> getExerciseForImport(id) != original }) return false
        editedExercises.forEach { exercise ->
            upsertHistoricExercise(exercise)
            // Definition edits affect every referencing session, not just this workout.
            if (originalExercises[exercise.id] != null) advanceVersionsForDefinition(exercise.id)
        }
        // The edited workout may have advanced above the snapshot because of the definition edit.
        val latest = checkNotNull(getSessionById(graph.session.sessionId))
        check(replaceSession(graph.copy(session = graph.session.copy(version = latest.version + 1))))
        return true
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExerciseForImport(exercise: ExerciseEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSessionForImport(session: WorkoutSessionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSessionExerciseForImport(exercise: SessionExerciseEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSetsForImport(sets: List<RecordedSetEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSummaryForImport(summary: SessionSummaryEntity)

    @Query("SELECT * FROM workout_templates WHERE id = :templateId")
    suspend fun getTemplateForImport(templateId: String): WorkoutTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTemplateForImport(template: WorkoutTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTemplateExercisesForImport(exercises: List<TemplateExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTemplateSetTargetsForImport(targets: List<TemplateSetTargetEntity>)

    @Transaction
    suspend fun importCompletedSessionsAndTemplates(
        sessions: List<SessionImportGraph>,
        templates: List<TemplateImportGraph>,
    ): ImportGraphResult {
        var importedWorkouts = 0
        sessions.forEach { graph ->
            if (getSessionById(graph.session.sessionId) != null) return@forEach

            graph.exercises.forEach { exerciseGraph ->
                if (getExerciseForImport(exerciseGraph.exercise.id) == null) {
                    insertExerciseForImport(exerciseGraph.exercise)
                }
            }
            insertSessionForImport(graph.session)
            graph.exercises.forEach { exerciseGraph ->
                val exerciseRowId = insertSessionExerciseForImport(exerciseGraph.sessionExercise)
                insertSetsForImport(exerciseGraph.sets.map { it.copy(sessionExerciseId = exerciseRowId) })
                insertPlannedSetTargetsRaw(exerciseGraph.plannedSetTargets.map { it.copy(sessionExerciseId = exerciseRowId) })
            }
            insertSummaryForImport(graph.summary)
            importedWorkouts++
        }
        var importedTemplates = 0
        templates.forEach { graph ->
            // Stable import IDs make repeat imports idempotent. Existing rows may
            // have been edited by the user, so never replace the template graph.
            if (getTemplateForImport(graph.template.id) != null) return@forEach
            // A skipped repeat session does not restore an exercise that was merged away since.
            if (graph.exercises.any { getExerciseForImport(it.exerciseId) == null }) return@forEach
            insertTemplateForImport(graph.template)
            insertTemplateExercisesForImport(graph.exercises)
            insertTemplateSetTargetsForImport(graph.setTargets)
            importedTemplates++
        }
        return ImportGraphResult(importedWorkouts, importedTemplates)
    }

    @Transaction
    suspend fun replaceSession(graph: SessionReplacementGraph): Boolean {
        val current = getSessionById(graph.session.sessionId) ?: return false
        if (current.version != graph.session.version - 1 || current.status != graph.session.status) return false
        val oldSetIds = getSetsForSession(graph.session.sessionId)
            .associate { set -> (set.sessionExerciseId to set.setOrder) to set.id }
        val oldTargetIds = getPlannedSetTargetsForSession(graph.session.sessionId)
            .associate { target -> (target.sessionExerciseId to target.setOrder) to target.id }
        check(updateSessionEntity(graph.session) == 1)
        deleteExercisesForSessionRaw(graph.session.sessionId)
        graph.exercises.forEach { exercise ->
            val exerciseRowId = insertExerciseRaw(exercise.sessionExercise)
            insertSetsRaw(exercise.sets.map { set ->
                set.copy(
                    id = oldSetIds[exercise.sessionExercise.id to set.setOrder] ?: 0,
                    sessionExerciseId = exerciseRowId,
                )
            })
            insertPlannedSetTargetsRaw(exercise.plannedSetTargets.map { target ->
                target.copy(
                    id = oldTargetIds[exercise.sessionExercise.id to target.setOrder] ?: 0,
                    sessionExerciseId = exerciseRowId,
                )
            })
        }
        graph.summary?.let { upsertSummary(it) }
        return true
    }

    @Query("DELETE FROM session_exercises WHERE session_id = :sessionId")
    suspend fun deleteExercisesForSessionRaw(sessionId: String): Int

    @Transaction
    suspend fun deleteExercisesForSession(sessionId: String) {
        if (deleteExercisesForSessionRaw(sessionId) > 0) advanceVersion(sessionId)
    }

    @Query("DELETE FROM session_exercises WHERE session_id = :sessionId AND exercise_order = :exerciseOrder")
    suspend fun deleteExerciseByOrderRaw(sessionId: String, exerciseOrder: Int): Int

    @Transaction
    suspend fun deleteExerciseByOrder(sessionId: String, exerciseOrder: Int) {
        if (deleteExerciseByOrderRaw(sessionId, exerciseOrder) > 0) advanceVersion(sessionId)
    }

    @Transaction
    suspend fun swapExerciseAtomically(
        sessionId: String,
        oldExerciseOrder: Int,
        replacement: SessionExerciseEntity,
    ): Boolean {
        if (getExercisesForSession(sessionId).none { it.exerciseOrder == oldExerciseOrder }) return false
        val replaced = getExercisesForSession(sessionId).first { it.exerciseOrder == oldExerciseOrder }
        deleteExerciseByOrderRaw(sessionId, oldExerciseOrder)
        // A replacement takes the old exercise's place, including its superset.
        insertExerciseRaw(replacement.copy(supersetGroup = replaced.supersetGroup))
        advanceVersion(sessionId)
        return true
    }

    @Query("UPDATE session_exercises SET exercise_order = :newOrder WHERE id = :exerciseRowId")
    suspend fun updateExerciseOrderRaw(exerciseRowId: Long, newOrder: Int)

    @Transaction
    suspend fun updateExerciseOrder(exerciseRowId: Long, newOrder: Int) {
        updateExerciseOrderRaw(exerciseRowId, newOrder)
        advanceVersionForOccurrence(exerciseRowId)
    }

    @Query("UPDATE session_exercises SET exercise_order = -id - 1 WHERE session_id = :sessionId")
    suspend fun moveExerciseOrdersToTemporaryValuesRaw(sessionId: String)

    @Transaction
    suspend fun reorderExercisesAtomically(sessionId: String, exerciseIds: List<Long>): Boolean {
        val exercises = getExercisesForSession(sessionId)
        if (exercises.size != exerciseIds.size) return false

        if (exercises.mapTo(hashSetOf()) { it.id } != exerciseIds.toSet()) return false
        if (exercises.isEmpty()) return true

        moveExerciseOrdersToTemporaryValuesRaw(sessionId)
        exerciseIds.forEachIndexed { newOrder, exerciseId ->
            updateExerciseOrderRaw(exerciseId, newOrder)
        }
        // An exercise moved out of its run leaves that superset; a group left with one exercise dissolves.
        val groupsById = exercises.associate { it.id to it.supersetGroup }
        writeNormalizedSupersetGroups(exerciseIds, exerciseIds.map { groupsById[it] }, groupsById)
        advanceVersion(sessionId)
        return true
    }

    @Query("UPDATE session_exercises SET superset_group = :group WHERE id = :exerciseRowId")
    suspend fun updateSupersetGroupRaw(exerciseRowId: Long, group: Int?)

    @Transaction
    suspend fun updateSupersetGroupsAtomically(sessionId: String, groupsByOccurrenceId: Map<Long, Int?>): Boolean {
        val exercises = getExercisesForSession(sessionId)
        if (!exercises.map { it.id }.containsAll(groupsByOccurrenceId.keys)) return false
        val ids = exercises.map { it.id }
        val groups = exercises.map { if (it.id in groupsByOccurrenceId) groupsByOccurrenceId[it.id] else it.supersetGroup }
        writeNormalizedSupersetGroups(ids, groups, exercises.associate { it.id to it.supersetGroup })
        advanceVersion(sessionId)
        return true
    }

    @Query("DELETE FROM recorded_sets WHERE session_exercise_id = :exerciseId")
    suspend fun deleteSetsForExerciseRaw(exerciseId: Long): Int

    @Transaction
    suspend fun deleteSetsForExercise(exerciseId: Long) {
        if (deleteSetsForExerciseRaw(exerciseId) > 0) advanceVersionForOccurrence(exerciseId)
    }

    @Query("DELETE FROM recorded_sets WHERE session_exercise_id = :exerciseId AND set_order = :setOrder")
    suspend fun deleteSetRaw(exerciseId: Long, setOrder: Int): Int

    @Transaction
    suspend fun deleteSet(exerciseId: Long, setOrder: Int): Int {
        val changed = deleteSetRaw(exerciseId, setOrder)
        if (changed > 0) advanceVersionForOccurrence(exerciseId)
        return changed
    }

    @Query(
        "UPDATE workout_sessions SET ended_at = :endedAt, status = :status, notes = :notes, " +
            "version = :version WHERE session_id = :sessionId AND version = :currentVersion",
    )
    suspend fun completeSession(
        sessionId: String,
        endedAt: Instant?,
        status: String,
        notes: String?,
        version: Long,
        currentVersion: Long,
    ): Int

    @Query(
        "UPDATE workout_sessions SET notes = :notes, version = :version " +
            "WHERE session_id = :sessionId AND version = :currentVersion",
    )
    suspend fun updateSessionNotes(
        sessionId: String,
        notes: String?,
        version: Long,
        currentVersion: Long,
    ): Int

    @Transaction
    suspend fun completeSessionWithSummary(
        sessionId: String,
        endedAt: Instant,
        status: String,
        notes: String?,
        version: Long,
        currentVersion: Long,
        summary: SessionSummaryEntity,
        reviewedName: String? = null,
        template: TemplateImportGraph? = null,
    ): Int {
        val updatedRows = completeSession(sessionId, endedAt, status, notes, version, currentVersion)
        if (updatedRows > 0) {
            if (reviewedName != null) updateReviewedNameRaw(sessionId, reviewedName)
            if (template != null) {
                check(getTemplateForImport(template.template.id) == template.template) { "Template changed. Review again." }
                deleteReviewedTemplateExercises(template.template.id)
                deleteReviewedTemplateTargets(template.template.id)
                insertTemplateExercisesForImport(template.exercises)
                insertTemplateSetTargetsForImport(template.setTargets)
            }
            upsertSummary(summary)
        }
        return updatedRows
    }

    @Query("UPDATE workout_sessions SET name = :name WHERE session_id = :sessionId")
    suspend fun updateReviewedNameRaw(sessionId: String, name: String)

    @Transaction
    suspend fun updateReviewedName(sessionId: String, name: String) {
        updateReviewedNameRaw(sessionId, name)
        advanceVersion(sessionId)
    }

    @Query("UPDATE workout_sessions SET photo_uris = :photos, version = version + 1 WHERE session_id = :sessionId")
    suspend fun updateSessionPhotos(sessionId: String, photos: String): Int

    @Query("DELETE FROM template_exercises WHERE template_id = :templateId")
    suspend fun deleteReviewedTemplateExercises(templateId: String)

    @Query("DELETE FROM template_set_targets WHERE template_id = :templateId")
    suspend fun deleteReviewedTemplateTargets(templateId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSummary(summary: SessionSummaryEntity)

    @Delete
    suspend fun deleteSession(session: WorkoutSessionEntity)
}

data class SessionImportGraph(
    val session: WorkoutSessionEntity,
    val exercises: List<ExerciseImportGraph>,
    val summary: SessionSummaryEntity,
)

data class ExerciseImportGraph(
    val exercise: ExerciseEntity,
    val sessionExercise: SessionExerciseEntity,
    val sets: List<RecordedSetEntity>,
    val plannedSetTargets: List<SessionPlannedSetTargetEntity> = emptyList(),
)

data class TemplateImportGraph(
    val template: WorkoutTemplateEntity,
    val exercises: List<TemplateExerciseEntity>,
    val setTargets: List<TemplateSetTargetEntity>,
)

data class ImportGraphResult(
    val importedWorkouts: Int,
    val importedTemplates: Int,
)

data class ExerciseCreationGraph(
    val sessionExercise: SessionExerciseEntity,
    val plannedSetTargets: List<SessionPlannedSetTargetEntity>,
)

data class SessionReplacementGraph(
    val session: WorkoutSessionEntity,
    val exercises: List<ExerciseReplacementGraph>,
    val summary: SessionSummaryEntity?,
)

data class ExerciseReplacementGraph(
    val sessionExercise: SessionExerciseEntity,
    val sets: List<RecordedSetEntity>,
    val plannedSetTargets: List<SessionPlannedSetTargetEntity>,
)

data class ActiveSessionHeaderRow(
    val sessionId: String,
    val name: String,
    val startedAt: Instant,
)

data class ExerciseNotes(val exerciseId: String, val notes: String?)

private suspend fun WorkoutSessionDao.writeNormalizedSupersetGroups(ids: List<Long>, groups: List<Int?>, stored: Map<Long, Int?>) {
    normalizeSupersetGroups(groups).forEachIndexed { index, group ->
        if (stored[ids[index]] != group) updateSupersetGroupRaw(ids[index], group)
    }
}
