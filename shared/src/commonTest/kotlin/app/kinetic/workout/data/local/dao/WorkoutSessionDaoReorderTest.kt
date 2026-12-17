package app.kinetic.workout.data.local.dao

import app.kinetic.workout.domain.model.CompletedPlanSession
import app.kinetic.workout.domain.model.WorkoutActivity
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.Instant

class WorkoutSessionDaoReorderTest {
    @Test
    fun `reorder preserves duplicate exercise occurrences by row id`() = kotlinx.coroutines.test.runTest {
        val dao = FakeWorkoutSessionDao(
            sessionId = "session-1",
            rows = listOf(
                row(id = 11, exerciseId = "exercise-a", order = 0),
                row(id = 22, exerciseId = "exercise-b", order = 1),
                row(id = 33, exerciseId = "exercise-a", order = 2),
            ),
        )

        assertTrue(
            dao.reorderExercisesAtomically(
                sessionId = "session-1",
                exerciseIds = listOf(33L, 11L, 22L),
            ),
        )

        assertTrue(dao.temporaryOrdersApplied)
        assertEquals(
            listOf(33L, 11L, 22L),
            dao.rows.sortedBy { it.exerciseOrder }.map { it.id },
        )
        assertEquals(listOf(0, 1, 2), dao.rows.map { it.exerciseOrder }.sorted())
    }

    @Test
    fun `reorder rejects an incomplete or unknown id list without changing rows`() = kotlinx.coroutines.test.runTest {
        val originalRows = listOf(
            row(id = 11, exerciseId = "exercise-a", order = 0),
            row(id = 22, exerciseId = "exercise-b", order = 1),
        )
        val dao = FakeWorkoutSessionDao(sessionId = "session-1", rows = originalRows)

        assertFalse(
            dao.reorderExercisesAtomically(
                sessionId = "session-1",
                exerciseIds = listOf(11L, 99L),
            ),
        )

        assertEquals(originalRows, dao.rows)
        assertFalse(dao.temporaryOrdersApplied)
    }

    @Test
    fun `moving an exercise out of its superset removes it and dissolves a single member group`() = kotlinx.coroutines.test.runTest {
        val dao = FakeWorkoutSessionDao(
            sessionId = "session-1",
            rows = listOf(
                row(id = 11, exerciseId = "exercise-a", order = 0, group = 4),
                row(id = 22, exerciseId = "exercise-b", order = 1, group = 4),
                row(id = 33, exerciseId = "exercise-c", order = 2, group = 4),
                row(id = 44, exerciseId = "exercise-d", order = 3),
            ),
        )

        assertTrue(dao.reorderExercisesAtomically("session-1", listOf(11L, 22L, 44L, 33L)))
        assertEquals(mapOf(11L to 1, 22L to 1, 44L to null, 33L to null), dao.rows.associate { it.id to it.supersetGroup })

        assertTrue(dao.reorderExercisesAtomically("session-1", listOf(11L, 44L, 22L, 33L)))
        assertTrue(dao.rows.all { it.supersetGroup == null })
    }

    private fun row(id: Long, exerciseId: String, order: Int, group: Int? = null) = SessionExerciseEntity(
        id = id,
        sessionId = "session-1",
        exerciseId = exerciseId,
        exerciseOrder = order,
        targetSets = 3,
        targetReps = null,
        targetWeightKg = null,
        restBetweenSetsSeconds = 0,
        notes = null,
        supersetGroup = group,
    )
}

