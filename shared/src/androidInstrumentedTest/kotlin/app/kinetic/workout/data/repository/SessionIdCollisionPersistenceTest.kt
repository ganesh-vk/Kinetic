package app.kinetic.workout.data.repository

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionIdCollisionPersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var database: KineticDatabase? = null

    @Before fun setUp() { context.deleteDatabase(DATABASE_NAME) }

    @After fun tearDown() {
        database?.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun sameMillisecondStartsAndCollidingInsertKeepExistingHistoryGraphAfterReopen() = runBlocking {
        var db = openDatabase()
        val repository = repository(db)
        val legacyId = "session-${NOW.toEpochMilliseconds()}"
        val historic = WorkoutSession(
            sessionId = legacyId, name = "Earlier workout", startedAt = NOW,
            endedAt = NOW + 60.seconds, status = SessionStatus.COMPLETED,
            exercises = listOf(ExerciseInSession(
                exercise = Exercise("bench", "Bench"), order = 0, notes = "Keep this note",
                sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 60.0)),
                plannedSetTargets = listOf(TemplateSetTarget(order = 1, targetReps = 8)),
            )),
        )
        assertEquals(1, (repository.importCompletedSessions(listOf(historic)) as AppResult.Success).data.importedWorkouts)
        val original = (repository.getSessionById(legacyId) as AppResult.Success).data
        val originalRow = db.workoutSessionDao().getSessionById(legacyId)!!
        val originalSummary = db.sessionSummaryDao().getSummaryBySessionId(legacyId)!!
        val originalExerciseId = original.exercises.single().sessionExerciseId

        // A duplicate parent insert must not REPLACE the row and cascade-delete its sets and summary.
        assertTrue(runCatching {
            db.workoutSessionDao().insertSessionWithExercises(originalRow.copy(rowId = 0, name = "Overwrite"), emptyList())
        }.isFailure)
        assertEquals(originalRow, db.workoutSessionDao().getSessionById(legacyId))
        assertEquals(original, (repository.getSessionById(legacyId) as AppResult.Success).data)
        assertEquals(originalSummary, db.sessionSummaryDao().getSummaryBySessionId(legacyId))

        val first = (repository.startSession(name = "First") as AppResult.Success).data
        assertNotEquals(legacyId, first.sessionId)
        assertTrue(repository.addExerciseToSession(first.sessionId, "bench", 0) is AppResult.Success)
        assertTrue(repository.logSet(first.sessionId, 0, RecordedSet(id = 1, reps = 5, weightKg = 70.0)) is AppResult.Success)
        assertTrue(repository.completeSession(first.sessionId, NOW + 60.seconds) is AppResult.Success)
        val firstSummary = db.sessionSummaryDao().getSummaryBySessionId(first.sessionId)!!
        val second = (repository.startSession(name = "Second") as AppResult.Success).data
        assertNotEquals(first.sessionId, second.sessionId)
        assertNotEquals(legacyId, second.sessionId)

        db.close()
        db = openDatabase()
        val reopened = repository(db)
        val preserved = (reopened.getSessionById(legacyId) as AppResult.Success).data
        assertEquals(original, preserved)
        assertEquals(originalExerciseId, preserved.exercises.single().sessionExerciseId)
        assertEquals(originalRow, db.workoutSessionDao().getSessionById(legacyId))
        assertEquals(originalSummary, db.sessionSummaryDao().getSummaryBySessionId(legacyId))
        assertEquals(5, (reopened.getSessionById(first.sessionId) as AppResult.Success).data.exercises.single().sets.single().reps)
        assertEquals(firstSummary, db.sessionSummaryDao().getSummaryBySessionId(first.sessionId))
        assertEquals(second, reopened.getActiveSession())
    }

    private fun openDatabase() = Room.databaseBuilder<KineticDatabase>(context, DATABASE_NAME)
        .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build().also { database = it }

    private fun repository(db: KineticDatabase) = WorkoutSessionRepositoryImpl(
        db.workoutSessionDao(), db.exerciseDao(), db.workoutTemplateDao(),
        object : ClockProvider { override fun now(): Instant = NOW },
    )

    private companion object {
        const val DATABASE_NAME = "kinetic_session_id_collision_regression.db"
        val NOW = Instant.parse("2026-10-03T08:00:00Z")
    }
}
