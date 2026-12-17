package app.kinetic.workout.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HevyImportPersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var database: KineticDatabase? = null

    @Before
    fun setUp() {
        context.deleteDatabase(DATABASE_NAME)
    }

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun repeatedSignaturePersistsStandaloneTemplateAndPreservesEdits() = runBlocking {
        val database = openDatabase()
        val repository = repository(database)
        val (session, template) = importGraph()

        val first = repository.importCompletedSessionsAndTemplates(listOf(session), listOf(template))

        assertTrue("Expected successful import, got $first", first is AppResult.Success)
        first as AppResult.Success
        assertEquals(1, first.data.importedWorkouts)
        assertEquals(1, first.data.importedTemplates)
        assertEquals(listOf(TEMPLATE_ID), database.appDataDao().getAllTemplates().map { it.id })
        assertEquals(1, database.appDataDao().getAllTemplateExercises().size)
        assertEquals(1, database.appDataDao().getAllTemplateSetTargets().size)
        assertTrue(database.appDataDao().getAllPlans().isEmpty())
        assertTrue(database.appDataDao().getAllPlanDays().isEmpty())

        database.workoutTemplateDao().updateTemplate(TEMPLATE_ID, "User edited Push Day", null, null, null)
        val repeated = repository.importCompletedSessionsAndTemplates(listOf(session), listOf(template))

        assertTrue(repeated is AppResult.Success)
        repeated as AppResult.Success
        assertEquals(0, repeated.data.importedWorkouts)
        assertEquals(0, repeated.data.importedTemplates)
        assertEquals("User edited Push Day", database.workoutTemplateDao().getTemplateById(TEMPLATE_ID)?.name)
        assertEquals(1, database.appDataDao().getAllWorkoutSessions().size)
        assertTrue(database.appDataDao().getAllPlans().isEmpty())
        assertTrue(database.appDataDao().getAllPlanDays().isEmpty())
    }

    @Test
    fun templateInsertFailureRollsBackTheWholeImportGraph() = runBlocking {
        val database = openDatabase()
        val repository = repository(database)
        val (session, template) = importGraph()
        database.useWriterConnection { connection ->
            connection.immediateTransaction {
                usePrepared(
                    "CREATE TRIGGER fail_hevy_template BEFORE INSERT ON workout_templates " +
                        "BEGIN SELECT RAISE(ABORT, 'forced template failure'); END",
                ) { statement -> statement.step() }
            }
        }

        val result = repository.importCompletedSessionsAndTemplates(listOf(session), listOf(template))

        assertTrue(result is AppResult.Error)
        assertTrue(database.appDataDao().getAllWorkoutSessions().isEmpty())
        assertTrue(database.appDataDao().getAllSessionExercises().isEmpty())
        assertTrue(database.appDataDao().getAllRecordedSets().isEmpty())
        assertTrue(database.appDataDao().getAllExercises().isEmpty())
        assertTrue(database.appDataDao().getAllTemplates().isEmpty())
        assertTrue(database.appDataDao().getAllPlans().isEmpty())
        assertTrue(database.appDataDao().getAllPlanDays().isEmpty())
    }

    private fun openDatabase(): KineticDatabase = Room.databaseBuilder<KineticDatabase>(context, DATABASE_NAME)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build().also { database = it }

    private fun repository(database: KineticDatabase) = WorkoutSessionRepositoryImpl(
        sessionDao = database.workoutSessionDao(),
        exerciseDao = database.exerciseDao(),
        templateDao = database.workoutTemplateDao(),
        clockProvider = object : ClockProvider {
            override fun now(): Instant = NOW
        },
    )

    private fun importGraph(): Pair<WorkoutSession, WorkoutTemplate> {
        val exercise = Exercise(id = EXERCISE_ID, name = "Bench Press", createdAt = NOW, updatedAt = NOW)
        val sessionExercise = ExerciseInSession(
            exercise = exercise,
            order = 0,
            targetSets = 1,
            sets = listOf(RecordedSet(reps = 8, weightKg = 70.0)),
        )
        return WorkoutSession(
            sessionId = SESSION_ID,
            name = "Push Day",
            exercises = listOf(sessionExercise),
            startedAt = NOW,
            endedAt = NOW,
            status = SessionStatus.COMPLETED,
            version = 1,
        ) to WorkoutTemplate(
            id = TEMPLATE_ID,
            name = "Push Day",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = exercise,
                    order = 0,
                    targetSets = 1,
                    targetReps = 8,
                    targetWeightKg = 70.0,
                    setTargets = listOf(TemplateSetTarget(order = 1, targetReps = 8)),
                ),
            ),
        )
    }

    private companion object {
        const val DATABASE_NAME = "kinetic_hevy_import_test.db"
        const val SESSION_ID = "hevy-session"
        const val TEMPLATE_ID = "hevy-template-7075736820646179"
        const val EXERCISE_ID = "hevy-exercise-bench"
        val NOW = Instant.parse("2026-06-01T08:05:00Z")
    }
}