private class FakeWorkoutSessionDao(
    private val sessionId: String,
    rows: List<SessionExerciseEntity>,
) : WorkoutSessionDao {
    override suspend fun upsertHistoricExercise(exercise: ExerciseEntity) = error("unused")

    override suspend fun getActiveSessionGraph(): SessionReadGraph? = error("unused")
    override suspend fun getSessionGraph(sessionId: String): SessionReadGraph? = error("unused")
    override suspend fun advanceVersion(sessionId: String) = Unit
    override suspend fun advanceVersionForOccurrence(occurrenceId: Long) = Unit
    override suspend fun advanceVersionsForDefinition(exerciseId: String) = Unit
    override suspend fun updateSessionPhotos(sessionId: String, photos: String) = error("unused")
    override suspend fun updateReviewedNameRaw(sessionId: String, name: String) = error("unused")
    override suspend fun deleteReviewedTemplateExercises(templateId: String) = error("unused")
    override suspend fun deleteReviewedTemplateTargets(templateId: String) = error("unused")
    var rows: List<SessionExerciseEntity> = rows
        private set
    var temporaryOrdersApplied: Boolean = false
        private set

    override suspend fun getActiveSession(): WorkoutSessionEntity? = error("unused")

    override fun getActiveSessionFlow(): Flow<SessionReadGraph?> = emptyFlow()

    override suspend fun completedPlanSessions(): List<CompletedPlanSession> = emptyList()
    override suspend fun completedActivity(): List<WorkoutActivity> = emptyList()
    override fun observeActiveSessionHeader(): Flow<ActiveSessionHeaderRow?> = emptyFlow()

    override fun observeCompletedHistoryTrigger(): Flow<Int> = emptyFlow()

    override suspend fun getSessionById(sessionId: String): WorkoutSessionEntity? = error("unused")

    override fun observeHistoryGraphs(
        start: Instant?, end: Instant?, templateId: String?, status: String?,
        search: String?, limit: Int, offset: Int,
    ): Flow<List<app.kinetic.workout.data.local.dao.SessionReadGraph>> = emptyFlow()

    override suspend fun getHistoryGraphs(
        start: Instant?, end: Instant?, templateId: String?, status: String?,
        search: String?, limit: Int, offset: Int,
    ): List<app.kinetic.workout.data.local.dao.SessionReadGraph> = emptyList()

    override suspend fun getCompletedSessionGraphsForExercise(
        exerciseId: String,
    ): List<app.kinetic.workout.data.local.dao.SessionReadGraph> = emptyList()

    override suspend fun getSessionsInRange(start: Instant, end: Instant): List<WorkoutSessionEntity> = error("unused")

    override suspend fun getExercisesForSession(sessionId: String): List<SessionExerciseEntity> =
        if (sessionId == this.sessionId) rows else emptyList()

    override suspend fun getSessionExerciseByOrder(sessionId: String, exerciseOrder: Int): SessionExerciseEntity? =
        getExercisesForSession(sessionId).find { it.exerciseOrder == exerciseOrder }

    override suspend fun getSetsForExercise(exerciseId: Long): List<RecordedSetEntity> = error("unused")

    override suspend fun getSetsForSession(sessionId: String): List<RecordedSetEntity> = error("unused")

    override suspend fun getOtherSetsVolumeSum(sessionId: String, occurrenceId: Long, setOrder: Int): Double = error("unused")

    override suspend fun getPlannedSetTargetsForExercise(exerciseId: Long): List<SessionPlannedSetTargetEntity> = error("unused")

    override suspend fun getPlannedSetTargetsForSession(sessionId: String): List<SessionPlannedSetTargetEntity> = error("unused")

    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSetEntity> = error("unused")

    override suspend fun getLastExerciseNotes(exerciseId: String): String? = error("unused")

    override suspend fun getLastExerciseNotes(exerciseIds: List<String>): List<app.kinetic.workout.data.local.dao.ExerciseNotes> = error("unused")

    override suspend fun updateExerciseNotesRaw(sessionId: String, exerciseOrder: Int, notes: String?): Int = error("unused")

    override suspend fun updateExerciseNotesByIdRaw(sessionId: String, occurrenceId: Long, notes: String?): Int = error("unused")
    override suspend fun updateExerciseRestRaw(sessionId: String, occurrenceId: Long, seconds: Int): Int = error("unused")
    override suspend fun updateExerciseDefaultRestRaw(exerciseId: String, seconds: Int) = error("unused")

    override suspend fun upsertSession(session: WorkoutSessionEntity): Long = error("unused")

    override suspend fun updateSessionEntity(session: WorkoutSessionEntity): Int = error("unused")

    override suspend fun insertSession(session: WorkoutSessionEntity): Long = error("unused")

    override suspend fun insertExercisesRaw(exercises: List<SessionExerciseEntity>) = error("unused")

    override suspend fun insertExerciseRaw(exercise: SessionExerciseEntity): Long = error("unused")

    override suspend fun insertSetsRaw(sets: List<RecordedSetEntity>) = error("unused")

    override suspend fun insertPlannedSetTargetsRaw(targets: List<SessionPlannedSetTargetEntity>) = error("unused")

    override suspend fun getExerciseForImport(exerciseId: String): ExerciseEntity? = error("unused")

    override suspend fun insertExerciseForImport(exercise: ExerciseEntity) = error("unused")

    override suspend fun insertSessionForImport(session: WorkoutSessionEntity) = error("unused")

    override suspend fun insertSessionExerciseForImport(exercise: SessionExerciseEntity): Long = error("unused")

    override suspend fun insertSetsForImport(sets: List<RecordedSetEntity>) = error("unused")

    override suspend fun insertSummaryForImport(summary: SessionSummaryEntity) = error("unused")

    override suspend fun getTemplateForImport(templateId: String): WorkoutTemplateEntity? = error("unused")
    override suspend fun insertTemplateForImport(template: WorkoutTemplateEntity) = error("unused")
    override suspend fun insertTemplateExercisesForImport(exercises: List<TemplateExerciseEntity>) = error("unused")
    override suspend fun insertTemplateSetTargetsForImport(targets: List<TemplateSetTargetEntity>) = error("unused")

    override suspend fun deleteExercisesForSessionRaw(sessionId: String): Int = error("unused")

    override suspend fun deleteExerciseByOrderRaw(sessionId: String, exerciseOrder: Int): Int = error("unused")

    override suspend fun updateExerciseOrderRaw(exerciseRowId: Long, newOrder: Int) {
        check(temporaryOrdersApplied)
        check(rows.none { it.id != exerciseRowId && it.exerciseOrder == newOrder })
        rows = rows.map { row ->
            if (row.id == exerciseRowId) row.copy(exerciseOrder = newOrder) else row
        }
    }

    override suspend fun updateSupersetGroupRaw(exerciseRowId: Long, group: Int?) {
        rows = rows.map { row -> if (row.id == exerciseRowId) row.copy(supersetGroup = group) else row }
    }

    override suspend fun moveExerciseOrdersToTemporaryValuesRaw(sessionId: String) {
        temporaryOrdersApplied = true
        rows = rows.map { row ->
            if (row.sessionId == sessionId) row.copy(exerciseOrder = -row.id.toInt() - 1) else row
        }
    }

    override suspend fun deleteSetsForExerciseRaw(exerciseId: Long): Int = error("unused")

    override suspend fun deleteSetRaw(exerciseId: Long, setOrder: Int): Int = error("unused")

    override suspend fun completeSession(
        sessionId: String,
        endedAt: Instant?,
        status: String,
        notes: String?,
        version: Long,
        currentVersion: Long,
    ): Int = error("unused")

    override suspend fun updateSessionNotes(
        sessionId: String,
        notes: String?,
        version: Long,
        currentVersion: Long,
    ): Int = error("unused")

    override suspend fun upsertSummary(summary: SessionSummaryEntity) = error("unused")

    override suspend fun deleteSession(session: WorkoutSessionEntity) = error("unused")
}
